package com.fadcam.assets;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import com.fadcam.FLog;
import com.fadcam.MainActivity;
import com.fadcam.R;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;

import okhttp3.OkHttpClient;

/**
 * Downloads assets and installs them, surviving the user leaving the app.
 *
 * <p><b>Downloads run in parallel, one job per component.</b> Each job has its own state,
 * its own notification and its own Pause / Resume / Cancel controls, so starting a second
 * download never interferes with the first. An earlier version ran a single serial pipeline
 * behind one {@code running} flag: the second tap appeared to be ignored, re-rendered the
 * first component's progress, and on completion replayed a 0% frame. All three symptoms came
 * from that one shared pipeline, not from the UI.
 *
 * <p><b>Pause is real.</b> {@link AssetDownloader} already resumes with an HTTP {@code Range}
 * request, so pausing closes the connection and resuming continues from the bytes already on
 * disk. Nothing is re-fetched, and a paused download survives the app being killed because the
 * partial file and its length are already persistent.
 *
 * <p><b>Every failure is recorded, not just notified.</b> {@link AssetRegistry} is told the
 * reason, so the in-app notice and the manager row show the failure with a retry rather than
 * silently reverting to "not installed" — which is what made an offline attempt look like
 * nothing had happened.
 *
 * <p>A directly-managed {@code dataSync} foreground service is used instead of WorkManager
 * because from Android 16 background jobs started from a foreground service are subject to job
 * quotas, and long-running workers can exhaust them outright. A download the user just asked
 * for must not be silently queued behind a quota.
 *
 * <p>Full builds only.
 */
public class AssetDownloadService extends Service {

    private static final String TAG = "AssetDownloadService";
    private static final String CHANNEL_ID = "asset_downloads";

    /**
     * Base id for the shared foreground notification. Per-asset notifications use
     * {@code FOREGROUND_ID + 1 + ordinal}, so each component has its own row the user can
     * pause or cancel independently.
     */
    private static final int FOREGROUND_ID = 1002;
    /** Notification ids 1102..1110 are reserved for per-asset controls. */
    private static final int NOTIF_BASE = FOREGROUND_ID + 100;

    private static final String ACTION_DOWNLOAD = "com.fadcam.assets.DOWNLOAD";
    private static final String ACTION_PAUSE = "com.fadcam.assets.PAUSE";
    private static final String ACTION_RESUME = "com.fadcam.assets.RESUME";
    private static final String ACTION_CANCEL = "com.fadcam.assets.CANCEL";
    private static final String EXTRA_ASSET = "asset";

    /** Receives state changes and progress. */
    public interface Listener {
        void onAssetStateChanged(@NonNull Asset asset);

        /** Live download percentage for this asset, so a visible row can show it. */
        default void onAssetProgress(@NonNull Asset asset, int percent) {
            // Optional: most listeners only care that the state changed.
        }
    }

    private static volatile Listener listener;

    /** One in-flight or paused download. */
    private static final class Job {
        final Asset asset;
        /** True while the worker is actively transferring. */
        final AtomicBoolean running = new AtomicBoolean(false);
        /** True when the user paused this job; the worker stops and the .part file is kept. */
        final AtomicBoolean paused = new AtomicBoolean(false);
        /** True when the user cancelled; the .part file is deleted. */
        final AtomicBoolean cancelled = new AtomicBoolean(false);
        @Nullable
        volatile Future<?> future;

        Job(@NonNull Asset asset) {
            this.asset = asset;
        }
    }

    private ExecutorService executor;
    private OkHttpClient client;
    /** Live jobs by asset. A finished job is removed, so re-downloading creates a new one. */
    private final Map<Asset, Job> jobs = new ConcurrentHashMap<>();

    /** Sets a process-wide listener; pass null to clear. */
    public static void setListener(@Nullable Listener l) {
        listener = l;
    }

    /** Starts a download of this asset. Safe to call repeatedly; duplicates are ignored. */
    public static void start(@NonNull Context context, @NonNull Asset asset) {
        send(context, ACTION_DOWNLOAD, asset);
    }

    /** Pauses a running download, keeping the bytes already fetched. */
    public static void pause(@NonNull Context context, @NonNull Asset asset) {
        send(context, ACTION_PAUSE, asset);
    }

    /** Resumes a paused download from where it stopped. */
    public static void resume(@NonNull Context context, @NonNull Asset asset) {
        send(context, ACTION_RESUME, asset);
    }

    /** Cancels a download, deleting the partial file. */
    public static void cancel(@NonNull Context context, @NonNull Asset asset) {
        send(context, ACTION_CANCEL, asset);
    }

    private static void send(@NonNull Context context, @NonNull String action,
                             @NonNull Asset asset) {
        Intent intent = new Intent(context, AssetDownloadService.class);
        intent.setAction(action);
        intent.putExtra(EXTRA_ASSET, asset.id);
        androidx.core.content.ContextCompat.startForegroundService(context, intent);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        // Cached pool: each job blocks on its own network call, so jobs do not compete for a
        // thread. Bounded by the number of assets, which is three.
        executor = Executors.newCachedThreadPool();
        client = new OkHttpClient.Builder()
                // A stalled socket must not hold a job forever.
                .callTimeout(java.time.Duration.ofMinutes(5))
                .build();
        createChannel();
    }

    @Override
    public int onStartCommand(@Nullable Intent intent, int flags, int startId) {
        if (intent == null) {
            // A sticky restart has no request attached. Nothing is silently resumed: the user
            // asked for these downloads and may have changed their mind.
            FLog.i(TAG, "restarted by the system; nothing to resume without a request");
            stopIfIdle();
            return START_NOT_STICKY;
        }

        Asset asset = Asset.fromId(intent.getStringExtra(EXTRA_ASSET));
        if (asset == null) {
            FLog.e(TAG, "unknown asset id: " + intent.getStringExtra(EXTRA_ASSET));
            stopIfIdle();
            return START_NOT_STICKY;
        }
        String action = intent.getAction();
        FLog.i(TAG, "action=" + action + " asset=" + asset.id);

        // Satisfy the startForegroundService() contract before doing anything else, for EVERY
        // action including pause and cancel.
        //
        // Android requires startForeground() within about five seconds of
        // startForegroundService(), and kills the process with
        // ForegroundServiceDidNotStartInTimeException if it never comes. The control actions
        // used to return without it, which is what crashed the app when cancelling a download
        // from the Records notice.
        try {
            androidx.core.app.ServiceCompat.startForeground(this, FOREGROUND_ID, buildSummaryNotification(), android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        } catch (RuntimeException e) {
            // A denied notification permission must not take the app down; the work still runs.
            FLog.w(TAG, "startForeground failed: " + e.getMessage());
        }

        if (ACTION_PAUSE.equals(action)) {
            pauseJob(asset);
        } else if (ACTION_RESUME.equals(action)) {
            startJob(asset, true);
        } else if (ACTION_CANCEL.equals(action)) {
            cancelJob(asset);
        } else if (ACTION_DOWNLOAD.equals(action)) {
            startJob(asset, false);
        }

        return START_NOT_STICKY;
    }

    // ------------------------------------------------------------------ job control

    /**
     * Starts (or restarts) a download.
     *
     * @param resume true when resuming a paused job, which bypasses the "already installed"
     *               check because the state is PAUSED rather than READY
     */
    private void startJob(@NonNull Asset asset, boolean resume) {
        AssetRegistry registry = AssetRegistry.get(this);

        AssetState state = registry.state(asset);
        if (!resume && (state == AssetState.READY || state == AssetState.BUNDLED)) {
            FLog.i(TAG, "ignoring download of already-installed " + asset.id);
            stopIfIdle();
            return;
        }

        Job existing = jobs.get(asset);
        if (existing != null && (existing.running.get() || existing.paused.get())) {
            FLog.i(TAG, "ignoring duplicate request for " + asset.id);
            stopIfIdle();
            return;
        }

        Job job = new Job(asset);
        jobs.put(asset, job);

        // Mark in-flight before the worker starts so any surface that re-reads state right
        // after the tap sees DOWNLOADING rather than MISSING.
        registry.onDownloadStarted(asset);
        notifyListener(asset);

        // The foreground notification was already posted in onStartCommand, which satisfies
        // the startForegroundService() contract for every action in one place.
        job.running.set(true);
        job.future = executor.submit(() -> {
            try {
                downloadAndInstall(job);
            } catch (AssetException e) {
                failJob(job, e.getMessage());
            } catch (Exception e) {
                FLog.e(TAG, "download failed for " + asset.id, e);
                failJob(job, e.getMessage());
            } finally {
                job.running.set(false);
                if (jobs.get(asset) == job) {
                    jobs.remove(asset);
                }
                registry.onDownloadFinished(asset);
                if (!job.paused.get() && !job.cancelled.get()) {
                    // Refresh the registry's view of the asset before announcing, so a
                    // completion is not reported as a failure.
                    notifyListener(asset);
                }
                stopIfIdle();
            }
        });
    }

    private void pauseJob(@NonNull Asset asset) {
        Job job = jobs.get(asset);
        if (job == null) {
            stopIfIdle();
            return;
        }
        job.paused.set(true);
        if (job.future != null) {
            // Interrupting the worker closes the socket; the partial file stays on disk and
            // the byte count is re-read from it on resume. The HTTP Range request does the
            // rest, so nothing already fetched is lost.
            job.future.cancel(true);
        }
        AssetRegistry.get(this).onDownloadPaused(asset);
        notifyListener(asset);
        postControls(job);
        stopIfIdle();
    }

    private void cancelJob(@NonNull Asset asset) {
        Job job = jobs.get(asset);
        if (job != null) {
            job.cancelled.set(true);
            if (job.future != null) {
                job.future.cancel(true);
            }
            jobs.remove(asset);
        }
        AssetRegistry.get(this).onDownloadCancelled(asset);
        NotificationManagerCompat.from(this).cancel(notificationId(asset));
        notifyListener(asset);
        stopIfIdle();
    }

    /** Records a failure so the UI can show it, and posts a notification the user can retry. */
    private void failJob(@NonNull Job job, @Nullable String reason) {
        if (job.cancelled.get() || job.paused.get()) {
            // Not a failure: the user stopped it. The state was already set by pause/cancel.
            return;
        }
        AssetRegistry.get(this).onDownloadFailed(job.asset, reason);
        notifyFailure(job.asset, reason);
        notifyListener(job.asset);
    }

    /** Stops the service once no job is running or paused, so it does not linger. */
    private void stopIfIdle() {
        for (Job job : jobs.values()) {
            if (job.running.get() || job.paused.get()) {
                return;
            }
        }
        com.fadcam.Utils.stopForegroundCompat(this, true);
        stopSelf();
    }

    // -------------------------------------------------------------- transfer

    private void downloadAndInstall(@NonNull Job job) throws Exception {
        Asset asset = job.asset;
        AssetRegistry registry = AssetRegistry.get(this);

        List<AssetManifest.Entry> entries = registry.entriesFor(asset);
        if (entries == null || entries.isEmpty()) {
            throw new AssetException(asset, "no manifest entry for this device");
        }

        updateNotification(getString(R.string.asset_download_preparing), asset, 0, 0);
        notifyListener(asset);

        File dir = registry.store().tmpDir();
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();

        AssetDownloader downloader = new AssetDownloader(client);
        List<File> completed = new ArrayList<>();
        for (int i = 0; i < entries.size(); i++) {
            AssetManifest.Entry entry = entries.get(i);
            File target = new File(dir, entry.file + ".part");

            downloader.download(registry.manifest().baseUrl() + entry.file, target,
                    (done, total, pct) -> {
                        // Throw from the callback to abort. The bytes already written stay on
                        // disk, so a resume later continues from them instead of restarting.
                        if (job.paused.get() || job.cancelled.get()) {
                            throw new AssetDownloader.CancelledException();
                        }
                        updateProgress(asset, pct, done, total);
                    });
            FLog.i(TAG, "fetched " + entry.file + " (" + target.length() + " bytes)");
            completed.add(target);
        }

        if (job.paused.get() || job.cancelled.get()) {
            return;
        }

        updateNotification(getString(R.string.asset_download_verifying), asset, 100, 0);
        AssetInstaller.installAll(asset, registry.store(), entries, completed);

        registry.onInstalled(asset);
        NotificationManagerCompat.from(this).cancel(notificationId(asset));
        FLog.i(TAG, "asset ready: " + asset.id);
    }

    // ------------------------------------------------------------------ notifications

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.asset_download_channel_name),
                    NotificationManager.IMPORTANCE_LOW);
            channel.setDescription(getString(R.string.asset_download_channel_desc));
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) {
                nm.createNotificationChannel(channel);
            }
        }
    }

    /** The always-present foreground notification; one for the whole service. */
    private Notification buildSummaryNotification() {
        int active = 0;
        for (Job job : jobs.values()) {
            if (job.running.get()) {
                active++;
            }
        }
        String title = active > 1
                ? getString(R.string.asset_download_summary_many, active)
                : getString(R.string.asset_download_in_progress);

        Intent open = new Intent(this, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent content = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle(title)
                .setContentText(getString(R.string.asset_download_summary_body))
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setOngoing(true)
                .setContentIntent(content)
                .build();
    }

    private static int notificationId(@NonNull Asset asset) {
        return NOTIF_BASE + asset.ordinal();
    }

    /** Per-asset notification with Pause / Resume and Cancel. */
    private void postControls(@NonNull Job job) {
        Asset asset = job.asset;
        boolean paused = job.paused.get();

        NotificationCompat.Builder b = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(paused ? android.R.drawable.ic_media_pause
                        : android.R.drawable.stat_sys_download)
                .setContentTitle(asset.title)
                .setContentText(getString(paused
                        ? R.string.asset_download_paused
                        : R.string.asset_download_in_progress))
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setOngoing(true);

        // Pause or Resume, whichever applies. Both are one tap away, so the user never has to
        // think about which notification id to find.
        if (paused) {
            b.addAction(0, getString(R.string.asset_download_resume),
                    controlIntent(ACTION_RESUME, asset, 1));
        } else {
            b.addAction(0, getString(R.string.asset_download_pause),
                    controlIntent(ACTION_PAUSE, asset, 2));
        }
        b.addAction(0, getString(R.string.asset_download_cancel),
                controlIntent(ACTION_CANCEL, asset, 3));

        try {
            NotificationManagerCompat.from(this).notify(notificationId(asset), b.build());
        } catch (SecurityException e) {
            FLog.w(TAG, "no notification permission: " + e.getMessage());
        }
    }

    private PendingIntent controlIntent(@NonNull String action, @NonNull Asset asset,
                                        int requestCode) {
        Intent i = new Intent(this, AssetDownloadService.class);
        i.setAction(action);
        i.putExtra(EXTRA_ASSET, asset.id);
        return PendingIntent.getService(this, NOTIF_BASE + asset.ordinal() * 10 + requestCode, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private void updateNotification(@NonNull String text, @NonNull Asset asset, int pct,
                                    long total) {
        Job job = jobs.get(asset);
        if (job == null || job.paused.get()) {
            return;
        }
        NotificationCompat.Builder b = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle(asset.title)
                .setContentText(text)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setOngoing(true)
                .setProgress(100, Math.max(0, pct), total <= 0)
                .addAction(0, getString(R.string.asset_download_pause),
                        controlIntent(ACTION_PAUSE, asset, 2))
                .addAction(0, getString(R.string.asset_download_cancel),
                        controlIntent(ACTION_CANCEL, asset, 3));
        try {
            NotificationManagerCompat.from(this).notify(notificationId(asset), b.build());
        } catch (SecurityException e) {
            FLog.w(TAG, "no notification permission: " + e.getMessage());
        }
    }

    private void updateProgress(@NonNull Asset asset, int pct, long done, long total) {
        updateNotification(getString(R.string.asset_download_in_progress), asset, pct, total);
        notifyProgress(asset, pct);
    }

    private void notifyFailure(@NonNull Asset asset, @Nullable String reason) {
        try {
            NotificationCompat.Builder b = new NotificationCompat.Builder(this, CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_error)
                    .setContentTitle(getString(R.string.asset_download_failed))
                    .setContentText(asset.title + (reason != null ? ": " + reason : ""))
                    .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                    .setAutoCancel(true);
            NotificationManagerCompat.from(this).notify(notificationId(asset), b.build());
        } catch (SecurityException e) {
            FLog.w(TAG, "no notification permission: " + e.getMessage());
        }
    }

    // ------------------------------------------------------------------ listeners

    private void notifyListener(@NonNull Asset asset) {
        // The shared bus first, so every visible surface updates without knowing about this
        // service. The process-wide listener is kept for the existing single-surface case.
        AssetEvents.notifyChanged(asset);
        Listener l = listener;
        if (l != null) {
            l.onAssetStateChanged(asset);
        }
    }

    private void notifyProgress(@NonNull Asset asset, int percent) {
        AssetEvents.notifyProgress(asset, percent);
        Listener l = listener;
        if (l != null) {
            l.onAssetProgress(asset, percent);
        }
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        if (executor != null) {
            executor.shutdownNow();
        }
        super.onDestroy();
    }
}
