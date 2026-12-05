package com.fadcam.ui.faditor.export;

import com.fadcam.Log;
import com.fadcam.FLog;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Binder;
import android.os.Build;
import android.os.IBinder;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;

import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.model.FaditorProject;

/**
 * Foreground service that runs video export in the background so it survives
 * Activity destruction (app minimised or closed).
 *
 * <p>The Activity starts this service, passes the project via a static bridge,
 * and binds to observe real-time progress. If the Activity is destroyed, the
 * service continues exporting and updates the system notification.</p>
 */
public class ExportService extends Service {

    private static final String TAG = "ExportService";
    private static final String CHANNEL_ID = "faditor_export_channel";
    private static final int NOTIFICATION_ID = 3001;

    /** Action to start an export. */
    public static final String ACTION_START_EXPORT = "com.fadcam.EXPORT_START";
    /** Action to cancel an export. */
    public static final String ACTION_CANCEL_EXPORT = "com.fadcam.EXPORT_CANCEL";
    
    // ── Broadcast actions for UI updates ──────────────────────────────
    public static final String ACTION_EXPORT_STARTED = "com.fadcam.EXPORT_STARTED";
    public static final String ACTION_EXPORT_PROGRESS = "com.fadcam.EXPORT_PROGRESS";
    public static final String ACTION_EXPORT_COMPLETED = "com.fadcam.EXPORT_COMPLETED";
    public static final String ACTION_EXPORT_ERROR = "com.fadcam.EXPORT_ERROR";
    public static final String ACTION_EXPORT_CANCELLED = "com.fadcam.EXPORT_CANCELLED";
    
    public static final String EXTRA_OUTPUT_PATH = "output_path";
    public static final String EXTRA_PROGRESS = "progress";
    public static final String EXTRA_ERROR_MESSAGE = "error_message";

    // ── Static bridge for passing project data ───────────────────────
    @Nullable
    private static FaditorProject pendingProject;

    /** Set the project to export. Must be called before starting the service. */
    public static void setPendingProject(@Nullable FaditorProject project) {
        pendingProject = project;
    }

    // ── Static export snapshot ───────────────────────────────────────
    // The editor and the Faditor tab are both re-created whenever the view is rebuilt
    // (rotation, tab switch, editor round-trip) while the export keeps running in this
    // service. A broadcast is not enough: a detached fragment drops it, and a freshly
    // inflated view has no idea a progress bar was on screen a moment ago. This
    // snapshot is the single source of truth the UI re-attaches to.
    public enum State { IDLE, RUNNING, COMPLETED, ERROR, CANCELLED }

    private static volatile State snapshotState = State.IDLE;
    private static volatile float snapshotProgress;
    @Nullable private static volatile String snapshotOutputPath;
    @Nullable private static volatile String snapshotErrorMessage;

    @NonNull
    public static State getStateSnapshot() {
        return snapshotState;
    }

    public static float getProgressSnapshot() {
        return snapshotProgress;
    }

    @Nullable
    public static String getOutputPathSnapshot() {
        return snapshotOutputPath;
    }

    @Nullable
    public static String getErrorMessageSnapshot() {
        return snapshotErrorMessage;
    }

    /** Clears a finished export's snapshot once its dock has been dismissed. */
    public static void clearSnapshot() {
        snapshotState = State.IDLE;
        snapshotProgress = 0f;
        snapshotOutputPath = null;
        snapshotErrorMessage = null;
    }

    private static void snapshotRunning(float progress, @Nullable String outputPath) {
        snapshotState = State.RUNNING;
        snapshotProgress = progress;
        if (outputPath != null) snapshotOutputPath = outputPath;
    }

    private static void snapshotFinished(@NonNull State state, float progress,
                                        @Nullable String outputPath,
                                        @Nullable String errorMessage) {
        snapshotState = state;
        snapshotProgress = progress;
        if (outputPath != null) snapshotOutputPath = outputPath;
        snapshotErrorMessage = errorMessage;
    }

    // ── Listener for Activity binding ────────────────────────────────

    /**
     * Callback interface for UI updates. Called on the main thread.
     */
    public interface ExportServiceListener {
        void onExportStarted(@NonNull String outputPath);
        void onExportProgress(float progress);
        void onExportCompleted(@NonNull String outputPath,
                               @NonNull androidx.media3.transformer.ExportResult result);
        void onExportError(@NonNull Exception error);
    }

    // ── Instance fields ──────────────────────────────────────────────

    private final IBinder binder = new ExportBinder();
    @Nullable
    private ExportServiceListener serviceListener;
    @Nullable
    private ExportManager exportManager;
    @Nullable
    private NotificationManager notificationManager;
    private boolean isExporting = false;
    private long exportStartTimeMs;

    // ── Binder ───────────────────────────────────────────────────────

    public class ExportBinder extends Binder {
        public ExportService getService() {
            return ExportService.this;
        }
    }

    public void setServiceListener(@Nullable ExportServiceListener listener) {
        this.serviceListener = listener;
        // A listener that binds after the export already started would otherwise never
        // learn about it: the started event is a one-shot broadcast. Replay it from the
        // snapshot so the caller always gets exactly one start notification.
        if (listener != null && isExporting) {
            String outputPath = snapshotOutputPath;
            FLog.d(TAG, "Replaying onExportStarted for late listener: " + outputPath);
            listener.onExportStarted(outputPath != null ? outputPath : "");
        }
    }

    public boolean isExporting() {
        return isExporting;
    }

    // ── Service lifecycle ────────────────────────────────────────────

    @Override
    public void onCreate() {
        super.onCreate();
        FLog.d(TAG, "Service created");
        notificationManager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        createNotificationChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) {
            stopSelf();
            return START_NOT_STICKY;
        }

        String action = intent.getAction();

        if (ACTION_CANCEL_EXPORT.equals(action)) {
            cancelExport();
            return START_NOT_STICKY;
        }

        if (ACTION_START_EXPORT.equals(action)) {
            startExportInternal();
        }

        return START_NOT_STICKY;
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return binder;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (exportManager != null && exportManager.isExporting()) {
            exportManager.cancel();
        }
        FLog.d(TAG, "Service destroyed");
    }

    // ── Export execution ─────────────────────────────────────────────

    private void startExportInternal() {
        FaditorProject project = pendingProject;
        pendingProject = null; // consume

        if (project == null) {
            FLog.e(TAG, "No pending project — cannot export");
            stopSelf();
            return;
        }

        if (isExporting) {
            FLog.w(TAG, "Export already in progress");
            return;
        }

        isExporting = true;
        exportStartTimeMs = System.currentTimeMillis();

        // Show initial foreground notification
        androidx.core.app.ServiceCompat.startForeground(this, NOTIFICATION_ID, buildProgressNotification(0, true), android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);

        // Create ExportManager and run
        SharedPreferencesManager prefsManager = SharedPreferencesManager.getInstance(this);
        exportManager = new ExportManager(this, prefsManager);
        exportManager.setExportListener(new ExportManager.ExportListener() {
            @Override
            public void onExportStarted(@NonNull String outputPath) {
                FLog.d(TAG, "Export started → " + outputPath);
                snapshotRunning(0f, outputPath);
                if (serviceListener != null) {
                    serviceListener.onExportStarted(outputPath);
                }
                // Broadcast to UI (FaditorMiniFragment listens via LocalBroadcastManager)
                Intent broadcast = new Intent(ACTION_EXPORT_STARTED);
                broadcast.putExtra(EXTRA_OUTPUT_PATH, outputPath);
                FLog.d(TAG, "Broadcasting ACTION_EXPORT_STARTED");
                sendBroadcast(broadcast.setPackage(getPackageName()));
                FLog.d(TAG, "ACTION_EXPORT_STARTED broadcast sent");
            }

            @Override
            public void onExportProgress(float progress) {
                int percent = (int) (progress * 100);
                snapshotRunning(progress, null);
                updateNotification(percent);
                if (serviceListener != null) {
                    serviceListener.onExportProgress(progress);
                }
                // Broadcast to UI
                Intent broadcast = new Intent(ACTION_EXPORT_PROGRESS);
                broadcast.putExtra(EXTRA_PROGRESS, progress);
                FLog.d(TAG, "Broadcasting ACTION_EXPORT_PROGRESS: " + percent + "%");
                sendBroadcast(broadcast.setPackage(getPackageName()));
            }

            @Override
            public void onExportCompleted(@NonNull String outputPath,
                                          @NonNull androidx.media3.transformer.ExportResult result) {
                FLog.d(TAG, "Export completed: " + outputPath);
                isExporting = false;
                snapshotFinished(State.COMPLETED, 1f, outputPath, null);
                showCompletionNotification();
                if (serviceListener != null) {
                    serviceListener.onExportCompleted(outputPath, result);
                }
                // Broadcast to UI
                Intent broadcast = new Intent(ACTION_EXPORT_COMPLETED);
                broadcast.putExtra(EXTRA_OUTPUT_PATH, outputPath);
                FLog.d(TAG, "Broadcasting ACTION_EXPORT_COMPLETED");
                sendBroadcast(broadcast.setPackage(getPackageName()));
                FLog.d(TAG, "ACTION_EXPORT_COMPLETED broadcast sent");
                
                com.fadcam.Utils.stopForegroundCompat(ExportService.this, false);
                stopSelf();
            }

            @Override
            public void onExportError(@NonNull Exception error) {
                FLog.e(TAG, "Export failed", error);
                isExporting = false;
                snapshotFinished(State.ERROR, snapshotProgress, null, error.getMessage());
                showErrorNotification(error.getMessage());
                if (serviceListener != null) {
                    serviceListener.onExportError(error);
                }
                // Broadcast to UI
                Intent broadcast = new Intent(ACTION_EXPORT_ERROR);
                broadcast.putExtra(EXTRA_ERROR_MESSAGE, error.getMessage());
                FLog.d(TAG, "Broadcasting ACTION_EXPORT_ERROR: " + error.getMessage());
                sendBroadcast(broadcast.setPackage(getPackageName()));
                FLog.d(TAG, "ACTION_EXPORT_ERROR broadcast sent");
                
                com.fadcam.Utils.stopForegroundCompat(ExportService.this, false);
                stopSelf();
            }
        });

        exportManager.export(project);
    }

    /**
     * Cancel the running export.
     */
    public void cancelExport() {
        if (exportManager != null && exportManager.isExporting()) {
            exportManager.cancel();
            isExporting = false;
            snapshotFinished(State.CANCELLED, snapshotProgress, null, null);
            FLog.d(TAG, "Export cancelled via service");
            
            // Broadcast cancellation to UI
            Intent broadcast = new Intent(ACTION_EXPORT_CANCELLED);
            FLog.d(TAG, "Broadcasting ACTION_EXPORT_CANCELLED");
            sendBroadcast(broadcast.setPackage(getPackageName()));
            FLog.d(TAG, "ACTION_EXPORT_CANCELLED broadcast sent");
        }
        com.fadcam.Utils.stopForegroundCompat(ExportService.this, true);
        stopSelf();
    }

    // ── Notification helpers ─────────────────────────────────────────

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.faditor_export_notif_channel),
                    NotificationManager.IMPORTANCE_LOW);
            channel.setDescription(getString(R.string.faditor_export_notif_channel_desc));
            channel.setShowBadge(false);
            if (notificationManager != null) {
                notificationManager.createNotificationChannel(channel);
            }
        }
    }

    @NonNull
    private Notification buildProgressNotification(int percent, boolean indeterminate) {
        // Cancel action
        Intent cancelIntent = new Intent(this, ExportService.class);
        cancelIntent.setAction(ACTION_CANCEL_EXPORT);
        PendingIntent cancelPi = PendingIntent.getService(this, 0, cancelIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        // Tap to open editor
        Intent openIntent = new Intent(this, FaditorEditorActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent openPi = PendingIntent.getActivity(this, 0, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        String title = getString(R.string.faditor_export_notif_title);
        String text = indeterminate
                ? getString(R.string.faditor_exporting)
                : getString(R.string.faditor_exporting_percent, percent);

        // ETA calculation
        if (!indeterminate && percent > 5) {
            long elapsed = System.currentTimeMillis() - exportStartTimeMs;
            float progress = percent / 100f;
            long totalEstimated = (long) (elapsed / progress);
            long remainingMs = totalEstimated - elapsed;
            text += " • " + formatEta(remainingMs);
        }

        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_export_video)
                .setContentTitle(title)
                .setContentText(text)
                .setProgress(100, percent, indeterminate)
                .setOngoing(true)
                .setSilent(true)
                .setContentIntent(openPi)
                .addAction(0, getString(R.string.faditor_cancel), cancelPi)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .build();
    }

    private void updateNotification(int percent) {
        Notification notification = buildProgressNotification(percent, false);
        if (notificationManager != null) {
            notificationManager.notify(NOTIFICATION_ID, notification);
        }
    }

    private void showCompletionNotification() {
        // Tap to open editor
        Intent openIntent = new Intent(this, FaditorEditorActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent openPi = PendingIntent.getActivity(this, 0, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification notification = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_export_video)
                .setContentTitle(getString(R.string.faditor_export_complete_title))
                .setContentText(getString(R.string.faditor_export_complete_summary))
                .setOngoing(false)
                .setAutoCancel(true)
                .setContentIntent(openPi)
                .build();

        if (notificationManager != null) {
            notificationManager.notify(NOTIFICATION_ID, notification);
        }
    }

    private void showErrorNotification(@Nullable String errorMsg) {
        Notification notification = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_export_video)
                .setContentTitle(getString(R.string.faditor_export_notif_error_title))
                .setContentText(errorMsg != null ? errorMsg
                        : getString(R.string.faditor_export_error, "Unknown error"))
                .setOngoing(false)
                .setAutoCancel(true)
                .build();

        if (notificationManager != null) {
            notificationManager.notify(NOTIFICATION_ID, notification);
        }
    }

    @NonNull
    private String formatEta(long remainingMs) {
        long seconds = remainingMs / 1000;
        if (seconds < 60) return seconds + "s";
        long minutes = seconds / 60;
        seconds = seconds % 60;
        if (minutes < 60) return minutes + "m " + seconds + "s";
        long hours = minutes / 60;
        minutes = minutes % 60;
        return hours + "h " + minutes + "m";
    }
}
