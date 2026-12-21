package com.fadcam;

import com.fadcam.FLog;
import android.content.Context;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.os.Handler;
import android.os.Looper;
import android.util.Size;
import android.widget.Toast;
import android.media.MediaScannerConnection;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.TimeUnit; // Required for time conversions
import java.text.ParseException; // Add this import

import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import android.net.Uri;
import java.io.File;

public class Utils {

    /**
     * Backward-compatible Intent parcelable read. {@link android.content.Intent#getParcelableExtra(String)}
     * was deprecated in API 33 in favor of the typed overload; this uses the
     * typed form when available and falls back otherwise (minSdk is 24).
     */
    @SuppressWarnings("deprecation") // legacy untyped getParcelableExtra fallback for < API 33
    public static <T extends android.os.Parcelable> T getParcelableExtraCompat(
            android.content.Intent intent, String name, Class<T> clazz) {
        if (intent == null) return null;
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            return intent.getParcelableExtra(name, clazz);
        }
        return intent.getParcelableExtra(name);
    }

    /**
     * Backward-compatible Bundle parcelable read.
     *
     * <p>The typed {@code Bundle.getParcelable(String, Class)} overload only exists from API 33.
     * Calling it on an older device throws {@link NoSuchMethodError} at runtime (it compiles fine
     * against a newer SDK), so every read has to go through this guard.
     */
    @SuppressWarnings("unchecked")
    public static <T extends android.os.Parcelable> T getParcelableCompat(
            android.os.Bundle bundle, String name, Class<T> clazz) {
        if (bundle == null) return null;
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            return bundle.getParcelable(name, clazz);
        }
        @SuppressWarnings("deprecation")
        Object legacy = bundle.getParcelable(name);
        return (T) legacy;
    }

    /**
     * Backward-compatible Bundle parcelable-list read; {@code getParcelableArrayList(String,
     * Class)} is API 33+ for the same reason as {@link #getParcelableCompat}.
     */
    @SuppressWarnings("unchecked")
    public static <T extends android.os.Parcelable> java.util.ArrayList<T> getParcelableArrayListCompat(
            android.os.Bundle bundle, String name, Class<T> clazz) {
        if (bundle == null) return null;
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            return bundle.getParcelableArrayList(name, clazz);
        }
        @SuppressWarnings("deprecation")
        java.util.ArrayList<?> legacy = bundle.getParcelableArrayList(name);
        return (java.util.ArrayList<T>) legacy;
    }

    /**
     * Backward-compatible Serializable read (the untyped
     * {@link android.content.Intent#getSerializableExtra(String)} was deprecated
     * in API 33 in favor of the typed overload).
     */
    @SuppressWarnings("unchecked")
    public static <T extends java.io.Serializable> T getSerializableExtraCompat(
            android.content.Intent intent, String name, Class<T> clazz) {
        if (intent == null) return null;
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            return clazz.cast(intent.getSerializableExtra(name, clazz));
        }
        @SuppressWarnings("deprecation")
        Object legacy = intent.getSerializableExtra(name);
        return (T) legacy;
    }

    /**
     * Backward-compatible activity transition override. The legacy
     * {@link android.app.Activity#overridePendingTransition(int, int)} was
     * deprecated in API 34 in favor of overrideActivityTransition; this keeps
     * one call site for both (0/0 means "no animation" and is skipped on 34+).
     */
    @SuppressWarnings("deprecation")
    public static void overridePendingTransitionCompat(android.app.Activity activity,
            int enterAnim, int exitAnim) {
        if (activity == null) return;
        if (enterAnim == 0 && exitAnim == 0) {
            // "No transition" — nothing to do on the modern API.
            if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                activity.overridePendingTransition(0, 0);
            }
            return;
        }
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            activity.overrideActivityTransition(
                    android.app.Activity.OVERRIDE_TRANSITION_OPEN, enterAnim, exitAnim);
        } else {
            activity.overridePendingTransition(enterAnim, exitAnim);
        }
    }

    /**
     * Backward-compatible Service#stopForeground. The boolean overload was
     * deprecated in API 29 in favor of the int flags overload; this keeps one
     * call site for all API levels.
     */
    /**
     * Thin wrapper over {@link androidx.core.app.ServiceCompat#stopForeground}, which applies
     * the right overload on every API level. Kept as a named helper because the boolean
     * "remove the notification?" intent reads better at the call sites than the flag constant.
     */
    public static void stopForegroundCompat(android.app.Service service, boolean removeNotification) {
        if (service == null) return;
        androidx.core.app.ServiceCompat.stopForeground(service,
                removeNotification
                        ? androidx.core.app.ServiceCompat.STOP_FOREGROUND_REMOVE
                        : androidx.core.app.ServiceCompat.STOP_FOREGROUND_DETACH);
    }

    /**
     * Fills the given DisplayMetrics with the real screen size, using
     * WindowManager#getCurrentWindowMetrics on API 30+ and the legacy
     * getDefaultDisplay().getRealMetrics() below it (minSdk is 24, so the
     * legacy path is only reachable on API 24-29).
     */
    @SuppressWarnings("deprecation") // legacy getDefaultDisplay().getRealMetrics() fallback for < API 30
    public static void getRealDisplayMetrics(android.content.Context context, android.util.DisplayMetrics out) {
        if (out == null) return;
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            android.view.WindowManager wm = (android.view.WindowManager) context.getSystemService(android.content.Context.WINDOW_SERVICE);
            if (wm != null) {
                android.graphics.Rect bounds = wm.getCurrentWindowMetrics().getBounds();
                out.widthPixels = bounds.width();
                out.heightPixels = bounds.height();
                android.util.DisplayMetrics res = context.getResources().getDisplayMetrics();
                out.density = res.density;
                out.densityDpi = res.densityDpi;
                out.scaledDensity = res.scaledDensity;
                return;
            }
        }
        android.view.WindowManager wm = (android.view.WindowManager) context.getSystemService(android.content.Context.WINDOW_SERVICE);
        if (wm != null) {
            wm.getDefaultDisplay().getRealMetrics(out);
        }
    }

    /**
     * Formats a timestamp into a relative "time ago" string.
     * @param timeMillis The timestamp in milliseconds since the epoch.
     * @return A relative time string (e.g., "Just now", "5m ago", "2h ago", "3d ago", "1w ago", "2mo ago", "1yr ago").
     */
    /**
     * Human-readable "time ago" label, localised via {@link #formatTimeAgo(Context, long)}.
     *
     * <p>Kept for callers without a Context; English-only. Prefer the Context overload so the
     * label follows the app language.</p>
     */
    public static String formatTimeAgo(long timeMillis) {
        return buildTimeAgo(timeMillis, null);
    }

    /**
     * Human-readable "time ago" label in the app's current language.
     *
     * <p>The units live in {@code plurals} resources, so each locale supplies its own wording
     * and its own plural rules. Previously every unit was a hardcoded English abbreviation
     * ("m ago", "d ago"), which is why Arabic and every other locale still read English.</p>
     */
    public static String formatTimeAgo(@Nullable Context context, long timeMillis) {
        return buildTimeAgo(timeMillis, context);
    }

    private static String buildTimeAgo(long timeMillis, @Nullable Context context) {
        if (timeMillis <= 0) return ""; // Handle invalid timestamp

        long currentTime = System.currentTimeMillis();
        long diff = currentTime - timeMillis;

        // Ensure the timestamp is not in the future (though unlikely for lastModified)
        if (diff < 0) {
            diff = 0;
        }

        long minutes = TimeUnit.MILLISECONDS.toMinutes(diff);
        long hours = TimeUnit.MILLISECONDS.toHours(diff);
        long days = TimeUnit.MILLISECONDS.toDays(diff);
        long weeks = days / 7;
        long months = days / 30; // Approximate months
        long years = days / 365; // Approximate years

        if (context == null) {
            // No Context: fall back to the English form so behaviour is unchanged.
            if (years > 0) return years + (years == 1 ? " yr ago" : " yrs ago");
            if (months > 0) return months + (months == 1 ? " mo ago" : " mos ago");
            if (weeks > 0) return weeks + (weeks == 1 ? " wk ago" : " wks ago");
            if (days > 0) return days + " d ago";
            if (hours > 0) return hours + " h ago";
            if (minutes > 0) return minutes + " m ago";
            return "Just now";
        }

        if (years > 0) return plural(context, R.plurals.time_ago_years, years);
        if (months > 0) return plural(context, R.plurals.time_ago_months, months);
        if (weeks > 0) return plural(context, R.plurals.time_ago_weeks, weeks);
        if (days > 0) return plural(context, R.plurals.time_ago_days, days);
        if (hours > 0) return plural(context, R.plurals.time_ago_hours, hours);
        if (minutes > 0) return plural(context, R.plurals.time_ago_minutes, minutes);
        return context.getString(R.string.time_ago_just_now);
    }

    private static String plural(Context context, int resId, long count) {
        return context.getResources().getQuantityString(resId, (int) count, (int) count);
    }

    /**
     * Checks if a video is considered "new" based on its timestamp.
     * A video is considered new if it was modified within the last 24 hours.
     * @param timestampMillis The last modified timestamp in milliseconds.
     * @return True if the video is considered new, false otherwise.
     */
    public static boolean isVideoConsideredNew(long timestampMillis) {
        if (timestampMillis <= 0) {
            return false; // Invalid timestamp
        }
        long currentTime = System.currentTimeMillis();
        long twentyFourHoursInMillis = 24 * 60 * 60 * 1000;
        return (currentTime - timestampMillis) < twentyFourHoursInMillis;
    }

    /**
     * Tries to parse the timestamp from a FadCam filename.
     * Expects format like "FadCam_yyyyMMdd_HHmmss.mp4".
     * @param filename The filename string.
     * @return Timestamp in milliseconds since epoch, or -1 if parsing fails.
     */
    public static long parseTimestampFromFilename(String filename) {
        if (filename == null || !filename.startsWith(Constants.RECORDING_DIRECTORY + "_") || !filename.endsWith("." + Constants.RECORDING_FILE_EXTENSION)) {
            return -1; // Not a valid FadCam filename format
        }
        try {
            // Extract the timestamp part: yyyyMMdd_HHmmss
            String timestampString = filename.substring(
                    Constants.RECORDING_DIRECTORY.length() + 1, // Start after "FadCam_"
                    filename.length() - (Constants.RECORDING_FILE_EXTENSION.length() + 1) // End before ".mp4"
            );
            SimpleDateFormat sdf = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US);
            Date date = sdf.parse(timestampString);
            return date != null ? date.getTime() : -1;
        } catch (ParseException | IndexOutOfBoundsException e) {
            FLog.w("Utils", "Failed to parse timestamp from filename: " + filename);
            return -1;
        }
    }


    public static int estimateBitrate(Size resolution, int frameRate) {
        // Estimate bitrate based on resolution and frame rate
        int width = resolution.getWidth();
        int height = resolution.getHeight();
        
        // Base bitrate calculation (you can adjust these values)
        return width * height * frameRate / 8;
    }

    public static boolean isCodecSupported(String mimeType) {
        MediaCodecList codecList = new MediaCodecList(MediaCodecList.ALL_CODECS);
        MediaCodecInfo[] codecs = codecList.getCodecInfos();

        for (MediaCodecInfo codecInfo : codecs) {
            if (codecInfo.isEncoder()) {
                String[] supportedTypes = codecInfo.getSupportedTypes();
                for (String type : supportedTypes) {
                    if (type.equalsIgnoreCase(mimeType)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }
    /**
     * Shows a toast message for 0.5 second duration (shorter than Android's default SHORT duration).
     * Example usage:  Utils.showQuickToast(this, R.string.video_recording_started);
     * @param context The context in which to show the toast
     * @param messageResId Resource ID of the string message to display
     */
    public static void showQuickToast(Context context, @StringRes int messageResId) {
        Toast toast = Toast.makeText(context, messageResId, Toast.LENGTH_SHORT);
        Handler handler = new Handler(Looper.getMainLooper());
        handler.postDelayed(toast::cancel, 500); // 500ms = half second
        toast.show();
    }

    /**
     * Shows a toast message for 0.5 second duration (shorter than Android's default SHORT duration).
     * Example usage:  Utils.showQuickToast(this, "Recording started");
     * @param context The context in which to show the toast
     * @param message The string message to display
     */
    public static void showQuickToast(Context context, String message) {
        Toast toast = Toast.makeText(context, message, Toast.LENGTH_SHORT);
        Handler handler = new Handler(Looper.getMainLooper());
        handler.postDelayed(toast::cancel, 500); // 500ms = half second
        toast.show();
    }

    /**
     * Scans a file using MediaScannerConnection to make it visible in the MediaStore (e.g., Gallery).
     * @param context The application context.
     * @param filePath The absolute path of the file to scan.
     */
    public static void scanFileWithMediaStore(Context context, String filePath) {
        if (context == null || filePath == null || filePath.isEmpty()) {
            FLog.w("Utils", "scanFileWithMediaStore: Context or filePath is null/empty.");
            return;
        }
        FLog.d("Utils", "Scanning file with MediaStore: " + filePath);
        try {
            MediaScannerConnection.scanFile(context.getApplicationContext(), // Use application context
                    new String[]{filePath},
                    null, // MIME types (null to infer)
                    (path, uri) -> {
                        if (uri != null) {
                            FLog.i("Utils", "MediaScanner finished scanning " + path + ". URI: " + uri);
                        } else {
                            FLog.w("Utils", "MediaScanner finished scanning " + path + ", but MediaStore URI is null. File might not be recognized or already scanned.");
                        }
                    });
        } catch (Exception e) {
            FLog.e("Utils", "Error during MediaScannerConnection.scanFile for path: " + filePath, e);
        }
    }

    /**
     * Try to resolve a java.io.File from a given SAF/URI if possible.
     * This is intentionally conservative: it only maps file:// URIs directly.
     * For SAF/content URIs this will return null (caller should handle gracefully).
     */
    public static File getFileFromSafUriIfPossible(Context context, Uri uri) {
        if (uri == null) return null;
        try {
            String scheme = uri.getScheme();
            if (scheme == null) return null;
            if (scheme.equals("file")) {
                return new File(uri.getPath());
            }
            // For content:// or tree:// URIs we cannot reliably map to a File path here.
            return null;
        } catch (Exception e) {
            FLog.w("Utils", "getFileFromSafUriIfPossible: failed to resolve URI: " + uri, e);
            return null;
        }
    }

    /**
     * Pill-style tap animation for buttons: press scales the view up slightly,
     * release springs it back (with a gentle overshoot). Matches the mode pill's
     * press nudge + overshoot settle so all home controls feel consistent.
     * The touch listener returns false so click/long-click listeners keep working.
     *
     * @param v the view to animate
     * @param scale the scale while pressed (e.g. 1.06f)
     */
    public static void attachPressScale(final android.view.View v, final float scale) {
        attachPressScale(v, scale, true);
    }

    public static void attachPressScale(final android.view.View v) {
        attachPressScale(v, 1.06f, true);
    }

    /**
     * Press feedback for ROWS: a clean press effect — the row dims slightly
     * while pressed and the native masked ripple (from the row background)
     * provides the tactile highlight. NO scale animation and NO clipping
     * changes: scale on wide rows required unclipping containers, which made
     * scrollable content (carousels, log previews) paint over borders. A
     * dim + ripple reads as a proper material press with zero side effects.
     */
    /** Shared vibrate implementation; short pulses for start, longer for stop. */
    @SuppressWarnings("deprecation") // pre-O vibrate(long) fallback
    private static void vibrateEvent(android.content.Context context, long durationMs) {
        try {
            android.os.Vibrator vibrator = androidx.core.content.ContextCompat.getSystemService(context, android.os.Vibrator.class);
            if (vibrator == null || !vibrator.hasVibrator()) {
                return;
            }
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                vibrator.vibrate(android.os.VibrationEffect.createOneShot(
                        durationMs, android.os.VibrationEffect.DEFAULT_AMPLITUDE));
            } else {
                vibrator.vibrate(durationMs);
            }
        } catch (Exception ignored) {
        }
    }

    /**
     * Short vibration when a recording STARTS. Uses the Vibrator API directly
     * (not View.performHapticFeedback) so it works from services, shortcuts,
     * widgets and tiles — and regardless of the ringer mode or the system
     * "touch vibrations" setting. Duration is user-configurable (preset or
     * custom ms); gated by the master Haptic feedback toggle.
     */
    public static void vibrateRecordingStart(android.content.Context context) {
        try {
            com.fadcam.SharedPreferencesManager prefs =
                    com.fadcam.SharedPreferencesManager.getInstance(context);
            if (!prefs.isHapticFeedbackEnabled()) {
                return;
            }
            long ms = prefs.getHapticStartDurationMs();
            if (ms > 0L) {
                vibrateEvent(context, ms);
            }
        } catch (Exception ignored) {
        }
    }

    /**
     * True when the device currently has a usable network.
     *
     * <p>Checked before starting a download so the app can say "no connection" honestly instead
     * of announcing "Downloading X" and then failing a second later. A reachability check on
     * the active network is used rather than just {@code isConnected}, because a captive portal
     * or an interface with no route both report connected and both fail immediately after.
     *
     * <p>This is a best-effort pre-flight, not a guarantee: the network can drop between the
     * check and the request, which the failure path still handles.
     */
    public static boolean hasNetworkConnection(@androidx.annotation.NonNull android.content.Context context) {
        try {
            android.net.ConnectivityManager cm =
                    androidx.core.content.ContextCompat.getSystemService(context,
                            android.net.ConnectivityManager.class);
            if (cm == null) {
                // Assume yes: a wrong "no" would block a download the user can otherwise make.
                return true;
            }
            android.net.Network network = cm.getActiveNetwork();
            if (network == null) {
                return false;
            }
            android.net.NetworkCapabilities caps = cm.getNetworkCapabilities(network);
            return caps != null
                    && caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    && caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED);
        } catch (Exception e) {
            return true;
        }
    }

    /**
     * A soft confirmation pulse when an optional component finishes installing or is removed.
     *
     * <p>Deliberately gentler than the recording pulses: this is a background convenience, not
     * a capture event, so it should register as "that landed" rather than interrupt. Uses the
     * short duration from the same master Haptic feedback toggle that governs every other
     * pulse in the app, so turning haptics off silences this too.
     */
    public static void vibrateAssetInstalled(android.content.Context context) {
        try {
            com.fadcam.SharedPreferencesManager prefs =
                    com.fadcam.SharedPreferencesManager.getInstance(context);
            if (!hapticsAllowedForUi(context)) {
                com.fadcam.FLog.d("Haptics", "asset installed: skipped, UI haptics off");
                return;
            }
            com.fadcam.FLog.d("Haptics", "asset installed: pulse");
            // Fixed and short on purpose: a component install is not a user-configurable event
            // the way recording start/stop are, so it does not read a duration preference.
            vibrateEvent(context, 18L);
        } catch (Exception ignored) {
        }
    }

    /**
     * A rising three-pulse flourish for the moment the third component completes the set.
     *
     * <p>Distinct from the single install pulse on purpose: the screen shows a completed machine
     * at that point, and the haptic is what makes the completion feel like an event rather than
     * just one more install. Escalating durations with even gaps, ending cleanly.
     */
    public static void vibrateAllAssetsReady(android.content.Context context) {
        try {
            com.fadcam.SharedPreferencesManager prefs =
                    com.fadcam.SharedPreferencesManager.getInstance(context);
            if (!hapticsAllowedForUi(context)) {
                com.fadcam.FLog.d("Haptics", "all assets ready: skipped, UI haptics off");
                return;
            }
            com.fadcam.FLog.d("Haptics", "all assets ready: flourish");
            android.os.Vibrator vibrator =
                    androidx.core.content.ContextCompat.getSystemService(context,
                            android.os.Vibrator.class);
            if (vibrator == null || !vibrator.hasVibrator()) {
                return;
            }
            long[] pattern = {0L, 16L, 44L, 22L, 44L, 30L};
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                vibrator.vibrate(android.os.VibrationEffect.createWaveform(pattern, -1));
            } else {
                vibrator.vibrate(pattern, -1);
            }
        } catch (Exception ignored) {
        }
    }

    /** Two short pulses, for removing a component: distinct from the single install pulse. */
    public static void vibrateAssetRemoved(android.content.Context context) {
        try {
            com.fadcam.SharedPreferencesManager prefs =
                    com.fadcam.SharedPreferencesManager.getInstance(context);
            if (!hapticsAllowedForUi(context)) {
                com.fadcam.FLog.d("Haptics", "asset removed: skipped, UI haptics off");
                return;
            }
            com.fadcam.FLog.d("Haptics", "asset removed: double pulse");
            android.os.Vibrator vibrator =
                    androidx.core.content.ContextCompat.getSystemService(context,
                            android.os.Vibrator.class);
            if (vibrator == null || !vibrator.hasVibrator()) {
                return;
            }
            long[] pattern = {0L, 14L, 60L, 14L};
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                vibrator.vibrate(android.os.VibrationEffect.createWaveform(pattern, -1));
            } else {
                vibrator.vibrate(pattern, -1);
            }
        } catch (Exception ignored) {
        }
    }

    /**
     * Longer vibration when a recording STOPS (distinct from the start pulse).
     * Duration is user-configurable; gated by the master toggle.
     */
    public static void vibrateRecordingStop(android.content.Context context) {
        try {
            com.fadcam.SharedPreferencesManager prefs =
                    com.fadcam.SharedPreferencesManager.getInstance(context);
            if (!prefs.isHapticFeedbackEnabled()) {
                return;
            }
            long ms = prefs.getHapticStopDurationMs();
            if (ms > 0L) {
                vibrateEvent(context, ms);
            }
        } catch (Exception ignored) {
        }
    }

    /**
     * Whether UI-touch haptics are allowed: master toggle AND the
     * "Buttons & controls" group toggle (both default ON).
     */
    public static boolean hapticsAllowedForUi(android.content.Context context) {
        try {
            com.fadcam.SharedPreferencesManager prefs =
                    com.fadcam.SharedPreferencesManager.getInstance(context);
            return prefs.isHapticFeedbackEnabled() && prefs.isHapticUiEnabled();
        } catch (Exception e) {
            return true;
        }
    }

    /** Whether number-picker wheel/confirm haptics are allowed: master + picker group. */
    public static boolean hapticsAllowedForPicker(android.content.Context context) {
        try {
            com.fadcam.SharedPreferencesManager prefs =
                    com.fadcam.SharedPreferencesManager.getInstance(context);
            return prefs.isHapticFeedbackEnabled() && prefs.isHapticPickerEnabled();
        } catch (Exception e) {
            return true;
        }
    }

    @androidx.annotation.Nullable
    private static android.app.Activity findActivity(android.content.Context context) {
        android.content.Context c = context;
        while (c instanceof android.content.ContextWrapper) {
            if (c instanceof android.app.Activity) return (android.app.Activity) c;
            c = ((android.content.ContextWrapper) c).getBaseContext();
        }
        return null;
    }

    private static volatile long lastPressTickUptimeMs;
    private static volatile long lastSidebarHapticUptimeMs;
    private static volatile long suppressSidebarHapticUntilUptimeMs;

    /**
     * Call right before showing a sidebar from a button that already emitted its own
     * press tick, so the sheet's onStart does not fire a second haptic.
     */
    public static void suppressNextSidebarHaptic() {
        suppressSidebarHapticUntilUptimeMs =
                android.os.SystemClock.uptimeMillis() + 1500L;
    }

    /**
     * Subtle system-tuned haptic for side-sheet open/close (Home, Records, Lab).
     * Uses the same CLOCK_TICK feedback as button press ticks instead of a raw
     * vibrator pulse, so it respects device haptic intensity and feels light.
     * Debounced against a just-fired press tick so clicking a hamburger produces
     * one haptic (the button tick), not two stacked pulses.
     */
    public static void vibrateSidebarOpenClose(android.content.Context context) {
        try {
            if (!hapticsAllowedForUi(context)) return;
            long now = android.os.SystemClock.uptimeMillis();
            if (now <= suppressSidebarHapticUntilUptimeMs) {
                suppressSidebarHapticUntilUptimeMs = 0L;
                return;
            }
            if (now - lastPressTickUptimeMs < 260L) return;
            if (now - lastSidebarHapticUptimeMs < 160L) return;
            android.app.Activity activity = findActivity(context);
            if (activity == null || activity.getWindow() == null) return;
            android.view.View decor = activity.getWindow().getDecorView();
            if (decor == null) return;
            lastSidebarHapticUptimeMs = now;
            decor.performHapticFeedback(
                    android.view.HapticFeedbackConstants.CLOCK_TICK);
        } catch (Exception ignored) {
        }
    }

    /**
     * Double-pulse ("heartbeat") vibration for the TORCH — deliberately
     * different from the single recording pulses, and ASYMMETRIC so on/off is
     * memorable: turning ON beats firm-then-soft, turning OFF beats
     * soft-then-firm. Durations are short (55 / 35 ms by default) and amplitudes
     * are modest so the two ticks feel light rather than like two strong buzzes.
     * Gated by the master toggle, Buttons &amp; controls toggle, and torch preset.
     */
    public static void vibrateTorchShortcut(android.content.Context context, boolean turningOn) {
        try {
            com.fadcam.SharedPreferencesManager prefs =
                    com.fadcam.SharedPreferencesManager.getInstance(context);
            if (!hapticsAllowedForUi(context)) {
                return;
            }
            String preset = prefs.getHapticTorchPreset();
            if (com.fadcam.SharedPreferencesManager.HAPTIC_PRESET_OFF.equals(preset)) {
                return;
            }
            long p1 = 55L;
            long p2 = 35L;
            if (com.fadcam.SharedPreferencesManager.HAPTIC_PRESET_CUSTOM.equals(preset)) {
                p1 = Math.max(10L, Math.min(10_000L, prefs.getHapticTorchPulse1Ms()));
                p2 = Math.max(10L, Math.min(10_000L, prefs.getHapticTorchPulse2Ms()));
            }
            vibrateTorchPulses(context, p1, p2, turningOn);
        } catch (Exception ignored) {
        }
    }

    /**
     * Preview the torch heartbeat with explicit beat lengths (used by the pulse
     * length picker). Unlike {@link #vibrateTorchShortcut}, this still plays when
     * the saved torch preset is Off, because the user is auditioning a custom
     * choice before saving it. Amplitudes still follow Soft/Default/Strong.
     */
    public static void vibrateTorchPulsePreview(android.content.Context context,
            long pulse1Ms, long pulse2Ms, boolean turningOn) {
        try {
            if (!hapticsAllowedForUi(context)) {
                return;
            }
            vibrateTorchPulses(context, pulse1Ms, pulse2Ms, turningOn, true);
        } catch (Exception ignored) {
        }
    }

    private static void vibrateTorchPulses(android.content.Context context,
            long pulse1Ms, long pulse2Ms, boolean turningOn) {
        vibrateTorchPulses(context, pulse1Ms, pulse2Ms, turningOn, false);
    }

    /**
     * Gentle heartbeat vibration for the torch: two short light ticks instead of a
     * heavy buzz. Amplitude presets are centralised here so every torch entry point
     * (Home button, mini-app, shortcut, tile, settings preview) stays in sync:
     * Soft 55/28, Default 110/55, Strong 192/96 (out of 255).
     */
    @SuppressWarnings("deprecation") // pre-O vibrate(pattern, repeat) fallback
    private static void vibrateTorchPulses(android.content.Context context,
            long pulse1Ms, long pulse2Ms, boolean turningOn, boolean previewOverride) {
        try {
            com.fadcam.SharedPreferencesManager prefs =
                    com.fadcam.SharedPreferencesManager.getInstance(context);
            if (!hapticsAllowedForUi(context)) {
                return;
            }
            String preset = prefs.getHapticTorchPreset();
            if (!previewOverride
                    && com.fadcam.SharedPreferencesManager.HAPTIC_PRESET_OFF.equals(preset)) {
                return;
            }
            int strong;
            int soft;
            if (com.fadcam.SharedPreferencesManager.HAPTIC_PRESET_SOFT.equals(preset)) {
                strong = 55;
                soft = 28;
            } else if (com.fadcam.SharedPreferencesManager.HAPTIC_PRESET_STRONG.equals(preset)) {
                strong = 192;
                soft = 96;
            } else {
                strong = 110;
                soft = 55;
            }
            long p1 = Math.max(10L, Math.min(10_000L, pulse1Ms));
            long p2 = Math.max(10L, Math.min(10_000L, pulse2Ms));
            int amp1 = turningOn ? strong : soft;
            int amp2 = turningOn ? soft : strong;
            android.os.Vibrator vibrator = androidx.core.content.ContextCompat.getSystemService(context, android.os.Vibrator.class);
            if (vibrator == null || !vibrator.hasVibrator()) {
                return;
            }
            // Two soft ticks: [start, p1, gap, p2] — close enough to read as one gesture.
            long[] pattern = new long[]{0L, p1, 70L, p2};
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                vibrator.vibrate(android.os.VibrationEffect.createWaveform(
                        pattern, new int[]{0, amp1, 0, amp2}, /* repeat= */ -1));
            } else {
                vibrator.vibrate(pattern, /* repeat= */ -1);
            }
        } catch (Exception ignored) {
        }
    }

    /** Preview an explicit one-shot duration (custom start/stop pulse picker). */
    @SuppressWarnings("deprecation") // pre-O vibrate(long) fallback
    public static void vibratePulsePreview(android.content.Context context, long durationMs) {
        try {
            com.fadcam.SharedPreferencesManager prefs =
                    com.fadcam.SharedPreferencesManager.getInstance(context);
            if (!prefs.isHapticFeedbackEnabled()) {
                return;
            }
            long ms = Math.max(0L, Math.min(10_000L, durationMs));
            if (ms > 0L) {
                vibrateEvent(context, ms);
            }
        } catch (Exception ignored) {
        }
    }

    /**
     * Short tick for the final 10 seconds of the recording countdown. Subtle
     * (30 ms) while time remains, escalating to a firmer 70 ms pulse for the
     * last three seconds. Gated by the master toggle + "Buttons & controls".
     */
    @SuppressWarnings("deprecation") // pre-O vibrate(long) fallback
    public static void vibrateCountdownTick(android.content.Context context, int remainingSeconds) {
        try {
            if (!hapticsAllowedForUi(context)) {
                return;
            }
            android.os.Vibrator vibrator = androidx.core.content.ContextCompat.getSystemService(context, android.os.Vibrator.class);
            if (vibrator == null || !vibrator.hasVibrator()) {
                return;
            }
            long ms = remainingSeconds <= 3 ? 70L : 30L;
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                vibrator.vibrate(android.os.VibrationEffect.createOneShot(
                        ms, android.os.VibrationEffect.DEFAULT_AMPLITUDE));
            } else {
                vibrator.vibrate(ms);
            }
        } catch (Exception ignored) {
        }
    }

    /**
     * Subtle CLOCK-TICK haptic for slider drags (EV, zoom, volume, speed, font
     * size, opacity…), matching the quick-actions reorder feel. One tick per
     * discrete step, throttled so fast sweeps don't buzz. Gated by the master
     * toggle + "Buttons & controls".
     */
    private static long lastSliderTickAtMs = 0L;

    @SuppressWarnings("deprecation") // pre-O vibrate(long) fallback
    public static void vibrateSliderTick(android.content.Context context) {
        try {
            if (!hapticsAllowedForUi(context)) {
                return;
            }
            long now = android.os.SystemClock.elapsedRealtime();
            if (now - lastSliderTickAtMs < 40L) {
                return;
            }
            lastSliderTickAtMs = now;
            android.os.Vibrator vibrator = androidx.core.content.ContextCompat.getSystemService(context, android.os.Vibrator.class);
            if (vibrator == null || !vibrator.hasVibrator()) {
                return;
            }
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                // Same effect as HapticFeedbackConstants.CLOCK_TICK.
                vibrator.vibrate(android.os.VibrationEffect.createPredefined(
                        android.os.VibrationEffect.EFFECT_TICK));
            } else if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                vibrator.vibrate(android.os.VibrationEffect.createOneShot(
                        12L, android.os.VibrationEffect.DEFAULT_AMPLITUDE));
            } else {
                vibrator.vibrate(12L);
            }
        } catch (Exception ignored) {
        }
    }

    public static void attachPressScaleRow(final android.view.View v, final float scale) {
        if (v == null) return;
        v.setOnTouchListener((view, event) -> {
            switch (event.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    view.animate().cancel();
                    view.animate().alpha(0.65f).setDuration(80L).start();
                    break;
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL:
                    view.animate().cancel();
                    view.animate().alpha(1f).setDuration(150L).start();
                    break;
                default:
                    break;
            }
            return false; // never consume — clicks/long-clicks still fire
        });
    }

    /**
     * Recursively attaches the row press effect (dim + native ripple) to every
     * clickable row in a settings screen. Skips compound widgets (switches,
     * sliders, checkboxes) that manage their own touch feedback. Idempotent
     * via a tag, so it is safe to call from any fragment.
     */
    public static void attachPressScaleToClickableRows(final android.view.View root) {
        if (root == null) return;
        boolean isCompound = root instanceof android.widget.CompoundButton
                || root instanceof android.widget.SeekBar
                || root instanceof android.widget.RatingBar;
        // Rows hosting a toggle (custom avatar switch / compound widget) must NOT
        // get the press effect — the toggle is the feedback there.
        boolean containsToggle = root instanceof android.view.ViewGroup
                && containsToggleDescendant((android.view.ViewGroup) root);
        if (!isCompound && !containsToggle && root.isClickable()
                && root.getTag(R.id.press_scale_attached) == null) {
            attachPressScaleRow(root, 1.03f);
            root.setTag(R.id.press_scale_attached, Boolean.TRUE);
        }
        if (root instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) root;
            for (int i = 0; i < g.getChildCount(); i++) {
                attachPressScaleToClickableRows(g.getChildAt(i));
            }
        }
    }

    /** True if the group contains a compound widget or the custom AvatarToggleView. */
    private static boolean containsToggleDescendant(android.view.ViewGroup group) {
        for (int i = 0; i < group.getChildCount(); i++) {
            android.view.View child = group.getChildAt(i);
            if (child instanceof android.widget.CompoundButton
                    || child instanceof android.widget.SeekBar
                    || child instanceof android.widget.RatingBar
                    || child.getClass().getSimpleName().contains("AvatarToggleView")) {
                return true;
            }
            if (child instanceof android.view.ViewGroup
                    && containsToggleDescendant((android.view.ViewGroup) child)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Pill-style tap animation for buttons: press scales the view up slightly,
     * release settles it back. Matches the mode pill's press nudge + overshoot
     * settle so all home controls feel consistent.
     *
     * @param v the view to animate
     * @param scale the scale while pressed (e.g. 1.06f)
     * @param spring true = overshoot bounce on release (buttons), false = smooth
     *               single-motion settle (wide rows — the overshoot would read
     *               as a visible "bubble" on large surfaces)
     */
    /**
     * Pill-style tap animation for BUTTONS: press scales the view up slightly,
     * release settles it back. Matches the mode pill's press nudge + overshoot
     * settle so all home controls feel consistent. The button's containers are
     * unclipped up to the first scrollable ancestor so the growth shows
     * (buttons are small contained views — unlike wide rows, this never leaks
     * into scrollable content; rows use the press effect instead).
     *
     * @param v the view to animate
     * @param scale the scale while pressed (e.g. 1.06f)
     * @param spring true = overshoot bounce on release (buttons), false = smooth
     *               single-motion settle
     */
    private static boolean isScrollable(android.view.View v) {
        return v instanceof android.widget.ScrollView
                || v instanceof android.widget.HorizontalScrollView
                || v instanceof androidx.core.widget.NestedScrollView
                || v instanceof android.widget.AbsListView
                || v instanceof androidx.recyclerview.widget.RecyclerView;
    }

    private static void unclipAncestorsForScale(final android.view.View v) {
        try {
            android.view.ViewParent p = v.getParent();
            while (p instanceof android.view.ViewGroup) {
                android.view.ViewGroup g = (android.view.ViewGroup) p;
                if (isScrollable(g)) {
                    break; // never unclip scroll containers or anything above
                }
                g.setClipChildren(false);
                g.setClipToPadding(false);
                p = p.getParent();
            }
        } catch (Exception ignored) {
        }
    }

    /**
     * Press-scale for a touch target that animates its COMPANION views in
     * sync (e.g., a home tile button + its value label overlay). The label
     * scales and settles together with the button so the whole control feels
     * like one unit. Uses the same bounded unclipping as the button variant.
     * Touches are never consumed.
     *
     * @param touchTarget the view that receives the touch
     * @param scale the scale while pressed (e.g. 1.06f)
     * @param companions extra views (labels, badges) animated in sync
     */
    public static void attachPressScaleWithCompanions(
            final android.view.View touchTarget, final float scale,
            final android.view.View... companions) {
        attachPressScaleWithCompanionsInternal(touchTarget, scale, true, companions);
    }

    /**
     * Companion-synced press-scale without the touch-down tick. Used by controls
     * that own a richer semantic haptic on click (e.g. the torch double-pulse),
     * so a press does not add an extra tick on top of that event.
     */
    public static void attachPressScaleWithCompanionsNoHaptic(
            final android.view.View touchTarget, final float scale,
            final android.view.View... companions) {
        attachPressScaleWithCompanionsInternal(touchTarget, scale, false, companions);
    }

    private static void attachPressScaleWithCompanionsInternal(
            final android.view.View touchTarget, final float scale,
            final boolean haptic, final android.view.View... companions) {
        if (touchTarget == null) {
            return;
        }
        unclipAncestorsForScale(touchTarget);
        touchTarget.setOnTouchListener((view, event) -> {
            switch (event.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    if (haptic) pressTick(view);
                    animateScaleSync(view, scale, companions);
                    break;
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL:
                    animateRestoreSync(view, companions);
                    break;
                default:
                    break;
            }
            return false; // never consume — clicks/long-clicks still fire
        });
    }

    /** Gated press tick for buttons/controls (master + Buttons & controls). */
    public static void pressTick(android.view.View view) {
        try {
            if (view == null) return;
            if (hapticsAllowedForUi(view.getContext())) {
                lastPressTickUptimeMs = android.os.SystemClock.uptimeMillis();
                view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
            }
        } catch (Exception ignored) {
        }
    }

    /** Context-only press tick for haptics that are not tied to one control view. */
    public static void pressTick(android.content.Context context) {
        try {
            if (context == null || !hapticsAllowedForUi(context)) return;
            android.app.Activity activity = findActivity(context);
            if (activity == null || activity.getWindow() == null) return;
            android.view.View decor = activity.getWindow().getDecorView();
            if (decor != null) pressTick(decor);
        } catch (Exception ignored) {
        }
    }

    private static void animateScaleSync(android.view.View v, float scale,
            android.view.View[] companions) {
        v.animate().cancel();
        v.animate().scaleX(scale).scaleY(scale).setDuration(90)
                .setInterpolator(new android.view.animation.DecelerateInterpolator())
                .start();
        if (companions != null) {
            // Companions (small value labels, e.g. 6.5sp) need a STRONGER
            // scale to grow visibly — scaling a tiny label by 1.06 is
            // imperceptible. Amplify the growth so the label pops together
            // with its button.
            float companionScale = 1f + (scale - 1f) * 3.5f;
            for (android.view.View c : companions) {
                if (c == null) {
                    continue;
                }
                c.animate().cancel();
                c.animate().scaleX(companionScale).scaleY(companionScale).setDuration(90)
                        .setInterpolator(new android.view.animation.DecelerateInterpolator())
                        .start();
            }
        }
    }

    private static void animateRestoreSync(android.view.View v,
            android.view.View[] companions) {
        v.animate().cancel();
        v.animate().scaleX(1f).scaleY(1f).setDuration(220)
                .setInterpolator(new android.view.animation.OvershootInterpolator(1.4f))
                .start();
        if (companions != null) {
            for (android.view.View c : companions) {
                if (c == null) {
                    continue;
                }
                c.animate().cancel();
                c.animate().scaleX(1f).scaleY(1f).setDuration(220)
                        .setInterpolator(new android.view.animation.OvershootInterpolator(1.4f))
                        .start();
            }
        }
    }

    public static void attachPressScale(final android.view.View v, final float scale, final boolean spring) {
        attachPressScaleInternal(v, scale, spring, true);
    }

    /** Press-scale for buttons whose click listener emits the single semantic haptic itself. */
    public static void attachPressScaleNoHaptic(final android.view.View v) {
        attachPressScaleInternal(v, 1.06f, true, false);
    }

    private static void attachPressScaleInternal(final android.view.View v,
            final float scale, final boolean spring, final boolean haptic) {
        if (v == null) return;
        unclipAncestorsForScale(v);
        v.setOnTouchListener((view, event) -> {
            switch (event.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    // Central press haptic: every button/tile using the press-scale
                    // helper gets the same gated tick (master + Buttons & controls).
                    if (haptic) pressTick(view);
                    view.animate().scaleX(scale).scaleY(scale)
                            .setDuration(90)
                            .setInterpolator(new android.view.animation.DecelerateInterpolator())
                            .start();
                    break;
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL:
                    if (spring) {
                        view.animate().scaleX(1f).scaleY(1f)
                                .setDuration(220)
                                .setInterpolator(new android.view.animation.OvershootInterpolator(1.4f))
                                .start();
                    } else {
                        view.animate().scaleX(1f).scaleY(1f)
                                .setDuration(180)
                                .setInterpolator(new androidx.interpolator.view.animation.FastOutSlowInInterpolator())
                                .start();
                    }
                    break;
            }
            return false; // never consume — clicks/long-clicks still fire
        });
    }
}
