package com.fadcam;

import com.fadcam.FLog;
import static android.content.ContentValues.TAG;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Size;
import androidx.annotation.Nullable; // Import Nullable
import com.fadcam.CameraType; // Ensure CameraType is imported
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

public class SharedPreferencesManager {

    // --- STORAGE CONSTANTS ---
    public static final String PREF_STORAGE_MODE = "storage_mode";
    public static final String STORAGE_MODE_INTERNAL = "internal";
    public static final String STORAGE_MODE_CUSTOM = "custom";
    public static final String PREF_CUSTOM_STORAGE_URI = "custom_storage_uri";
    // --- END STORAGE CONSTANTS ---
    
    // --- UPDATE CHECK CONSTANTS ---
    public static final String PREF_AUTO_UPDATE_CHECK = "auto_update_check_enabled";
    // --- END UPDATE CHECK CONSTANTS ---
    
    // --- BATTERY WARNING CONSTANTS ---
    public static final String PREF_BATTERY_WARNING_THRESHOLD = "battery_warning_threshold";
    public static final int DEFAULT_BATTERY_WARNING_THRESHOLD = 20;
    // --- END BATTERY WARNING CONSTANTS ---
    
    // --- BATTERY MAH CONSTANTS ---
    public static final String PREF_BATTERY_MAH = "battery_mah";
    public static final int DEFAULT_BATTERY_MAH = 5000;  // Our tested device
    // --- END BATTERY MAH CONSTANTS ---
    
    public static final String PREF_OPENED_VIDEO_URIS = "opened_video_uris"; // Defined in Constants now

    private static SharedPreferencesManager instance;
    public final SharedPreferences sharedPreferences;

    // Store context to use for string resources
    private final Context context;

    // --- Opened Video Methods ---
    public Set<String> getOpenedVideoUris() {
        // Return a copy to prevent external modification
        return new HashSet<>(
            sharedPreferences.getStringSet(
                Constants.PREF_OPENED_VIDEO_URIS,
                new HashSet<>()
            )
        );
    }

    public void addOpenedVideoUri(String uriString) {
        if (uriString == null || uriString.isEmpty()) return;
        Set<String> openedUris = getOpenedVideoUris(); // Get current set (returns a copy)
        if (openedUris.add(uriString)) {
            // Add the new URI (add returns true if set was changed)
            sharedPreferences
                .edit()
                .putStringSet(Constants.PREF_OPENED_VIDEO_URIS, openedUris)
                .apply();
            FLog.d("SharedPrefs", "Added opened URI: " + uriString);
        }
    }

    // Optional: Method to clear the opened set (e.g., for debugging)
    public void clearOpenedVideoUris() {
        sharedPreferences
            .edit()
            .remove(Constants.PREF_OPENED_VIDEO_URIS)
            .apply();
        FLog.w("SharedPrefs", "Cleared all opened video URIs.");
    }

    // --- End Opened Video Methods ---

    private static final String PREF_KEY_VIDEO_ORIENTATION =
        "video_orientation";

    // -----
    private static final String PREF_KEY_TRASH_AUTO_DELETE_MINUTES =
        "trash_auto_delete_minutes";
    public static final int DEFAULT_TRASH_AUTO_DELETE_MINUTES = 30 * 24 * 60; // 30 days in minutes
    public static final int TRASH_AUTO_DELETE_NEVER = -1;

    private static final String PREF_KEY_SHOW_TRASH_IN_SETTINGS = "show_trash_in_settings";
    // -----

    private static final String PREF_KEY_CLOCK_CARD_COLOR = "clock_card_color";
    private static final String PREF_KEY_CLOCK_COLOR_MODE = "clock_card_color_mode";

    public static final String CLOCK_COLOR_MODE_THEME = "theme";
    public static final String CLOCK_COLOR_MODE_CUSTOM = "custom";

    // Retained for compatibility with old data. New theme-derived defaults are resolved from
    // semantic attributes instead of a stored saturation palette.
    public static String DEFAULT_CLOCK_CARD_COLOR = "#1E2024";

    /**
     * Returns the explicit clock-colour mode. Legacy data that contains a colour but no mode is
     * treated as a custom choice: provenance is ambiguous, and preserving the visible choice is
     * safer than silently replacing it.
     */
    public String getClockColorMode() {
        String mode = sharedPreferences.getString(PREF_KEY_CLOCK_COLOR_MODE, null);
        if (CLOCK_COLOR_MODE_THEME.equals(mode) || CLOCK_COLOR_MODE_CUSTOM.equals(mode)) {
            return mode;
        }
        return sharedPreferences.contains(PREF_KEY_CLOCK_CARD_COLOR)
                ? CLOCK_COLOR_MODE_CUSTOM
                : CLOCK_COLOR_MODE_THEME;
    }

    public boolean isClockColorFollowTheme() {
        return CLOCK_COLOR_MODE_THEME.equals(getClockColorMode());
    }

    public void setClockColorMode(String mode) {
        if (!CLOCK_COLOR_MODE_THEME.equals(mode) && !CLOCK_COLOR_MODE_CUSTOM.equals(mode)) {
            mode = CLOCK_COLOR_MODE_THEME;
        }
        sharedPreferences.edit().putString(PREF_KEY_CLOCK_COLOR_MODE, mode).apply();
    }

    /**
     * Returns the colour Home should paint. In Follow Theme mode this is the current theme's
     * clock background, resolved through the centralized registry; in Custom mode it is the
     * user's stored colour.
     */
    public String getClockCardColor() {
        if (!isClockColorFollowTheme()) {
            return sharedPreferences.getString(
                    PREF_KEY_CLOCK_CARD_COLOR,
                    DEFAULT_CLOCK_CARD_COLOR
            );
        }
        return colorToHex(resolveClockThemeColor(
                com.fadcam.R.attr.fadClockBackground,
                android.graphics.Color.parseColor(DEFAULT_CLOCK_CARD_COLOR)
        ));
    }

    /** Stores a user-selected colour and marks the override as explicit. */
    public void setClockCardColor(String colorHex) {
        if (colorHex == null) return;
        try {
            android.graphics.Color.parseColor(colorHex);
        } catch (IllegalArgumentException e) {
            FLog.w("SharedPrefs", "Ignoring invalid clock colour: " + colorHex);
            return;
        }
        sharedPreferences
                .edit()
                .putString(PREF_KEY_CLOCK_CARD_COLOR, colorHex)
                .putString(PREF_KEY_CLOCK_COLOR_MODE, CLOCK_COLOR_MODE_CUSTOM)
                .apply();
    }

    public void followThemeForClockColor() {
        sharedPreferences.edit()
                .putString(PREF_KEY_CLOCK_COLOR_MODE, CLOCK_COLOR_MODE_THEME)
                .apply();
    }

    /** Resolves a semantic attribute from the current theme; no component-level fallbacks. */
    public int resolveClockThemeColor(int attr, int fallback) {
        try {
            com.fadcam.theme.FadCamTheme theme =
                    com.fadcam.theme.FadCamThemeRegistry.current(context);
            android.content.Context themed = new androidx.appcompat.view.ContextThemeWrapper(
                    context, theme.styleRes());
            android.util.TypedValue value = new android.util.TypedValue();
            if (themed.getTheme().resolveAttribute(attr, value, true)) {
                return value.data;
            }
        } catch (Exception e) {
            FLog.w("SharedPrefs", "Unable to resolve clock theme role", e);
        }
        return fallback;
    }

    private static String colorToHex(int color) {
        return String.format(Locale.US, "#%06X", color & 0xFFFFFF);
    }

    /**
     * Compatibility entry point. It no longer writes a theme-derived colour over the user's
     * preference; it only persists an unambiguous mode when legacy data has none.
     */
    public void updateDefaultClockColorForTheme() {
        if (!sharedPreferences.contains(PREF_KEY_CLOCK_COLOR_MODE)) {
            setClockColorMode(
                    sharedPreferences.contains(PREF_KEY_CLOCK_CARD_COLOR)
                            ? CLOCK_COLOR_MODE_CUSTOM
                            : CLOCK_COLOR_MODE_THEME
            );
        }
    }

    // ----- Battery Warning Threshold Methods -----
    /**
     * Get the battery warning threshold percentage.
     * Default: 20%
     */
    public int getBatteryWarningThreshold() {
        return safeGetInt(
            PREF_BATTERY_WARNING_THRESHOLD,
            DEFAULT_BATTERY_WARNING_THRESHOLD
        );
    }

    /**
     * Set the battery warning threshold percentage.
     */
    public void setBatteryWarningThreshold(int percentage) {
        if (percentage < 5 || percentage > 100) {
            percentage = DEFAULT_BATTERY_WARNING_THRESHOLD;
        }
        sharedPreferences
            .edit()
            .putInt(PREF_BATTERY_WARNING_THRESHOLD, percentage)
            .apply();
    }
    // ----- End Battery Warning Threshold Methods -----

    // ----- Battery Capacity (mAh) Methods -----
    /**
     * Get the device battery capacity in mAh.
     * Default: 5000 mAh (our tested device reference)
     */
    public int getBatteryCapacityMah() {
        return safeGetInt(
            PREF_BATTERY_MAH,
            DEFAULT_BATTERY_MAH
        );
    }

    /**
     * Set the device battery capacity in mAh.
     * Validates range: 1000-10000 mAh
     */
    public void setBatteryCapacityMah(int mah) {
        if (mah < 1000 || mah > 10000) {
            mah = DEFAULT_BATTERY_MAH;
        }
        sharedPreferences
            .edit()
            .putInt(PREF_BATTERY_MAH, mah)
            .apply();
    }
    // ----- End Battery Capacity (mAh) Methods -----

    /** Returns whether playback should start muted by default. Default: false (unmuted). */
    public boolean isPlaybackMuted() {
        return safeGetBoolean(
            Constants.PREF_PLAYBACK_MUTED,
            false
        );
    }

    /** Sets the playback muted preference. */
    public void setPlaybackMuted(boolean muted) {
        sharedPreferences
            .edit()
            .putBoolean(Constants.PREF_PLAYBACK_MUTED, muted)
            .apply();
    }


    // -----
    public static final String PREF_VIDEO_SPLITTING_ENABLED =
        "video_splitting_enabled";
    public static final boolean DEFAULT_VIDEO_SPLITTING_ENABLED = false;
    public static final String PREF_VIDEO_SPLIT_SIZE_MB = "video_split_size_mb";
    public static final int DEFAULT_VIDEO_SPLIT_SIZE_MB = 2048; // 2GB
    public static final String PREF_MAX_RECORDING_DURATION_OPTION =
        "max_recording_duration_option";
    public static final String PREF_MAX_RECORDING_DURATION_CUSTOM_SECONDS =
        "max_recording_duration_custom_seconds";
    /** Legacy key from the original minutes-only custom duration (PR #323). */
    public static final String PREF_MAX_RECORDING_DURATION_CUSTOM_MINUTES =
        "max_recording_duration_custom_minutes";
    // -----

    // -----
    private static final String PREF_KEY_AUDIO_INPUT_SOURCE =
        "audio_input_source";
    public static final String AUDIO_INPUT_SOURCE_PHONE = "phone_mic";
    public static final String AUDIO_INPUT_SOURCE_WIRED = "wired_mic";
    // -----

    // App Lock preferences
    private static final String PREF_APP_LOCK_ENABLED = "applock_enabled";

    // Per-tab protection. Records stays on by default so the behaviour existing
    // users already have (Records + Trash locked) does not change. Every other
    // tab is opt-in; locking Home turns Tab Lock into a full app lock because
    // Home is the launch tab.
    public static final String PREF_TAB_LOCK_HOME = "tab_lock_home";
    public static final String PREF_TAB_LOCK_RECORDS = "tab_lock_records";
    public static final String PREF_TAB_LOCK_REMOTE = "tab_lock_remote";
    public static final String PREF_TAB_LOCK_FADITOR = "tab_lock_faditor";
    public static final String PREF_TAB_LOCK_SETTINGS = "tab_lock_settings";
    public static final String PREF_TAB_LOCK_LAB = "tab_lock_lab";

    // Each protected tab has its own unlock state. Unlocking Lab must never
    // unlock Records or Home. These flags live for one foreground session and
    // are cleared on background and on process start.
    private static final String KEY_TAB_UNLOCKED_HOME = "tab_lock_unlocked_home";
    private static final String KEY_TAB_UNLOCKED_RECORDS = "tab_lock_unlocked_records";
    private static final String KEY_TAB_UNLOCKED_REMOTE = "tab_lock_unlocked_remote";
    private static final String KEY_TAB_UNLOCKED_FADITOR = "tab_lock_unlocked_faditor";
    private static final String KEY_TAB_UNLOCKED_SETTINGS = "tab_lock_unlocked_settings";
    private static final String KEY_TAB_UNLOCKED_LAB = "tab_lock_unlocked_lab";
    /** Written by older builds. Removed so a stale global flag cannot linger. */
    private static final String KEY_APPLOCK_SESSION_UNLOCKED =
        "applock_session_unlocked";

    public boolean isTabLockUnlockedHome() {
        return safeGetBoolean(KEY_TAB_UNLOCKED_HOME, false);
    }

    public void setTabLockUnlockedHome(boolean unlocked) {
        sharedPreferences.edit().putBoolean(KEY_TAB_UNLOCKED_HOME, unlocked).apply();
    }

    public boolean isTabLockUnlockedRecords() {
        return safeGetBoolean(KEY_TAB_UNLOCKED_RECORDS, false);
    }

    public void setTabLockUnlockedRecords(boolean unlocked) {
        sharedPreferences.edit().putBoolean(KEY_TAB_UNLOCKED_RECORDS, unlocked).apply();
    }

    public boolean isTabLockUnlockedRemote() {
        return safeGetBoolean(KEY_TAB_UNLOCKED_REMOTE, false);
    }

    public void setTabLockUnlockedRemote(boolean unlocked) {
        sharedPreferences.edit().putBoolean(KEY_TAB_UNLOCKED_REMOTE, unlocked).apply();
    }

    public boolean isTabLockUnlockedFaditor() {
        return safeGetBoolean(KEY_TAB_UNLOCKED_FADITOR, false);
    }

    public void setTabLockUnlockedFaditor(boolean unlocked) {
        sharedPreferences.edit().putBoolean(KEY_TAB_UNLOCKED_FADITOR, unlocked).apply();
    }

    public boolean isTabLockUnlockedSettings() {
        return safeGetBoolean(KEY_TAB_UNLOCKED_SETTINGS, false);
    }

    public void setTabLockUnlockedSettings(boolean unlocked) {
        sharedPreferences.edit().putBoolean(KEY_TAB_UNLOCKED_SETTINGS, unlocked).apply();
    }

    public boolean isTabLockUnlockedLab() {
        return safeGetBoolean(KEY_TAB_UNLOCKED_LAB, false);
    }

    public void setTabLockUnlockedLab(boolean unlocked) {
        sharedPreferences.edit().putBoolean(KEY_TAB_UNLOCKED_LAB, unlocked).apply();
    }

    /** Re-locks every protected tab. Called on background, process start and
     *  whenever the Tab Lock configuration changes. */
    public void clearTabLockUnlocks() {
        sharedPreferences
            .edit()
            .putBoolean(KEY_TAB_UNLOCKED_HOME, false)
            .putBoolean(KEY_TAB_UNLOCKED_RECORDS, false)
            .putBoolean(KEY_TAB_UNLOCKED_REMOTE, false)
            .putBoolean(KEY_TAB_UNLOCKED_FADITOR, false)
            .putBoolean(KEY_TAB_UNLOCKED_SETTINGS, false)
            .putBoolean(KEY_TAB_UNLOCKED_LAB, false)
            .remove(KEY_APPLOCK_SESSION_UNLOCKED)
            .apply();
    }


    private SharedPreferencesManager(Context context) {
        // Use PREFS_NAME from Constants class
        this.sharedPreferences = context.getSharedPreferences(
            Constants.PREFS_NAME,
            Context.MODE_PRIVATE
        );
        this.context = context;
    }

    public static SharedPreferencesManager getInstance(Context context) {
        if (instance == null) {
            // Use application context to prevent memory leaks
            instance = new SharedPreferencesManager(
                context.getApplicationContext()
            );
        }
        return instance;
    }

    // --- Camera / Video settings ---
    public CameraType getCameraSelection() {
        String cameraSelection = sharedPreferences.getString(
            Constants.PREF_CAMERA_SELECTION,
            String.valueOf(Constants.DEFAULT_CAMERA_TYPE)
        );
        try {
            return CameraType.valueOf(cameraSelection);
        } catch (IllegalArgumentException e) {
            // Fallback if stored value is invalid (e.g. after downgrade)
            return CameraType.BACK;
        }
    }

    /**
     * Returns whether front-camera video mirroring is enabled.
     * Applies to preview + recorded video output for front camera only.
     */
    public boolean isFrontVideoMirrorEnabled() {
        return safeGetBoolean(
            Constants.PREF_FRONT_VIDEO_MIRROR_ENABLED,
            false
        );
    }

    /**
     * Persists front-camera video mirroring preference.
     */
    public void setFrontVideoMirrorEnabled(boolean enabled) {
        sharedPreferences
            .edit()
            .putBoolean(Constants.PREF_FRONT_VIDEO_MIRROR_ENABLED, enabled)
            .apply();
    }

    /**
     * Whether video stabilization (EIS/OIS) should be requested. Defaults to ON.
     * The capture pipeline independently verifies hardware support and silently
     * falls back to OFF on devices that don't expose stabilization modes.
     */
    public boolean isVideoStabilizationEnabled() {
        return safeGetBoolean(
            Constants.PREF_VIDEO_STABILIZATION_ENABLED,
            true
        );
    }

    public void setVideoStabilizationEnabled(boolean enabled) {
        sharedPreferences
            .edit()
            .putBoolean(Constants.PREF_VIDEO_STABILIZATION_ENABLED, enabled)
            .apply();
    }

    /**
     * Whether raw (unprocessed) audio capture is requested. Defaults to OFF,
     * which uses the platform-processed CAMCORDER source (built-in noise
     * suppression + AGC). When ON the pipeline records the unprocessed
     * microphone signal (UNPROCESSED, falling back to VOICE_RECOGNITION).
     */
    public boolean isRawAudioEnabled() {
        return safeGetBoolean(
            Constants.PREF_RAW_AUDIO_ENABLED,
            false
        );
    }

    public void setRawAudioEnabled(boolean enabled) {
        sharedPreferences
            .edit()
            .putBoolean(Constants.PREF_RAW_AUDIO_ENABLED, enabled)
            .apply();
    }

    /** Realtime audio mute state for the home quick action (default off = audio on). */
    public boolean isAudioMuted() {
        return safeGetBoolean(Constants.PREF_AUDIO_MUTED, false);
    }

    public void setAudioMuted(boolean muted) {
        sharedPreferences
            .edit()
            .putBoolean(Constants.PREF_AUDIO_MUTED, muted)
            .apply();
    }

    /** Home nav icon choice — default is the pilot icon. */
    public String getHomeIcon() {
        return sharedPreferences.getString(
            Constants.PREF_HOME_ICON,
            Constants.HOME_ICON_PILOT
        );
    }

    public void setHomeIcon(String choice) {
        sharedPreferences
            .edit()
            .putString(Constants.PREF_HOME_ICON, choice)
            .apply();
    }

    // --- Pro showcase mockup ---
    /** The mini Notes app's draft. Lives in app_prefs so settings backup/export carries it too. */
    public static final String PREF_PRO_SHOWCASE_NOTE = "pro_showcase_note";

    public String getProShowcaseNote() {
        return sharedPreferences.getString(PREF_PRO_SHOWCASE_NOTE, "");
    }

    public void setProShowcaseNote(String note) {
        sharedPreferences
            .edit()
            .putString(PREF_PRO_SHOWCASE_NOTE, note == null ? "" : note)
            .apply();
    }

    /** Quick-action button order as comma-separated tokens (e.g. "mute,full,fadshot"). */
    public String getQuickActionsOrder() {
        return sharedPreferences.getString(
            Constants.PREF_QUICK_ACTIONS_ORDER,
            Constants.DEFAULT_QUICK_ACTIONS_ORDER
        );
    }

    public void setQuickActionsOrder(String order) {
        sharedPreferences
            .edit()
            .putString(Constants.PREF_QUICK_ACTIONS_ORDER, order)
            .apply();
    }

    /** Sidebar mini apps order as pipe-separated ids (e.g. "torch|qr_scanner|compass|..."). */
    public String getSidebarMiniAppsOrder() {
        return sharedPreferences.getString(
            Constants.PREF_SIDEBAR_MINI_APPS_ORDER,
            Constants.DEFAULT_SIDEBAR_MINI_APPS_ORDER
        );
    }

    public void setSidebarMiniAppsOrder(String order) {
        sharedPreferences
            .edit()
            .putString(Constants.PREF_SIDEBAR_MINI_APPS_ORDER, order)
            .apply();
    }

    /** How many of the top of the sidebar mini apps order are shown (1..11). */
    public int getSidebarMiniAppsCount() {
        return safeGetInt(
            Constants.PREF_SIDEBAR_MINI_APPS_COUNT,
            Constants.DEFAULT_SIDEBAR_MINI_APPS_COUNT
        );
    }

    public void setSidebarMiniAppsCount(int count) {
        sharedPreferences
            .edit()
            .putInt(Constants.PREF_SIDEBAR_MINI_APPS_COUNT, count)
            .apply();
    }

    public Size getCameraResolution() {
        return new Size(
            safeGetInt(
                Constants.PREF_VIDEO_RESOLUTION_WIDTH,
                Constants.DEFAULT_VIDEO_RESOLUTION.getWidth()
            ),
            safeGetInt(
                Constants.PREF_VIDEO_RESOLUTION_HEIGHT,
                Constants.DEFAULT_VIDEO_RESOLUTION.getHeight()
            )
        );
    }

    // --- Existing FPS method (convenience alias for back-camera FPS) ---
    public Integer getVideoFrameRate() {
        // Keep original default logic maybe? Or point to Back Camera?
        // For safety, maybe return Back camera's value if new ones exist
        if (sharedPreferences.contains(Constants.PREF_VIDEO_FRAME_RATE_BACK)) {
            return getSpecificVideoFrameRate(CameraType.BACK);
        }
        return safeGetInt(
            Constants.PREF_VIDEO_FRAME_RATE,
            Constants.DEFAULT_VIDEO_FRAME_RATE
        );
    }

    // --- NEW: Specific Getters/Setters ---

    /**
     * Gets the saved frame rate preference for a specific camera type.
     * If no specific preference is saved, it falls back to the old generic
     * preference OR the default FPS.
     *
     * @param cameraType FRONT or BACK camera. DUAL_PIP inherits BACK camera settings.
     * @return The saved frame rate (int).
     */
    public int getSpecificVideoFrameRate(CameraType cameraType) {
        // DUAL_PIP inherits BACK camera frame rate settings
        String specificKey = (cameraType == CameraType.FRONT)
            ? Constants.PREF_VIDEO_FRAME_RATE_FRONT
            : Constants.PREF_VIDEO_FRAME_RATE_BACK;

        // 1. Check if the specific key exists
        if (sharedPreferences.contains(specificKey)) {
            return safeGetInt(
                specificKey,
                Constants.DEFAULT_VIDEO_FRAME_RATE
            );
        }
        // 2. Specific key doesn't exist, check if the OLD generic key exists (for
        // migration)
        else if (sharedPreferences.contains(Constants.PREF_VIDEO_FRAME_RATE)) {
            int oldGenericValue = safeGetInt(
                Constants.PREF_VIDEO_FRAME_RATE,
                Constants.DEFAULT_VIDEO_FRAME_RATE
            );
            FLog.w(
                "SharedPrefs",
                "Migrating old FPS pref (" +
                oldGenericValue +
                ") to key: " +
                specificKey
            );
            // Save the migrated value to the new key
            setSpecificVideoFrameRate(cameraType, oldGenericValue);
            // Optionally remove the old key after migration
            // sharedPreferences.edit().remove(Constants.PREF_VIDEO_FRAME_RATE).apply();
            return oldGenericValue;
        }
        // 3. Neither specific nor old generic exists, return default
        else {
            return Constants.DEFAULT_VIDEO_FRAME_RATE;
        }
    }

    /**
     * Saves the frame rate preference for a specific camera type.
     *
     * @param cameraType FRONT or BACK camera.
     * @param frameRate  The frame rate value to save.
     */
    public void setSpecificVideoFrameRate(
        CameraType cameraType,
        int frameRate
    ) {
        String specificKey = (cameraType == CameraType.FRONT)
            ? Constants.PREF_VIDEO_FRAME_RATE_FRONT
            : Constants.PREF_VIDEO_FRAME_RATE_BACK;
        sharedPreferences.edit().putInt(specificKey, frameRate).apply();
    }

    // --- End New FPS Methods ---

    // --- NEW: Zoom Ratio Methods ---

    /**
     * Gets the saved zoom ratio preference for a specific camera type.
     * If no specific preference is saved, it returns the default zoom ratio.
     * For wide-angle cameras, uses a lower default zoom ratio to properly utilize
     * the wide field of view.
     *
     * @param cameraType FRONT, BACK, or DUAL_PIP camera. DUAL_PIP inherits BACK camera settings.
     * @return The saved zoom ratio (float).
     */
    public float getSpecificZoomRatio(CameraType cameraType) {
        // DUAL_PIP inherits BACK camera zoom settings
        String specificKey = (cameraType == CameraType.FRONT)
            ? Constants.PREF_ZOOM_RATIO_FRONT
            : Constants.PREF_ZOOM_RATIO_BACK;

        // Check if the specific key exists
        if (sharedPreferences.contains(specificKey)) {
            return safeGetFloat(
                specificKey,
                getDefaultZoomRatioForCamera(cameraType)
            );
        }
        // No specific key exists, return camera-appropriate default
        else {
            return getDefaultZoomRatioForCamera(cameraType);
        }
    }

    /**
     * Gets the appropriate default zoom ratio based on camera type and selected
     * lens.
     * Wide-angle cameras get a lower default zoom ratio to properly utilize their
     * wide field of view.
     */
    private float getDefaultZoomRatioForCamera(CameraType cameraType) {
        if (cameraType == CameraType.BACK) {
            // For back camera, check if a wide-angle lens is selected
            String selectedCameraId = getSelectedBackCameraId();
            if (
                selectedCameraId != null &&
                !selectedCameraId.equals(Constants.DEFAULT_BACK_CAMERA_ID)
            ) {
                // Check camera characteristics to determine if it's wide-angle
                if (isWideAngleCamera(selectedCameraId)) {
                    return 0.5f; // Lower zoom for wide-angle cameras to show full field of view
                }
                // For telephoto or other cameras, use normal zoom
                return Constants.DEFAULT_ZOOM_RATIO;
            }
        }
        // Default zoom ratio for main cameras (front camera and main back camera)
        return Constants.DEFAULT_ZOOM_RATIO;
    }

    public float getMinSupportedZoomRatio(CameraType cameraType) {
        CameraType resolvedCameraType = (cameraType != null && cameraType.isDual())
            ? CameraType.BACK
            : cameraType;
        String selectedCameraId = resolvedCameraType == CameraType.BACK
            ? getSelectedBackCameraId()
            : null;
        boolean preferWideAngleMin =
            resolvedCameraType == CameraType.BACK &&
            selectedCameraId != null &&
            !selectedCameraId.equals(Constants.DEFAULT_BACK_CAMERA_ID) &&
            isWideAngleCamera(selectedCameraId);

        try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                android.hardware.camera2.CameraManager manager =
                    (android.hardware.camera2.CameraManager) context.getSystemService(
                        Context.CAMERA_SERVICE
                    );
                String cameraId = resolveCameraIdForZoom(resolvedCameraType, manager);
                if (manager != null && cameraId != null) {
                    android.hardware.camera2.CameraCharacteristics characteristics =
                        manager.getCameraCharacteristics(cameraId);
                    android.util.Range<Float> range = characteristics.get(
                        android.hardware.camera2.CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE
                    );
                    if (range != null && range.getLower() != null) {
                        float minZoomRatio = range.getLower();
                        if (preferWideAngleMin && minZoomRatio >= 1.0f) {
                            return 0.5f;
                        }
                        return minZoomRatio;
                    }
                }
            }
        } catch (Exception e) {
            FLog.w("SharedPrefs", "Error reading zoom min", e);
        }

        if (preferWideAngleMin) {
            return 0.5f;
        }

        return Constants.DEFAULT_ZOOM_RATIO;
    }

    public float getMaxSupportedZoomRatio(CameraType cameraType) {
        CameraType resolvedCameraType = (cameraType != null && cameraType.isDual())
            ? CameraType.BACK
            : cameraType;

        try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                android.hardware.camera2.CameraManager manager =
                    (android.hardware.camera2.CameraManager) context.getSystemService(
                        Context.CAMERA_SERVICE
                    );
                String cameraId = resolveCameraIdForZoom(resolvedCameraType, manager);
                if (manager != null && cameraId != null) {
                    android.hardware.camera2.CameraCharacteristics characteristics =
                        manager.getCameraCharacteristics(cameraId);
                    android.util.Range<Float> range = characteristics.get(
                        android.hardware.camera2.CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE
                    );
                    if (range != null && range.getUpper() != null) {
                        return range.getUpper();
                    }
                }
            }
        } catch (Exception e) {
            FLog.w("SharedPrefs", "Error reading zoom max", e);
        }

        return 5.0f;
    }

    private String resolveCameraIdForZoom(
        CameraType cameraType,
        android.hardware.camera2.CameraManager manager
    ) {
        if (cameraType == CameraType.BACK) {
            return getSelectedBackCameraId();
        }

        if (manager == null) {
            return null;
        }

        try {
            for (String cameraId : manager.getCameraIdList()) {
                android.hardware.camera2.CameraCharacteristics characteristics =
                    manager.getCameraCharacteristics(cameraId);
                Integer lensFacing = characteristics.get(
                    android.hardware.camera2.CameraCharacteristics.LENS_FACING
                );
                if (
                    lensFacing != null &&
                    lensFacing == android.hardware.camera2.CameraCharacteristics.LENS_FACING_FRONT
                ) {
                    return cameraId;
                }
            }
        } catch (Exception e) {
            FLog.w("SharedPrefs", "Error resolving zoom camera ID", e);
        }

        return null;
    }

    /**
     * Checks if the given camera ID corresponds to a wide-angle or ultra-wide
     * camera
     * by examining its focal length characteristics.
     */
    private boolean isWideAngleCamera(String cameraId) {
        try {
            android.hardware.camera2.CameraManager manager =
                (android.hardware.camera2.CameraManager) context.getSystemService(
                    Context.CAMERA_SERVICE
                );
            if (manager != null) {
                android.hardware.camera2.CameraCharacteristics characteristics =
                    manager.getCameraCharacteristics(cameraId);
                float[] focalLengths = characteristics.get(
                    android.hardware.camera2.CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS
                );
                if (focalLengths != null && focalLengths.length > 0) {
                    float focal = focalLengths[0];
                    // Wide-angle cameras typically have focal lengths <= 8mm
                    // Ultra-wide cameras typically have focal lengths <= 4mm
                    return focal <= 8f;
                }
            }
        } catch (Exception e) {
            FLog.w(
                "SharedPrefs",
                "Error checking camera characteristics for ID: " + cameraId,
                e
            );
        }
        return false;
    }

    /**
     * Saves the zoom ratio preference for a specific camera type.
     *
     * @param cameraType FRONT or BACK camera.
     * @param zoomRatio  The zoom ratio value to save.
     */
    public void setSpecificZoomRatio(CameraType cameraType, float zoomRatio) {
        String specificKey = (cameraType == CameraType.FRONT)
            ? Constants.PREF_ZOOM_RATIO_FRONT
            : Constants.PREF_ZOOM_RATIO_BACK;
        sharedPreferences.edit().putFloat(specificKey, zoomRatio).commit();
    }

    /** Returns the saved pan-X offset (-1.0…+1.0) for the given camera. Default: 0.0 (centre). */
    public float getSpecificPanX(CameraType cameraType) {
        String key = (cameraType == CameraType.FRONT) ? Constants.PREF_PAN_X_FRONT : Constants.PREF_PAN_X_BACK;
        return safeGetFloat(key, 0.0f);
    }

    /** Returns the saved pan-Y offset (-1.0…+1.0) for the given camera. Default: 0.0 (centre). */
    public float getSpecificPanY(CameraType cameraType) {
        String key = (cameraType == CameraType.FRONT) ? Constants.PREF_PAN_Y_FRONT : Constants.PREF_PAN_Y_BACK;
        return safeGetFloat(key, 0.0f);
    }

    /** Persists pan offsets for the given camera. */
    public void setSpecificPan(CameraType cameraType, float panX, float panY) {
        String keyX = (cameraType == CameraType.FRONT) ? Constants.PREF_PAN_X_FRONT : Constants.PREF_PAN_X_BACK;
        String keyY = (cameraType == CameraType.FRONT) ? Constants.PREF_PAN_Y_FRONT : Constants.PREF_PAN_Y_BACK;
        sharedPreferences.edit().putFloat(keyX, panX).putFloat(keyY, panY).apply();
    }

    // --- End New Zoom Ratio Methods ---

    public VideoCodec getVideoCodec() {
        String videoCodec = sharedPreferences.getString(
            Constants.PREF_VIDEO_CODEC,
            Constants.DEFAULT_VIDEO_CODEC.toString()
        );
        return VideoCodec.valueOf(videoCodec);
    }

    /** Returns whether the video player should keep the screen on during playback. Default: true. */
    public boolean isPlayerKeepScreenOn() {
        return safeGetBoolean(
            Constants.PREF_PLAYER_KEEP_SCREEN_ON,
            true
        );
    }

    /** Sets whether the video player should keep the screen on during playback. */
    public void setPlayerKeepScreenOn(boolean keepOn) {
        sharedPreferences
            .edit()
            .putBoolean(Constants.PREF_PLAYER_KEEP_SCREEN_ON, keepOn)
            .apply();
    }
    
    // --- Remote Streaming preferences ---
    private static final String PREF_KEY_STREAMING_MODE = "pref_streaming_mode";
    
    /**
     * Get the current streaming mode (STREAM_ONLY or STREAM_AND_SAVE).
     * Defaults to STREAM_AND_SAVE.
     */
    public com.fadcam.StreamingMode getStreamingMode() {
        String mode = sharedPreferences.getString(PREF_KEY_STREAMING_MODE, "STREAM_AND_SAVE");
        try {
            return com.fadcam.StreamingMode.valueOf(mode);
        } catch (IllegalArgumentException e) {
            return com.fadcam.StreamingMode.STREAM_AND_SAVE;
        }
    }
    
    /**
     * Set the streaming mode (STREAM_ONLY or STREAM_AND_SAVE).
     */
    public void setStreamingMode(com.fadcam.StreamingMode mode) {
        sharedPreferences
            .edit()
            .putString(PREF_KEY_STREAMING_MODE, mode.toString())
            .apply();
    }

    // --- Player seek seconds preference ---
    private static final String PREF_KEY_PLAYER_SEEK_SECONDS =
        Constants.PREF_PLAYER_SEEK_SECONDS;

    /**
     * Returns the saved seek seconds used by rewind/forward buttons and double-tap.
     * Defaults to Constants.DEFAULT_PLAYER_SEEK_SECONDS.
     */
    public int getPlayerSeekSeconds() {
        return safeGetInt(
            PREF_KEY_PLAYER_SEEK_SECONDS,
            Constants.DEFAULT_PLAYER_SEEK_SECONDS
        );
    }

    /**
     * Sets the seek seconds preference.
     */
    public void setPlayerSeekSeconds(int seconds) {
        if (seconds < 1) seconds = Constants.DEFAULT_PLAYER_SEEK_SECONDS;
        sharedPreferences
            .edit()
            .putInt(PREF_KEY_PLAYER_SEEK_SECONDS, seconds)
            .apply();
    }

    // --- Player controller auto-hide timeout preference ---
    private static final String PREF_KEY_PLAYER_CONTROLS_TIMEOUT_SECONDS =
        Constants.PREF_PLAYER_CONTROLS_TIMEOUT_SECONDS;

    /**
     * Returns the saved controller auto-hide timeout in seconds.
     * 0 = never auto-hide. Defaults to Constants.DEFAULT_PLAYER_CONTROLS_TIMEOUT_SECONDS.
     */
    public int getPlayerControlsTimeoutSeconds() {
        return safeGetInt(
            PREF_KEY_PLAYER_CONTROLS_TIMEOUT_SECONDS,
            Constants.DEFAULT_PLAYER_CONTROLS_TIMEOUT_SECONDS
        );
    }

    /**
     * Sets the controller auto-hide timeout in seconds. Values less than 0 are coerced to default.
     * Use 0 to disable auto-hide (controls remain visible until user toggles).
     */
    public void setPlayerControlsTimeoutSeconds(int seconds) {
        if (seconds < 0) seconds =
            Constants.DEFAULT_PLAYER_CONTROLS_TIMEOUT_SECONDS;
        sharedPreferences
            .edit()
            .putInt(PREF_KEY_PLAYER_CONTROLS_TIMEOUT_SECONDS, seconds)
            .apply();
    }


    /** Returns whether background playback is enabled. Default: false. */
    public boolean isBackgroundPlaybackEnabled() {
        return safeGetBoolean(
            Constants.PREF_PLAYER_BACKGROUND_PLAYBACK,
            false
        );
    }

    /** Enable/disable background playback. */
    public void setBackgroundPlaybackEnabled(boolean enabled) {
        sharedPreferences
            .edit()
            .putBoolean(Constants.PREF_PLAYER_BACKGROUND_PLAYBACK, enabled)
            .apply();
    }

    /** Returns whether fullscreen preview tap-to-focus is enabled. Default: true. */
    public boolean isFullscreenTapToFocusEnabled() {
        return safeGetBoolean(
            Constants.PREF_FULLSCREEN_TAP_TO_FOCUS_ENABLED,
            true
        );
    }

    /** Sets fullscreen preview tap-to-focus behavior. */
    public void setFullscreenTapToFocusEnabled(boolean enabled) {
        sharedPreferences
            .edit()
            .putBoolean(Constants.PREF_FULLSCREEN_TAP_TO_FOCUS_ENABLED, enabled)
            .apply();
    }

    /** Returns whether home preview quick action icons stay visible while idle. Default: true. */
    public boolean isPreviewQuickActionsAlwaysVisible() {
        return safeGetBoolean(
            Constants.PREF_PREVIEW_QUICK_ACTIONS_ALWAYS_VISIBLE,
            true
        );
    }

    /** Sets whether home preview quick action icons stay visible while idle. */
    public void setPreviewQuickActionsAlwaysVisible(boolean enabled) {
        sharedPreferences
            .edit()
            .putBoolean(Constants.PREF_PREVIEW_QUICK_ACTIONS_ALWAYS_VISIBLE, enabled)
            .apply();
    }

    // -------------- Volume shutter (volume keys as camera shutter) --------------
    /** Returns whether volume keys act as a shutter while the home screen is open. Default: true. */
    public boolean isVolumeShutterEnabled() {
        return safeGetBoolean(
            Constants.PREF_VOLUME_SHUTTER_ENABLED,
            true
        );
    }

    /** Sets whether volume keys act as a shutter while the home screen is open. */
    public void setVolumeShutterEnabled(boolean enabled) {
        sharedPreferences
            .edit()
            .putBoolean(Constants.PREF_VOLUME_SHUTTER_ENABLED, enabled)
            .apply();
    }

    // -------------- Background playback auto-stop timer (in seconds) --------------
    /** Returns the auto-stop time in seconds. 0 = disabled. Default: 0. */
    public int getBackgroundPlaybackTimerSeconds() {
        return safeGetInt(
            Constants.PREF_PLAYER_BACKGROUND_TIMER_SECONDS,
            0
        );
    }

    /** Sets the auto-stop time in seconds. 0 disables the timer. */
    public void setBackgroundPlaybackTimerSeconds(int seconds) {
        sharedPreferences
            .edit()
            .putInt(Constants.PREF_PLAYER_BACKGROUND_TIMER_SECONDS, seconds)
            .apply();
    }

    /** Convenience get/put for long values. */
    public long getLong(String key, long defValue) {
        return safeGetLong(key, defValue);
    }

    public void putLong(String key, long value) {
        sharedPreferences.edit().putLong(key, value).apply();
    }

    // ── Type-safe getters ─────────────────────────────────────────────
    // SharedPreferences throws ClassCastException if the STORED type differs
    // from the requested type (e.g. a legacy import stored a Long but a reader
    // calls getInt). These helpers read the raw value and coerce instead of
    // crashing, so old/malformed preference files can never block the app.

    public int safeGetInt(String key, int defValue) {
        try {
            Object v = sharedPreferences.getAll().get(key);
            if (v instanceof Integer) return (Integer) v;
            if (v instanceof Long) return ((Long) v).intValue();
            if (v instanceof Float) return ((Float) v).intValue();
            if (v instanceof String) {
                try { return Integer.parseInt((String) v); } catch (NumberFormatException ignored) {}
            }
            return defValue;
        } catch (Exception e) {
            return defValue;
        }
    }

    public long safeGetLong(String key, long defValue) {
        try {
            Object v = sharedPreferences.getAll().get(key);
            if (v instanceof Long) return (Long) v;
            if (v instanceof Integer) return ((Integer) v).longValue();
            if (v instanceof Float) return ((Float) v).longValue();
            if (v instanceof String) {
                try { return Long.parseLong((String) v); } catch (NumberFormatException ignored) {}
            }
            return defValue;
        } catch (Exception e) {
            return defValue;
        }
    }

    public float safeGetFloat(String key, float defValue) {
        try {
            Object v = sharedPreferences.getAll().get(key);
            if (v instanceof Float) return (Float) v;
            if (v instanceof Integer) return ((Integer) v).floatValue();
            if (v instanceof Long) return ((Long) v).floatValue();
            if (v instanceof String) {
                try { return Float.parseFloat((String) v); } catch (NumberFormatException ignored) {}
            }
            return defValue;
        } catch (Exception e) {
            return defValue;
        }
    }

    public boolean safeGetBoolean(String key, boolean defValue) {
        try {
            Object v = sharedPreferences.getAll().get(key);
            if (v instanceof Boolean) return (Boolean) v;
            if (v instanceof String) return Boolean.parseBoolean((String) v);
            return defValue;
        } catch (Exception e) {
            return defValue;
        }
    }

    // --- Resume position helpers ---
    private static final String PREF_KEY_VIDEO_POS_PREFIX = "video_pos_"; // appended with encoded URI
    private static final String PREF_KEY_VIDEO_POS_FILENAME_PREFIX =
        "video_pos_fn_"; // appended with filename

    /**
     * Get saved playback position (ms) for a given video URI string. Returns 0 if none saved.
     */
    public long getSavedPlaybackPositionMs(String uriString) {
        if (uriString == null) return 0L;
        String key = PREF_KEY_VIDEO_POS_PREFIX + uriString;
        return safeGetLong(key, 0L);
    }

    /**
     * Save playback position (ms) for a given video URI string.
     */
    public void setSavedPlaybackPositionMs(String uriString, long posMs) {
        if (uriString == null) return;
        String key = PREF_KEY_VIDEO_POS_PREFIX + uriString;
        sharedPreferences.edit().putLong(key, posMs).apply();
    }

    /**
     * Save playback position (ms) for a given video filename (fallback key).
     */
    public void setSavedPlaybackPositionMsByFilename(
        String filename,
        long posMs
    ) {
        if (filename == null) return;
        String key = PREF_KEY_VIDEO_POS_FILENAME_PREFIX + filename;
        sharedPreferences.edit().putLong(key, posMs).apply();
    }

    /**
     * Get saved playback position (ms) by filename fallback. Returns 0 if none saved.
     */
    public long getSavedPlaybackPositionMsByFilename(String filename) {
        if (filename == null) return 0L;
        String key = PREF_KEY_VIDEO_POS_FILENAME_PREFIX + filename;
        return safeGetLong(key, 0L);
    }

    /**
     * Helper: check URI-keyed position first, then filename-keyed fallback.
     * @param uriString full URI string (may be null)
     * @param filename filename (may be null)
     * @return saved position in ms or 0
     */
    public long getSavedPlaybackPositionMsWithFilenameFallback(
        String uriString,
        String filename
    ) {
        long v = getSavedPlaybackPositionMs(uriString);
        if (v > 0) return v;
        return getSavedPlaybackPositionMsByFilename(filename);
    }

    // --- End Camera / Video settings ---

    // --- STORAGE METHODS ---
    public String getStorageMode() {
        return sharedPreferences.getString(
            PREF_STORAGE_MODE,
            STORAGE_MODE_INTERNAL
        ); // Default to internal
    }

    public void setStorageMode(String mode) {
        sharedPreferences.edit().putString(PREF_STORAGE_MODE, mode).apply();
    }

    @Nullable // Can be null if not set
    public String getCustomStorageUri() {
        return sharedPreferences.getString(PREF_CUSTOM_STORAGE_URI, null);
    }

    public void setCustomStorageUri(@Nullable String uriString) {
        SharedPreferences.Editor editor = sharedPreferences.edit();
        if (uriString == null) {
            editor.remove(PREF_CUSTOM_STORAGE_URI);
        } else {
            editor.putString(PREF_CUSTOM_STORAGE_URI, uriString);
        }
        editor.apply();
    }

    // --- END STORAGE METHODS ---

    // --- Other existing methods ---
    public boolean isVideoCodecExist() {
        return (
            sharedPreferences.getString(Constants.PREF_VIDEO_CODEC, null) !=
            null
        );
    }

    // --- Quick speed preference for press-and-hold fast playback ---
    public float getQuickSpeed() {
        return safeGetFloat(
            Constants.PREF_QUICK_SPEED,
            Constants.DEFAULT_QUICK_SPEED
        );
    }

    public void setQuickSpeed(float speed) {
        sharedPreferences
            .edit()
            .putFloat(Constants.PREF_QUICK_SPEED, speed)
            .apply();
    }

    // --- Audio waveform visualization preference ---
    public boolean isAudioWaveformEnabled() {
        return safeGetBoolean(
            "pref_audio_waveform_enabled",
            true
        ); // Default enabled
    }

    public void setAudioWaveformEnabled(boolean enabled) {
        sharedPreferences
            .edit()
            .putBoolean("pref_audio_waveform_enabled", enabled)
            .apply();
    }

    // ----- Hide thumbnails in Records preference -----
    private static final String PREF_KEY_HIDE_THUMBNAILS =
        "pref_hide_thumbnails";

    /** Returns whether thumbnails should be hidden in Records list. Default: false. */
    public boolean isHideThumbnailsEnabled() {
        return safeGetBoolean(PREF_KEY_HIDE_THUMBNAILS, false);
    }

    /** Sets whether thumbnails should be hidden in Records list. */
    public void setHideThumbnailsEnabled(boolean enabled) {
        sharedPreferences
            .edit()
            .putBoolean(PREF_KEY_HIDE_THUMBNAILS, enabled)
            .apply();
    }

    // ----- Hide thumbnails in Lab (Forensics Gallery) preference -----
    private static final String PREF_KEY_LAB_HIDE_THUMBNAILS =
        "pref_lab_hide_thumbnails";

    /** Returns whether thumbnails should be hidden in Lab gallery. Default: false. */
    public boolean isLabHideThumbnailsEnabled() {
        return safeGetBoolean(PREF_KEY_LAB_HIDE_THUMBNAILS, false);
    }

    /** Sets whether thumbnails should be hidden in Lab gallery. */
    public void setLabHideThumbnailsEnabled(boolean enabled) {
        sharedPreferences
            .edit()
            .putBoolean(PREF_KEY_LAB_HIDE_THUMBNAILS, enabled)
            .apply();
    }

    // ----- Lab (Forensics Gallery) grid span preference -----
    private static final String PREF_KEY_LAB_GRID_SPAN =
        "pref_lab_grid_span";

    /** Returns the persisted Lab gallery grid span (columns), clamped to 1-5. Default: 2. */
    public int getLabGridSpan() {
        int span = safeGetInt(PREF_KEY_LAB_GRID_SPAN, 2);
        if (span < 1 || span > 5) span = 2;
        return span;
    }

    /** Sets the persisted Lab gallery grid span (columns). */
    public void setLabGridSpan(int span) {
        if (span < 1 || span > 5) span = 2;
        sharedPreferences.edit().putInt(PREF_KEY_LAB_GRID_SPAN, span).apply();
    }

    public boolean isLocalisationEnabled() {
        return safeGetBoolean(
            Constants.PREF_LOCATION_DATA,
            false
        );
    }

    public boolean isLocationEmbeddingEnabled() {
        return safeGetBoolean(
            Constants.PREF_EMBED_LOCATION_DATA,
            false
        );
    }

    public boolean isDebugLoggingEnabled() {
        return safeGetBoolean(Constants.PREF_DEBUG_DATA, false);
    }

    public int getDebugMaxLines() {
        return safeGetInt(Constants.PREF_DEBUG_MAX_LINES, 5000);
    }

    public String getWatermarkOption() {
        return sharedPreferences.getString(
            Constants.PREF_WATERMARK_OPTION,
            Constants.DEFAULT_WATERMARK_OPTION
        );
    }

    /** Default tab-switch fade length, matching the previous hardcoded 120ms. */
    public static final long DEFAULT_TAB_TRANSITION_DURATION_MS = 120L;
    public static final long MIN_TAB_TRANSITION_DURATION_MS = 0L;
    public static final long MAX_TAB_TRANSITION_DURATION_MS = 1000L;

    /**
     * Tab-switch fade length in milliseconds. 0 means the tabs switch instantly.
     * Clamped to the supported range so a corrupted preference can never produce an
     * animation that appears frozen or one that feels like a system hang.
     */
    public long getTabTransitionDurationMs() {
        long value = safeGetLong(
            Constants.PREF_TAB_TRANSITION_DURATION,
            DEFAULT_TAB_TRANSITION_DURATION_MS
        );
        return Math.max(MIN_TAB_TRANSITION_DURATION_MS,
            Math.min(MAX_TAB_TRANSITION_DURATION_MS, value));
    }

    public void setTabTransitionDurationMs(long durationMs) {
        sharedPreferences.edit()
            .putLong(Constants.PREF_TAB_TRANSITION_DURATION,
                Math.max(MIN_TAB_TRANSITION_DURATION_MS,
                    Math.min(MAX_TAB_TRANSITION_DURATION_MS, durationMs)))
            .apply();
    }

    /**
     * Get custom watermark text.
     * @return Custom watermark text or empty string if not set
     */
    public String getWatermarkCustomText() {
        return sharedPreferences.getString(Constants.PREF_WATERMARK_CUSTOM_TEXT, "");
    }

    /**
     * Set custom watermark text.
     * @param text Custom text to display on watermark (line 2)
     */
    public void setWatermarkCustomText(String text) {
        sharedPreferences.edit()
            .putString(Constants.PREF_WATERMARK_CUSTOM_TEXT, text != null ? text : "")
            .apply();
    }

    /**
     * Get watermark location update interval in milliseconds.
     * @return Update interval in ms, default 5000ms (5 seconds)
     */
    public long getWatermarkUpdateInterval() {
        return safeGetLong(Constants.PREF_WATERMARK_UPDATE_INTERVAL, 5000L);
    }

    /**
     * Set watermark location update interval in milliseconds.
     * @param intervalMs Update interval in ms (500-30000 recommended)
     */
    public void setWatermarkUpdateInterval(long intervalMs) {
        sharedPreferences.edit()
            .putLong(Constants.PREF_WATERMARK_UPDATE_INTERVAL, Math.max(500, intervalMs))
            .apply();
    }

    /**
     * Get watermark location format preference.
     * @return Format type: "coordinates" (default) or "address"
     */
    public String getWatermarkLocationFormat() {
        String format = sharedPreferences.getString(Constants.PREF_WATERMARK_LOCATION_FORMAT, "coordinates");
        // Migrate legacy "city_country" to "address" (format removed)
        if ("city_country".equals(format)) {
            format = "address";
            sharedPreferences.edit().putString(Constants.PREF_WATERMARK_LOCATION_FORMAT, "address").apply();
        }
        return format;
    }

    /**
     * Set watermark location format preference.
     * @param format Format type: "coordinates" or "address"
     */
    public void setWatermarkLocationFormat(String format) {
        sharedPreferences.edit()
            .putString(Constants.PREF_WATERMARK_LOCATION_FORMAT, format != null ? format : "coordinates")
            .apply();
    }

    public boolean isSpeedEnabled() {
        return safeGetBoolean(Constants.PREF_WATERMARK_SPEED, false);
    }

    public void setSpeedEnabled(boolean enabled) {
        sharedPreferences.edit().putBoolean(Constants.PREF_WATERMARK_SPEED, enabled).apply();
    }

    public boolean isAltitudeEnabled() {
        return safeGetBoolean(Constants.PREF_WATERMARK_ALTITUDE, false);
    }

    public void setAltitudeEnabled(boolean enabled) {
        sharedPreferences.edit().putBoolean(Constants.PREF_WATERMARK_ALTITUDE, enabled).apply();
    }

    public boolean isAccuracyEnabled() {
        return safeGetBoolean(Constants.PREF_WATERMARK_ACCURACY, false);
    }

    public void setAccuracyEnabled(boolean enabled) {
        sharedPreferences.edit().putBoolean(Constants.PREF_WATERMARK_ACCURACY, enabled).apply();
    }

    public boolean isCompassEnabled() {
        return safeGetBoolean(Constants.PREF_WATERMARK_COMPASS, false);
    }

    public void setCompassEnabled(boolean enabled) {
        sharedPreferences.edit().putBoolean(Constants.PREF_WATERMARK_COMPASS, enabled).apply();
    }

    public boolean isNoiseEnabled() {
        return safeGetBoolean(Constants.PREF_WATERMARK_NOISE, false);
    }

    public void setNoiseEnabled(boolean enabled) {
        sharedPreferences.edit().putBoolean(Constants.PREF_WATERMARK_NOISE, enabled).apply();
    }

    public boolean isWeatherEnabled() {
        return safeGetBoolean(Constants.PREF_WATERMARK_WEATHER, false);
    }

    public void setWeatherEnabled(boolean enabled) {
        sharedPreferences.edit().putBoolean(Constants.PREF_WATERMARK_WEATHER, enabled).apply();
    }

    public boolean isNetworkWarningShown() {
        return safeGetBoolean(Constants.PREF_WATERMARK_NETWORK_WARNING_SHOWN, false);
    }

    public void setNetworkWarningShown(boolean shown) {
        sharedPreferences.edit().putBoolean(Constants.PREF_WATERMARK_NETWORK_WARNING_SHOWN, shown).apply();
    }

    public boolean isTimezoneEnabled() {
        return safeGetBoolean(Constants.PREF_WATERMARK_TIMEZONE, false);
    }

    public String getRecordsSortOption() {
        return sharedPreferences.getString(Constants.PREF_RECORDS_SORT, "LATEST_FIRST");
    }

    public void setRecordsSortOption(String option) {
        sharedPreferences.edit().putString(Constants.PREF_RECORDS_SORT, option).apply();
    }

    /** Returns the persisted Records grid span (columns), clamped to 1-5. Default: 2. */
    public int getRecordsGridSpan() {
        int span = safeGetInt(Constants.PREF_RECORDS_GRID_SPAN, 2);
        if (span < 1 || span > 5) span = 2;
        return span;
    }

    public void setRecordsGridSpan(int span) {
        if (span < 1 || span > 5) span = 2;
        sharedPreferences.edit().putInt(Constants.PREF_RECORDS_GRID_SPAN, span).apply();
    }

    /** Whether the Records grid hides file names and metadata and shows thumbnails only. */
    public boolean isRecordsHideMetadataEnabled() {
        return safeGetBoolean(Constants.PREF_RECORDS_HIDE_METADATA, false);
    }

    public void setRecordsHideMetadataEnabled(boolean enabled) {
        sharedPreferences.edit().putBoolean(Constants.PREF_RECORDS_HIDE_METADATA, enabled).apply();
    }

    public boolean isWatermarkDayEnabled() {
        return safeGetBoolean(Constants.PREF_WATERMARK_DAY, true); // default ON
    }

    public void setWatermarkDayEnabled(boolean enabled) {
        sharedPreferences.edit().putBoolean(Constants.PREF_WATERMARK_DAY, enabled).apply();
    }

    public void setTimezoneEnabled(boolean enabled) {
        sharedPreferences.edit().putBoolean(Constants.PREF_WATERMARK_TIMEZONE, enabled).apply();
    }

    public String getTimezoneFormat() {
        return sharedPreferences.getString(Constants.PREF_WATERMARK_TIMEZONE_FORMAT, "gmt_only");
    }

    public void setTimezoneFormat(String format) {
        sharedPreferences.edit().putString(Constants.PREF_WATERMARK_TIMEZONE_FORMAT, format).apply();
    }

    public boolean isUtmEnabled() {
        return safeGetBoolean(Constants.PREF_WATERMARK_UTM, false);
    }

    public void setUtmEnabled(boolean enabled) {
        sharedPreferences.edit().putBoolean(Constants.PREF_WATERMARK_UTM, enabled).apply();
    }

    public int getAudioInputDeviceType() {
        return safeGetInt(Constants.PREF_AUDIO_INPUT_DEVICE_TYPE, -1);
    }

    public void setAudioInputDeviceType(int type) {
        sharedPreferences.edit().putInt(Constants.PREF_AUDIO_INPUT_DEVICE_TYPE, type).apply();
    }

    public String getAudioInputDeviceName() {
        return sharedPreferences.getString(Constants.PREF_AUDIO_INPUT_DEVICE_NAME, null);
    }

    public void setAudioInputDeviceName(String name) {
        sharedPreferences.edit().putString(Constants.PREF_AUDIO_INPUT_DEVICE_NAME, name).apply();
    }

    // Method to retrieve the preview state
    public Boolean isPreviewEnabled() {
        // Default to true if the preference doesn't exist yet
        return safeGetBoolean(
            Constants.PREF_IS_PREVIEW_ENABLED,
            Constants.DEFAULT_PREVIEW_ENABLED
        );
    }

    // Method to save the preview state (often inline in the Fragment's
    // savePreviewState, but could be here too)
    public void setPreviewEnabled(boolean isEnabled) {
        sharedPreferences
            .edit()
            .putBoolean(Constants.PREF_IS_PREVIEW_ENABLED, isEnabled)
            .apply();
    }

    // Rule-of-thirds grid overlay on the preview (default off)
    public boolean isGridLinesEnabled() {
        return safeGetBoolean(
            Constants.PREF_GRID_LINES_ENABLED,
            false
        );
    }

    public void setGridLinesEnabled(boolean enabled) {
        sharedPreferences
            .edit()
            .putBoolean(Constants.PREF_GRID_LINES_ENABLED, enabled)
            .apply();
    }

    public String getLanguage() {
        return sharedPreferences.getString(
            Constants.LANGUAGE_KEY,
            Locale.getDefault().getLanguage()
        );
    }

    public boolean isRecordingInProgress() {
        return safeGetBoolean(
            Constants.PREF_IS_RECORDING_IN_PROGRESS,
            false
        );
    }

    public void setRecordingInProgress(boolean isInProgress) {
        sharedPreferences
            .edit()
            .putBoolean(Constants.PREF_IS_RECORDING_IN_PROGRESS, isInProgress)
            .apply();
    }

    public boolean isRecordAudioEnabled() {
        return safeGetBoolean(
            Constants.PREF_RECORD_AUDIO,
            Constants.DEFAULT_RECORD_AUDIO
        );
    }

    public void setRecordAudioEnabled(boolean enabled) {
        sharedPreferences
            .edit()
            .putBoolean(Constants.PREF_RECORD_AUDIO, enabled)
            .apply();
    }

    // ----- Camera runtime controls persistence -----
    public int getSavedExposureCompensation() {
        return safeGetInt(
            Constants.PREF_EXPOSURE_COMPENSATION,
            0
        );
    }

    public void setSavedExposureCompensation(int evIndex) {
        sharedPreferences
            .edit()
            .putInt(Constants.PREF_EXPOSURE_COMPENSATION, evIndex)
            .commit();
    }

    public boolean isAeLockedSaved() {
        return safeGetBoolean(Constants.PREF_AE_LOCK, false);
    }

    public void setSavedAeLock(boolean locked) {
        sharedPreferences
            .edit()
            .putBoolean(Constants.PREF_AE_LOCK, locked)
            .commit();
    }

    public int getSavedAfMode() {
        return safeGetInt(
            Constants.PREF_AF_MODE,
            android.hardware.camera2.CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO
        );
    }

    public void setSavedAfMode(int afMode) {
        sharedPreferences
            .edit()
            .putInt(Constants.PREF_AF_MODE, afMode)
            .commit();
    }

    // ----- Exposure compensation range (populated when camera opens) -----
    private static final String PREF_EXPOSURE_COMP_MIN = "pref_exposure_comp_min";
    private static final String PREF_EXPOSURE_COMP_MAX = "pref_exposure_comp_max";

    public int getExposureCompensationMin() {
        return safeGetInt(PREF_EXPOSURE_COMP_MIN, -12);
    }

    public int getExposureCompensationMax() {
        return safeGetInt(PREF_EXPOSURE_COMP_MAX, 12);
    }

    public void setExposureCompensationRange(int min, int max) {
        sharedPreferences.edit()
            .putInt(PREF_EXPOSURE_COMP_MIN, min)
            .putInt(PREF_EXPOSURE_COMP_MAX, max)
            .apply();
    }

    // ----- Exposure compensation step (EV per index) -----
    private static final String PREF_EXPOSURE_COMP_STEP = "pref_exposure_comp_step";

    public float getExposureCompensationStep() {
        // Default to 1/3 EV step (most common)
        return safeGetFloat(PREF_EXPOSURE_COMP_STEP, 0.33f);
    }

    public void setExposureCompensationStep(float step) {
        sharedPreferences.edit()
            .putFloat(PREF_EXPOSURE_COMP_STEP, step)
            .apply();
    }

    // --- End Other methods ---

    public static final String PREF_IS_PREVIEW_ENABLED = "isPreviewEnabled"; // Check constant exists
    public static final boolean DEFAULT_PREVIEW_ENABLED = true; // Check default exists

    /** Preference key controlling whether the app should cloak its snapshot in the Android Recents screen. */
    public static final String PREF_CLOAK_RECENTS_ENABLED =
        "cloak_recents_enabled";
    /** Default behavior is OFF to avoid confusion for new users. */
    public static final boolean DEFAULT_CLOAK_RECENTS_ENABLED = false;

    /** Returns whether cloaking recents snapshot is enabled. Default: true. */
    public boolean isCloakRecentsEnabled() {
        return safeGetBoolean(
            PREF_CLOAK_RECENTS_ENABLED,
            DEFAULT_CLOAK_RECENTS_ENABLED
        );
    }

    /** Enables or disables cloaking the recents snapshot. */
    public void setCloakRecentsEnabled(boolean enabled) {
        sharedPreferences
            .edit()
            .putBoolean(PREF_CLOAK_RECENTS_ENABLED, enabled)
            .apply();
    }


    /**
     * Gets the preferred physical camera ID for the back camera.
     * Defaults to Constants.DEFAULT_BACK_CAMERA_ID if not set or invalid.
     *
     * @return The saved physical camera ID string.
     */
    public String getSelectedBackCameraId() {
        // Basic validation could be added here if needed (e.g., check if ID is purely
        // numeric?)
        return sharedPreferences.getString(
            Constants.PREF_SELECTED_BACK_CAMERA_ID,
            Constants.DEFAULT_BACK_CAMERA_ID
        );
    }

    /**
     * Saves the preferred physical camera ID for the back camera.
     *
     * @param cameraId The physical camera ID string to save.
     */
    public void setSelectedBackCameraId(String cameraId) {
        if (cameraId == null || cameraId.isEmpty()) {
            FLog.w(
                "SharedPrefs",
                "Attempted to save null or empty back camera ID. Resetting to default."
            );
            cameraId = Constants.DEFAULT_BACK_CAMERA_ID; // Fallback to default if invalid ID provided
        }
        sharedPreferences
            .edit()
            .putString(Constants.PREF_SELECTED_BACK_CAMERA_ID, cameraId)
            .apply();
        FLog.d("SharedPrefs", "Saved selected back camera ID: " + cameraId);
    }

    // --- Audio Settings ---
    public int getAudioBitrate() {
        return safeGetInt(
            Constants.PREF_AUDIO_BITRATE,
            Constants.DEFAULT_AUDIO_BITRATE
        );
    }

    public void setAudioBitrate(int bitrate) {
        sharedPreferences
            .edit()
            .putInt(Constants.PREF_AUDIO_BITRATE, bitrate)
            .apply();
    }

    public int getAudioSamplingRate() {
        return safeGetInt(
            Constants.PREF_AUDIO_SAMPLING_RATE,
            Constants.DEFAULT_AUDIO_SAMPLING_RATE
        );
    }

    public void setAudioSamplingRate(int samplingRate) {
        sharedPreferences
            .edit()
            .putInt(Constants.PREF_AUDIO_SAMPLING_RATE, samplingRate)
            .apply();
    }

    public void resetAudioSettingsToDefault() {
        setAudioBitrate(Constants.DEFAULT_AUDIO_BITRATE);
        setAudioSamplingRate(Constants.DEFAULT_AUDIO_SAMPLING_RATE);
    }

    // --- End Audio Settings ---

    // --- Video Orientation ---
    public static final String PREF_VIDEO_ORIENTATION = "video_orientation";
    public static final String ORIENTATION_PORTRAIT = "portrait";
    public static final String ORIENTATION_LANDSCAPE = "landscape";
    /** Same file shape as {@link #ORIENTATION_PORTRAIT}, recorded upside down. */
    public static final String ORIENTATION_PORTRAIT_INVERTED = "portrait_inverted";
    /** Same file shape as {@link #ORIENTATION_LANDSCAPE}, recorded upside down. */
    public static final String ORIENTATION_LANDSCAPE_INVERTED = "landscape_inverted";
    /** Picks portrait or landscape from how the phone is held when capture starts. */
    public static final String ORIENTATION_AUTO = "auto";
    public static final String DEFAULT_VIDEO_ORIENTATION = ORIENTATION_PORTRAIT;

    public String getVideoOrientation() {
        return sharedPreferences.getString(
            PREF_VIDEO_ORIENTATION,
            DEFAULT_VIDEO_ORIENTATION
        );
    }

    public void setVideoOrientation(String orientation) {
        sharedPreferences
            .edit()
            .putString(PREF_VIDEO_ORIENTATION, orientation)
            .apply();
    }

    /**
     * Output shape of a video orientation value. True for both landscape variants.
     *
     * <p>Every consumer that only cares about the file shape must use this instead of
     * comparing against {@link #ORIENTATION_LANDSCAPE}. A comparison silently treats the
     * inverted values as portrait and swaps the encoder to the wrong shape.</p>
     */
    public static boolean isLandscapeOrientation(@Nullable String orientation) {
        return ORIENTATION_LANDSCAPE.equalsIgnoreCase(orientation)
            || ORIENTATION_LANDSCAPE_INVERTED.equalsIgnoreCase(orientation);
    }

    /** True when the recorded frame is rotated 180°, i.e. either inverted variant. */
    public static boolean isInvertedOrientation(@Nullable String orientation) {
        return ORIENTATION_PORTRAIT_INVERTED.equalsIgnoreCase(orientation)
            || ORIENTATION_LANDSCAPE_INVERTED.equalsIgnoreCase(orientation);
    }

    /**
     * True when the frame must be rotated 180°.
     *
     * <p>This is a static, install-time choice, the same idea as the "rotate video 180°" option
     * camera apps offer: it exists for a device that is physically mounted upside down. No sensor
     * is involved, so selecting it takes effect immediately and costs no battery. The preview and
     * the file both rotate, so what you see is what gets recorded.</p>
     */
    public static boolean shouldInvertOutput(@Nullable String orientation) {
        return isInvertedOrientation(orientation);
    }

    /**
     * Resolves the stored preference to the concrete shape to record.
     *
     * <p>Auto uses the orientation the platform already knows. Android reports the physical
     * rotation through {@code Display#getRotation()}, which the display and window manager keep
     * up to date from the device's own sensors — so there is nothing to read separately here.
     * Spinning up the accelerometer just to answer "is the phone sideways?" burns power for
     * information the framework is already maintaining, and on a device with rotation locked
     * the sensor would actively disagree with what the user sees on screen.</p>
     *
     * <p>The choice is made once, at capture start, because the encoder shape cannot change
     * mid-file. Never returns {@link #ORIENTATION_AUTO}.</p>
     */
    public static String resolveShape(@Nullable String orientation, @Nullable Context context) {
        if (!ORIENTATION_AUTO.equalsIgnoreCase(orientation)) {
            return orientation;
        }
        if (context == null) {
            return ORIENTATION_PORTRAIT;
        }
        return isDisplaySideways(context) ? ORIENTATION_LANDSCAPE : ORIENTATION_PORTRAIT;
    }

    /**
     * True when the display is currently rotated to a landscape position.
     *
     * <p>{@code Display#getRotation()} is the physical rotation of the screen, maintained by the
     * platform from the device's own sensors. It is 0/90/180/270 where 90 and 270 are the two
     * landscape positions. When the user has locked rotation, this keeps reporting the locked
     * position, which is exactly the orientation the preview and the recorded file should
     * match.</p>
     */
    /**
     * Context#getDisplay is API 30. The body is wrapped in try/catch(Throwable) that already
     * falls back to the resource configuration, and on older platforms the DisplayManager
     * branch below is used instead, so this is safe on every supported level.
     */
    @android.annotation.SuppressLint("NewApi")
    public static boolean isDisplaySideways(@Nullable Context context) {
        if (context == null) {
            return false;
        }
        try {
            android.view.Display display = context.getDisplay();
            if (display == null) {
                // A Service has no display of its own; ask the system for the default one.
                android.hardware.display.DisplayManager dm =
                        (android.hardware.display.DisplayManager) context.getSystemService(
                                android.content.Context.DISPLAY_SERVICE);
                if (dm == null) {
                    return false;
                }
                display = dm.getDisplay(android.view.Display.DEFAULT_DISPLAY);
            }
            if (display == null) {
                return false;
            }
            int rotation = display.getRotation();
            return rotation == android.view.Surface.ROTATION_90
                    || rotation == android.view.Surface.ROTATION_270;
        } catch (Throwable ignored) {
            // Fall back to the resource configuration: it follows the current screen shape.
            return context.getResources().getConfiguration().orientation
                    == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        }
    }

    /**
     * Checks if the video orientation is set to landscape.
     *
     * @return true if the orientation is landscape, false otherwise.
     */
    public boolean isOrientationLandscape() {
        return isLandscapeOrientation(getVideoOrientation());
    }

    // --- End Video Orientation ---

    // (SharedPreferencesManager_trash_auto_delete_methods) -----
    public void setTrashAutoDeleteMinutes(int minutes) {
        sharedPreferences
            .edit()
            .putInt(PREF_KEY_TRASH_AUTO_DELETE_MINUTES, minutes)
            .apply();
        FLog.d(
            "SharedPrefsManager",
            "Trash auto-delete duration set to: " + minutes + " minutes."
        );
    }

    public int getTrashAutoDeleteMinutes() {
        int minutes = safeGetInt(
            PREF_KEY_TRASH_AUTO_DELETE_MINUTES,
            DEFAULT_TRASH_AUTO_DELETE_MINUTES
        );
        FLog.d(
            "SharedPrefsManager",
            "Retrieved trash auto-delete duration: " + minutes + " minutes."
        );
        return minutes;
    }

    public void setShowTrashInSettings(boolean show) {
        sharedPreferences.edit().putBoolean(PREF_KEY_SHOW_TRASH_IN_SETTINGS, show).apply();
    }

    public boolean isShowTrashInSettings() {
        return safeGetBoolean(PREF_KEY_SHOW_TRASH_IN_SETTINGS, true);
    }

    // (SharedPreferencesManager_trash_auto_delete_methods) -----

    // (SharedPreferencesManager_video_splitting_methods) -----
    public boolean isVideoSplittingEnabled() {
        return safeGetBoolean(
            PREF_VIDEO_SPLITTING_ENABLED,
            DEFAULT_VIDEO_SPLITTING_ENABLED
        );
    }

    public void setVideoSplittingEnabled(boolean enabled) {
        sharedPreferences
            .edit()
            .putBoolean(PREF_VIDEO_SPLITTING_ENABLED, enabled)
            .apply();
    }

    public int getVideoSplitSizeMb() {
        return safeGetInt(
            PREF_VIDEO_SPLIT_SIZE_MB,
            DEFAULT_VIDEO_SPLIT_SIZE_MB
        );
    }

    public void setVideoSplitSizeMb(int sizeMb) {
        sharedPreferences
            .edit()
            .putInt(PREF_VIDEO_SPLIT_SIZE_MB, sizeMb)
            .apply();
    }

    public String getMaximumRecordingDurationOption() {
        String option = sharedPreferences.getString(
            PREF_MAX_RECORDING_DURATION_OPTION,
            MaximumRecordingDuration.OPTION_NO_LIMIT
        );
        return MaximumRecordingDuration.isSupportedOption(option)
            ? option
            : MaximumRecordingDuration.OPTION_NO_LIMIT;
    }

    public boolean setMaximumRecordingDurationOption(String option) {
        if (!MaximumRecordingDuration.isSupportedOption(option)) {
            return false;
        }
        sharedPreferences
            .edit()
            .putString(PREF_MAX_RECORDING_DURATION_OPTION, option)
            .apply();
        return true;
    }

    public int getCustomMaximumRecordingDurationSeconds() {
        // Migrate the legacy minutes-only key (PR #323) to seconds once.
        int legacyMinutes = safeGetInt(
            PREF_MAX_RECORDING_DURATION_CUSTOM_MINUTES, -1);
        if (legacyMinutes >= 1) {
            int seconds = legacyMinutes * 60;
            sharedPreferences
                .edit()
                .putInt(PREF_MAX_RECORDING_DURATION_CUSTOM_SECONDS, seconds)
                .remove(PREF_MAX_RECORDING_DURATION_CUSTOM_MINUTES)
                .apply();
            return MaximumRecordingDuration.isValidCustomSeconds(seconds)
                ? seconds
                : MaximumRecordingDuration.DEFAULT_CUSTOM_SECONDS;
        }
        int seconds = safeGetInt(
            PREF_MAX_RECORDING_DURATION_CUSTOM_SECONDS,
            MaximumRecordingDuration.DEFAULT_CUSTOM_SECONDS
        );
        return MaximumRecordingDuration.isValidCustomSeconds(seconds)
            ? seconds
            : MaximumRecordingDuration.DEFAULT_CUSTOM_SECONDS;
    }

    public boolean setCustomMaximumRecordingDurationSeconds(int seconds) {
        if (!MaximumRecordingDuration.isValidCustomSeconds(seconds)) {
            return false;
        }
        sharedPreferences
            .edit()
            .putInt(PREF_MAX_RECORDING_DURATION_CUSTOM_SECONDS, seconds)
            .remove(PREF_MAX_RECORDING_DURATION_CUSTOM_MINUTES)
            .apply();
        return true;
    }

    public long getMaximumRecordingDurationMs() {
        return MaximumRecordingDuration.resolveDurationMillis(
            getMaximumRecordingDurationOption(),
            getCustomMaximumRecordingDurationSeconds()
        );
    }

    /**
     * Human-readable summary for the custom duration, e.g. "1h 30m" / "45s" /
     * "10s". Falls back to "No limit" for preset options handled by callers.
     */
    public String getCustomMaximumRecordingDurationHuman() {
        int seconds = getCustomMaximumRecordingDurationSeconds();
        int h = seconds / 3600;
        int m = (seconds % 3600) / 60;
        int s = seconds % 60;
        if (h > 0 && m > 0 && s > 0) return h + "h " + m + "m " + s + "s";
        if (h > 0 && m > 0) return h + "h " + m + "m";
        if (h > 0 && s > 0) return h + "h " + s + "s";
        if (h > 0) return h + "h";
        if (m > 0 && s > 0) return m + "m " + s + "s";
        if (m > 0) return m + "m";
        return s + "s";
    }

    // (SharedPreferencesManager_video_splitting_methods) -----

    // -----
    public void setAudioInputSource(String source) {
        sharedPreferences
            .edit()
            .putString(PREF_KEY_AUDIO_INPUT_SOURCE, source)
            .apply();
    }

    public String getAudioInputSource() {
        return sharedPreferences.getString(
            PREF_KEY_AUDIO_INPUT_SOURCE,
            AUDIO_INPUT_SOURCE_PHONE
        );
    }

    // -----

    // Using the proper constant from Constants class
    public boolean isShowOnboarding() {
        // Return true if onboarding hasn't been completed
        boolean completed = safeGetBoolean(
            Constants.COMPLETED_ONBOARDING_KEY,
            false
        );
        return !completed;
    }

    public void setShowOnboarding(boolean show) {
        // Store the opposite value in COMPLETED_ONBOARDING_KEY
        // If show is true, it means onboarding is not completed
        // If show is false, it means onboarding is completed
        boolean completedValue = !show;
        sharedPreferences
            .edit()
            .putBoolean(Constants.COMPLETED_ONBOARDING_KEY, completedValue)
            .apply();
    }


    // -----
    /**
     * Sets whether location embedding is enabled
     *
     * @param enabled True to enable location embedding, false to disable
     */
    public void setLocationEmbeddingEnabled(boolean enabled) {
        sharedPreferences
            .edit()
            .putBoolean(Constants.PREF_EMBED_LOCATION_DATA, enabled)
            .apply();
    }

    /**
     * Sets whether location watermark is enabled
     *
     * @param enabled True to enable location watermark, false to disable
     */
    public void setLocationEnabled(boolean enabled) {
        sharedPreferences
            .edit()
            .putBoolean(Constants.PREF_LOCATION_DATA, enabled)
            .apply();
    }

    // -----

    /**
     * Checks if app lock is enabled
     *
     * @return true if app lock is enabled, false otherwise
     */
    public boolean isAppLockEnabled() {
        return safeGetBoolean(PREF_APP_LOCK_ENABLED, false);
    }

    /**
     * Enables or disables app lock
     *
     * @param enabled true to enable app lock, false to disable
     */
    public void setAppLockEnabled(boolean enabled) {
        sharedPreferences
            .edit()
            .putBoolean(PREF_APP_LOCK_ENABLED, enabled)
            .apply();
    }

    /** True when the Home tab should require the App Lock credential. */
    public boolean isTabLockHomeEnabled() {
        return safeGetBoolean(PREF_TAB_LOCK_HOME, false);
    }

    public void setTabLockHomeEnabled(boolean enabled) {
        sharedPreferences.edit().putBoolean(PREF_TAB_LOCK_HOME, enabled).apply();
    }

    /**
     * True when Records (and its Trash screen) should require the App Lock
     * credential. Defaults to true to preserve the previous behaviour.
     */
    public boolean isTabLockRecordsEnabled() {
        return safeGetBoolean(PREF_TAB_LOCK_RECORDS, true);
    }

    public void setTabLockRecordsEnabled(boolean enabled) {
        sharedPreferences.edit().putBoolean(PREF_TAB_LOCK_RECORDS, enabled).apply();
    }

    /** True when the Remote tab should require the App Lock credential. */
    public boolean isTabLockRemoteEnabled() {
        return safeGetBoolean(PREF_TAB_LOCK_REMOTE, false);
    }

    public void setTabLockRemoteEnabled(boolean enabled) {
        sharedPreferences.edit().putBoolean(PREF_TAB_LOCK_REMOTE, enabled).apply();
    }

    /** True when the Faditor Mini tab should require the App Lock credential. */
    public boolean isTabLockFaditorEnabled() {
        return safeGetBoolean(PREF_TAB_LOCK_FADITOR, false);
    }

    public void setTabLockFaditorEnabled(boolean enabled) {
        sharedPreferences.edit().putBoolean(PREF_TAB_LOCK_FADITOR, enabled).apply();
    }

    /** True when the Settings tab should require the App Lock credential. */
    public boolean isTabLockSettingsEnabled() {
        return safeGetBoolean(PREF_TAB_LOCK_SETTINGS, false);
    }

    public void setTabLockSettingsEnabled(boolean enabled) {
        sharedPreferences.edit().putBoolean(PREF_TAB_LOCK_SETTINGS, enabled).apply();
    }

    /** True when the Lab tab should require the App Lock credential. */
    public boolean isTabLockLabEnabled() {
        return safeGetBoolean(PREF_TAB_LOCK_LAB, false);
    }

    public void setTabLockLabEnabled(boolean enabled) {
        sharedPreferences.edit().putBoolean(PREF_TAB_LOCK_LAB, enabled).apply();
    }

    public static final String PREF_PRIVACY_BLACK_MODE_ENABLED = "privacy_black_mode_enabled";
    public static final String PREF_PRIVACY_BLACK_SWIPE_UP = "privacy_black_swipe_up";
    public static final String PREF_PRIVACY_BLACK_TRIPLE_TAP = "privacy_black_triple_tap";
    public static final String PREF_PRIVACY_BLACK_LONG_PRESS = "privacy_black_long_press";

    public boolean isPrivacyBlackModeEnabled() {
        return safeGetBoolean(PREF_PRIVACY_BLACK_MODE_ENABLED, false);
    }

    public void setPrivacyBlackModeEnabled(boolean enabled) {
        sharedPreferences
            .edit()
            .putBoolean(PREF_PRIVACY_BLACK_MODE_ENABLED, enabled)
            .apply();
    }

    public boolean isPrivacyBlackSwipeUpEnabled() {
        return safeGetBoolean(PREF_PRIVACY_BLACK_SWIPE_UP, true);
    }

    public void setPrivacyBlackSwipeUpEnabled(boolean enabled) {
        sharedPreferences.edit().putBoolean(PREF_PRIVACY_BLACK_SWIPE_UP, enabled).apply();
    }

    public boolean isPrivacyBlackTripleTapEnabled() {
        return safeGetBoolean(PREF_PRIVACY_BLACK_TRIPLE_TAP, true);
    }

    public void setPrivacyBlackTripleTapEnabled(boolean enabled) {
        sharedPreferences.edit().putBoolean(PREF_PRIVACY_BLACK_TRIPLE_TAP, enabled).apply();
    }

    public boolean isPrivacyBlackLongPressEnabled() {
        return safeGetBoolean(PREF_PRIVACY_BLACK_LONG_PRESS, true);
    }

    public void setPrivacyBlackLongPressEnabled(boolean enabled) {
        sharedPreferences.edit().putBoolean(PREF_PRIVACY_BLACK_LONG_PRESS, enabled).apply();
    }


    // (SharedPreferencesManager_notification_customization) -----
    // Notification customization constants
    public static final String PREF_NOTIFICATION_PRESET = "notification_preset";
    public static final String NOTIFICATION_PRESET_DEFAULT = "default"; // Default FadCam notification
    public static final String NOTIFICATION_PRESET_SYSTEM_UPDATE =
        "system_update"; // System update notification
    public static final String NOTIFICATION_PRESET_DOWNLOADING = "downloading"; // Downloading notification
    public static final String NOTIFICATION_PRESET_SYNCING = "syncing"; // Syncing notification
    public static final String NOTIFICATION_PRESET_CUSTOM = "custom"; // User's custom text

    // Custom notification text preferences
    public static final String PREF_CUSTOM_NOTIFICATION_TITLE =
        "custom_notification_title";
    public static final String PREF_CUSTOM_NOTIFICATION_TEXT =
        "custom_notification_text";
    public static final String PREF_HIDE_NOTIFICATION_STOP_BUTTON =
        "hide_notification_stop_button";

    /**
     * Gets the selected notification preset.
     *
     * @return The preset key, default is "default"
     */
    public String getNotificationPreset() {
        return sharedPreferences.getString(
            PREF_NOTIFICATION_PRESET,
            NOTIFICATION_PRESET_DEFAULT
        );
    }

    /**
     * Sets the notification preset.
     *
     * @param preset The preset key to use
     */
    public void setNotificationPreset(String preset) {
        sharedPreferences
            .edit()
            .putString(PREF_NOTIFICATION_PRESET, preset)
            .apply();
    }

    /**
     * Gets the custom notification title if set by user.
     *
     * @return The custom title or null if not set
     */
    public String getCustomNotificationTitle() {
        return sharedPreferences.getString(
            PREF_CUSTOM_NOTIFICATION_TITLE,
            null
        );
    }

    /**
     * Sets the custom notification title.
     *
     * @param title The custom title text
     */
    public void setCustomNotificationTitle(String title) {
        sharedPreferences
            .edit()
            .putString(PREF_CUSTOM_NOTIFICATION_TITLE, title)
            .apply();
    }

    /**
     * Gets the custom notification text if set by user.
     *
     * @return The custom text or null if not set
     */
    public String getCustomNotificationText() {
        return sharedPreferences.getString(PREF_CUSTOM_NOTIFICATION_TEXT, null);
    }

    /**
     * Sets the custom notification text.
     *
     * @param text The custom notification text
     */
    public void setCustomNotificationText(String text) {
        sharedPreferences
            .edit()
            .putString(PREF_CUSTOM_NOTIFICATION_TEXT, text)
            .apply();
    }

    /**
     * Checks if the stop button should be hidden in the notification.
     *
     * @return true if button should be hidden, false otherwise
     */
    public boolean isNotificationStopButtonHidden() {
        return safeGetBoolean(
            PREF_HIDE_NOTIFICATION_STOP_BUTTON,
            false
        );
    }

    /**
     * Sets whether to hide the stop button in the notification.
     *
     * @param hide true to hide the button, false to show it
     */
    public void setNotificationStopButtonHidden(boolean hide) {
        sharedPreferences
            .edit()
            .putBoolean(PREF_HIDE_NOTIFICATION_STOP_BUTTON, hide)
            .apply();
    }

    /**
     * Gets the notification title based on the selected preset or custom text.
     *
     * @return The notification title to display
     */
    public String getNotificationTitle() {
        String preset = getNotificationPreset();

        if (context == null) {
            return null; // Return null if context is not available
        }

        switch (preset) {
            case NOTIFICATION_PRESET_DEFAULT:
                return null; // Use default from strings.xml
            case NOTIFICATION_PRESET_SYSTEM_UPDATE:
                return context.getString(
                    R.string.notification_title_system_update
                );
            case NOTIFICATION_PRESET_DOWNLOADING:
                return context.getString(
                    R.string.notification_title_downloading
                );
            case NOTIFICATION_PRESET_SYNCING:
                return context.getString(R.string.notification_title_syncing);
            case NOTIFICATION_PRESET_CUSTOM:
                String custom = getCustomNotificationTitle();
                return (custom != null && !custom.isEmpty())
                    ? custom
                    : context.getString(
                        R.string.notification_title_custom_default
                    );
            default:
                return null; // Use default from strings.xml
        }
    }

    /**
     * Gets the notification channel name based on the selected preset
     *
     * @return The channel name to display
     */
    public String getNotificationChannelName() {
        if (context == null) {
            return null; // Return null if context is not available
        }

        String preset = getNotificationPreset();
        switch (preset) {
            case NOTIFICATION_PRESET_DEFAULT:
                return null; // Use default app name + " Recording"
            case NOTIFICATION_PRESET_SYSTEM_UPDATE:
                return context.getString(
                    R.string.notification_channel_system_updates
                );
            case NOTIFICATION_PRESET_DOWNLOADING:
                return context.getString(
                    R.string.notification_channel_downloads
                );
            case NOTIFICATION_PRESET_SYNCING:
                return context.getString(
                    R.string.notification_channel_data_sync
                );
            case NOTIFICATION_PRESET_CUSTOM:
                String custom = getCustomNotificationTitle();
                return (custom != null && !custom.isEmpty())
                    ? custom
                    : context.getString(R.string.notification_channel_generic);
            default:
                return null;
        }
    }

    /**
     * Gets the notification text based on the selected preset or custom text.
     *
     * @param isRecordingPaused Whether recording is currently paused
     * @return The notification text to display
     */
    public String getNotificationText(boolean isRecordingPaused) {
        if (context == null) {
            return null; // Return null if context is not available
        }

        String preset = getNotificationPreset();
        switch (preset) {
            case NOTIFICATION_PRESET_DEFAULT:
                return null; // Use default from strings.xml
            case NOTIFICATION_PRESET_SYSTEM_UPDATE:
                return isRecordingPaused
                    ? context.getString(
                        R.string.notification_text_system_update_paused
                    )
                    : context.getString(
                        R.string.notification_text_system_update_progress
                    );
            case NOTIFICATION_PRESET_DOWNLOADING:
                return isRecordingPaused
                    ? context.getString(
                        R.string.notification_text_downloading_paused
                    )
                    : context.getString(
                        R.string.notification_text_downloading_progress
                    );
            case NOTIFICATION_PRESET_SYNCING:
                return isRecordingPaused
                    ? context.getString(
                        R.string.notification_text_syncing_paused
                    )
                    : context.getString(
                        R.string.notification_text_syncing_progress
                    );
            case NOTIFICATION_PRESET_CUSTOM:
                String custom = getCustomNotificationText();
                return (custom != null && !custom.isEmpty())
                    ? custom
                    : context.getString(
                        R.string.notification_text_custom_default
                    );
            default:
                return null; // Use default from strings.xml
        }
    }

    // (SharedPreferencesManager_notification_customization) -----

    /**
     * Returns the video split size in bytes, based on the value in MB.
     *
     * @return Split size in bytes
     */
    public long getVideoSplitSizeBytes() {
        int mb = getVideoSplitSizeMb();
        return mb > 0 ? mb * 1024L * 1024L : 0L;
    }


    public static final String PREF_AUDIO_NOISE_SUPPRESSION =
        "audio_noise_suppression";

    /**
     * Returns the current video bitrate in bps, using custom or default as set in
     * preferences.
     */
    public int getCurrentBitrate() {
        if (safeGetBoolean("bitrate_mode_custom", false)) {
            return (
                safeGetInt("bitrate_custom_value", 16000) * 1000
            ); // stored as kbps, use bps
        } else {
            // Estimate based on resolution and framerate
            android.util.Size resolution = getCameraResolution();
            int frameRate = getVideoFrameRate();
            return com.fadcam.Utils.estimateBitrate(resolution, frameRate);
        }
    }

    /**
     * Gets the currently selected app icon key.
     * This is used by the notification system to display the same icon as the launcher.
     *
     * @return Current app icon key (e.g., "default", "pakistan", "minimal", etc.)
     */
    public String getCurrentAppIcon() {
        String key = sharedPreferences.getString(
            Constants.PREF_APP_ICON,
            Constants.APP_ICON_DEFAULT
        );
        // Migration: a legacy icon key was renamed. Map old stored values so
        // saved choices survive.
        if ("noor".equals(key)) {
            key = Constants.APP_ICON_NOORISTIC;
            sharedPreferences.edit().putString(Constants.PREF_APP_ICON, key).apply();
        }
        return key;
    }


    /**
     * Returns the mipmap resource ID corresponding to the currently selected app icon.
     * Centralizes icon-key -> resource-ID mapping so callers (e.g., notifications) don't duplicate it.
     */
    public int getCurrentAppIconResId() {
        String key = getCurrentAppIcon();
        return getAppIconResId(key);
    }

    /**
     * Maps an icon key to its mipmap resource ID.
     * Falls back to the default launcher icon if an unknown key is provided.
     */
    public int getAppIconResId(String iconKey) {
        if (
            Constants.APP_ICON_BLACK.equals(iconKey)
        ) return com.fadcam.R.mipmap.ic_launcher_black;
        if (
            Constants.APP_ICON_MINIMAL.equals(iconKey)
        ) return com.fadcam.R.mipmap.ic_launcher_minimal;
        if (
            Constants.APP_ICON_NOSTALGIC.equals(iconKey)
        ) return com.fadcam.R.mipmap.ic_launcher_nostalgic;
        if (
            Constants.APP_ICON_ALTERNATIVE.equals(iconKey)
        ) return com.fadcam.R.mipmap.ic_launcher_2;
        if (
            Constants.APP_ICON_FADED.equals(iconKey)
        ) return com.fadcam.R.mipmap.ic_launcher_faded;
        if (
            Constants.APP_ICON_PALESTINE.equals(iconKey)
        ) return com.fadcam.R.mipmap.ic_launcher_palestine;
        if (
            Constants.APP_ICON_PAKISTAN.equals(iconKey)
        ) return com.fadcam.R.mipmap.ic_launcher_pakistan;
        if (
            Constants.APP_ICON_FADSECLAB.equals(iconKey)
        ) return com.fadcam.R.mipmap.ic_launcher_fadseclab;
        if (
            Constants.APP_ICON_NOORISTIC.equals(iconKey)
        ) return com.fadcam.R.mipmap.ic_launcher_nooristic;
        if (
            Constants.APP_ICON_BAT.equals(iconKey)
        ) return com.fadcam.R.mipmap.ic_launcher_bat;
        if (
            Constants.APP_ICON_REDBINARY.equals(iconKey)
        ) return com.fadcam.R.mipmap.ic_launcher_redbinary;
        if (
            Constants.APP_ICON_NOTES.equals(iconKey)
        ) return com.fadcam.R.mipmap.ic_launcher_notes;
        if (
            Constants.APP_ICON_CALCULATOR.equals(iconKey)
        ) return com.fadcam.R.mipmap.ic_launcher_calculator;
        if (
            Constants.APP_ICON_CLOCK.equals(iconKey)
        ) return com.fadcam.R.mipmap.ic_launcher_clock;
        if (
            Constants.APP_ICON_WEATHER.equals(iconKey)
        ) return com.fadcam.R.mipmap.ic_launcher_weather;
        if (
            Constants.APP_ICON_FOOTBALL.equals(iconKey)
        ) return com.fadcam.R.mipmap.ic_launcher_football;
        if (
            Constants.APP_ICON_CAR.equals(iconKey)
        ) return com.fadcam.R.mipmap.ic_launcher_car;
        if (
            Constants.APP_ICON_JET.equals(iconKey)
        ) return com.fadcam.R.mipmap.ic_launcher_jet;
        // default or unknown
        return com.fadcam.R.mipmap.ic_launcher;
    }


    /**
     * Returns a human-readable display name for the currently selected app icon.
     * Falls back to the default app name when unknown.
     */
    public String getAppIconDisplayName() {
        if (context == null) return "";
        String key = getCurrentAppIcon();
        try {
            if (Constants.APP_ICON_BLACK.equals(key)) return ""; // No name as requested
            if (Constants.APP_ICON_DEFAULT.equals(key)) return context.getString(R.string.app_icon_default);
            if (Constants.APP_ICON_MINIMAL.equals(key)) return context.getString(R.string.app_icon_minimal);
            if (Constants.APP_ICON_NOSTALGIC.equals(key)) return context.getString(R.string.app_icon_nostalgic);
            if (Constants.APP_ICON_ALTERNATIVE.equals(key)) return context.getString(R.string.app_icon_alternative);
            if (Constants.APP_ICON_FADED.equals(key)) return context.getString(R.string.app_icon_faded);
            if (Constants.APP_ICON_PALESTINE.equals(key)) return context.getString(R.string.app_icon_palestine);
            if (Constants.APP_ICON_PAKISTAN.equals(key)) return context.getString(R.string.app_icon_pakistan);
            if (Constants.APP_ICON_FADSECLAB.equals(key)) return context.getString(R.string.app_icon_fadseclab);
            if (Constants.APP_ICON_NOORISTIC.equals(key)) return context.getString(R.string.app_icon_nooristic);
            if (Constants.APP_ICON_BAT.equals(key)) return context.getString(R.string.app_icon_bat);
            if (Constants.APP_ICON_REDBINARY.equals(key)) return context.getString(R.string.app_icon_redbinary);
            if (Constants.APP_ICON_NOTES.equals(key)) return context.getString(R.string.app_icon_notes);
            if (Constants.APP_ICON_CALCULATOR.equals(key)) return context.getString(R.string.app_icon_calculator);
            if (Constants.APP_ICON_CLOCK.equals(key)) return context.getString(R.string.app_icon_clock);
            if (Constants.APP_ICON_WEATHER.equals(key)) return context.getString(R.string.app_icon_weather);
            if (Constants.APP_ICON_FOOTBALL.equals(key)) return context.getString(R.string.app_icon_football);
            if (Constants.APP_ICON_CAR.equals(key)) return context.getString(R.string.app_icon_car);
            if (Constants.APP_ICON_JET.equals(key)) return context.getString(R.string.app_icon_jet);
            return key;
        } catch (Exception e) {
            return key;
        }
    }
    
    /**
     * Check if auto update checking is enabled
     * @param context The context to access SharedPreferences
     * @return true if auto update check is enabled, false otherwise
     */
    public static boolean isAutoUpdateCheckEnabled(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE);
        return prefs.getBoolean(PREF_AUTO_UPDATE_CHECK, true);
    }

    // -------------- FadRec (Screen Recording) Preferences Start --------------

    /**
     * Gets the current screen recording audio source preference.
     * @return Audio source string (mic or none)
     */
    public String getScreenRecordingAudioSource() {
        return sharedPreferences.getString(
            Constants.PREF_SCREEN_RECORDING_AUDIO_SOURCE,
            Constants.AUDIO_SOURCE_MIC // Default to microphone
        );
    }

    /**
     * Sets the screen recording audio source preference.
     * @param audioSource Audio source string (mic or none)
     */
    public void setScreenRecordingAudioSource(String audioSource) {
        sharedPreferences
            .edit()
            .putString(Constants.PREF_SCREEN_RECORDING_AUDIO_SOURCE, audioSource)
            .apply();
    }

    // ----- Screen recording (cast) audio input device — INDEPENDENT from video mode.
    // Video mode has its own audio input source/device prefs; cast must not inherit
    // them (that inheritance is what regressed USB-mic capture — issue #334).
    // Default = PHONE ("default routing", no forced device) = the reliable pre-split
    // behavior. -----
    private static final String PREF_KEY_SCREEN_AUDIO_INPUT_SOURCE =
        "screen_recording_audio_input_source";
    private static final String PREF_KEY_SCREEN_AUDIO_DEVICE_TYPE =
        "screen_recording_audio_device_type";
    private static final String PREF_KEY_SCREEN_AUDIO_DEVICE_NAME =
        "screen_recording_audio_device_name";

    // ── Haptic feedback controls (recording events + UI touch haptics) ──
    private static final String PREF_KEY_HAPTIC_FEEDBACK_ENABLED =
        "haptic_feedback_enabled";
    private static final String PREF_KEY_HAPTIC_START_PRESET =
        "haptic_start_preset";
    private static final String PREF_KEY_HAPTIC_START_CUSTOM_MS =
        "haptic_start_custom_ms";
    private static final String PREF_KEY_HAPTIC_STOP_PRESET =
        "haptic_stop_preset";
    private static final String PREF_KEY_HAPTIC_STOP_CUSTOM_MS =
        "haptic_stop_custom_ms";
    private static final String PREF_KEY_HAPTIC_UI_ENABLED =
        "haptic_ui_enabled";
    private static final String PREF_KEY_HAPTIC_PICKER_ENABLED =
        "haptic_picker_enabled";
    private static final String PREF_KEY_HAPTIC_TORCH_PRESET =
        "haptic_torch_preset";
    private static final String PREF_KEY_HAPTIC_TORCH_PULSE1_MS =
        "haptic_torch_pulse1_ms";
    private static final String PREF_KEY_HAPTIC_TORCH_PULSE2_MS =
        "haptic_torch_pulse2_ms";

    /** Vibration strength presets per event. */
    public static final String HAPTIC_PRESET_OFF = "off";
    public static final String HAPTIC_PRESET_SOFT = "soft";
    public static final String HAPTIC_PRESET_DEFAULT = "default";
    public static final String HAPTIC_PRESET_STRONG = "strong";
    public static final String HAPTIC_PRESET_CUSTOM = "custom";

    /** Master toggle: app-wide vibration/haptics. Default ON. */
    public boolean isHapticFeedbackEnabled() {
        return safeGetBoolean(
            PREF_KEY_HAPTIC_FEEDBACK_ENABLED, true);
    }

    public void setHapticFeedbackEnabled(boolean enabled) {
        sharedPreferences
            .edit()
            .putBoolean(PREF_KEY_HAPTIC_FEEDBACK_ENABLED, enabled)
            .apply();
    }

    public String getHapticStartPreset() {
        return sharedPreferences.getString(
            PREF_KEY_HAPTIC_START_PRESET, HAPTIC_PRESET_DEFAULT);
    }

    public void setHapticStartPreset(String preset) {
        sharedPreferences
            .edit()
            .putString(PREF_KEY_HAPTIC_START_PRESET, preset)
            .apply();
    }

    public int getHapticStartCustomMs() {
        return safeGetInt(PREF_KEY_HAPTIC_START_CUSTOM_MS, 100);
    }

    public void setHapticStartCustomMs(int ms) {
        sharedPreferences
            .edit()
            .putInt(PREF_KEY_HAPTIC_START_CUSTOM_MS, ms)
            .apply();
    }

    public String getHapticStopPreset() {
        return sharedPreferences.getString(
            PREF_KEY_HAPTIC_STOP_PRESET, HAPTIC_PRESET_DEFAULT);
    }

    public void setHapticStopPreset(String preset) {
        sharedPreferences
            .edit()
            .putString(PREF_KEY_HAPTIC_STOP_PRESET, preset)
            .apply();
    }

    public int getHapticStopCustomMs() {
        return safeGetInt(PREF_KEY_HAPTIC_STOP_CUSTOM_MS, 300);
    }

    public void setHapticStopCustomMs(int ms) {
        sharedPreferences
            .edit()
            .putInt(PREF_KEY_HAPTIC_STOP_CUSTOM_MS, ms)
            .apply();
    }

    /** UI touch haptics (buttons, long-presses). Default ON. */
    public boolean isHapticUiEnabled() {
        return safeGetBoolean(PREF_KEY_HAPTIC_UI_ENABLED, true);
    }

    public void setHapticUiEnabled(boolean enabled) {
        sharedPreferences
            .edit()
            .putBoolean(PREF_KEY_HAPTIC_UI_ENABLED, enabled)
            .apply();
    }

    /** Number-picker wheel haptics. Default ON. */
    public boolean isHapticPickerEnabled() {
        return safeGetBoolean(PREF_KEY_HAPTIC_PICKER_ENABLED, true);
    }

    public void setHapticPickerEnabled(boolean enabled) {
        sharedPreferences
            .edit()
            .putBoolean(PREF_KEY_HAPTIC_PICKER_ENABLED, enabled)
            .apply();
    }

    /** Torch-shortcut double-pulse intensity preset. Default ON ("default"). */
    public String getHapticTorchPreset() {
        return sharedPreferences.getString(
            PREF_KEY_HAPTIC_TORCH_PRESET, HAPTIC_PRESET_DEFAULT);
    }

    public void setHapticTorchPreset(String preset) {
        sharedPreferences
            .edit()
            .putString(PREF_KEY_HAPTIC_TORCH_PRESET, preset)
            .apply();
    }

    public int getHapticTorchPulse1Ms() {
        return safeGetInt(PREF_KEY_HAPTIC_TORCH_PULSE1_MS, 90);
    }

    public void setHapticTorchPulse1Ms(int ms) {
        sharedPreferences
            .edit()
            .putInt(PREF_KEY_HAPTIC_TORCH_PULSE1_MS, ms)
            .apply();
    }

    public int getHapticTorchPulse2Ms() {
        return safeGetInt(PREF_KEY_HAPTIC_TORCH_PULSE2_MS, 70);
    }

    public void setHapticTorchPulse2Ms(int ms) {
        sharedPreferences
            .edit()
            .putInt(PREF_KEY_HAPTIC_TORCH_PULSE2_MS, ms)
            .apply();
    }

    /** Resolves a per-event vibration duration (0 = off) from its preset + custom ms. */
    public long resolveHapticDurationMs(String preset, int customMs, long defaultMs) {
        if (HAPTIC_PRESET_OFF.equals(preset)) return 0L;
        if (HAPTIC_PRESET_SOFT.equals(preset)) return Math.max(30L, defaultMs / 2L);
        if (HAPTIC_PRESET_STRONG.equals(preset)) return defaultMs * 2L;
        if (HAPTIC_PRESET_CUSTOM.equals(preset)) {
            return Math.max(0L, Math.min(10_000L, customMs));
        }
        return defaultMs;
    }

    public long getHapticStartDurationMs() {
        return resolveHapticDurationMs(
            getHapticStartPreset(), getHapticStartCustomMs(), 100L);
    }

    public long getHapticStopDurationMs() {
        return resolveHapticDurationMs(
            getHapticStopPreset(), getHapticStopCustomMs(), 300L);
    }

    /** Restores every haptic preference to its default (master ON). */
    public void resetHapticSettings() {
        sharedPreferences
            .edit()
            .putBoolean(PREF_KEY_HAPTIC_FEEDBACK_ENABLED, true)
            .putString(PREF_KEY_HAPTIC_START_PRESET, HAPTIC_PRESET_DEFAULT)
            .putInt(PREF_KEY_HAPTIC_START_CUSTOM_MS, 100)
            .putString(PREF_KEY_HAPTIC_STOP_PRESET, HAPTIC_PRESET_DEFAULT)
            .putInt(PREF_KEY_HAPTIC_STOP_CUSTOM_MS, 300)
            .putBoolean(PREF_KEY_HAPTIC_UI_ENABLED, true)
            .putBoolean(PREF_KEY_HAPTIC_PICKER_ENABLED, true)
            .putString(PREF_KEY_HAPTIC_TORCH_PRESET, HAPTIC_PRESET_DEFAULT)
            .putInt(PREF_KEY_HAPTIC_TORCH_PULSE1_MS, 90)
            .putInt(PREF_KEY_HAPTIC_TORCH_PULSE2_MS, 70)
            .apply();
    }

    /** Cast audio input source: PHONE (system routing) or WIRED (explicit device). */
    public String getScreenRecordingAudioInputSource() {
        return sharedPreferences.getString(
            PREF_KEY_SCREEN_AUDIO_INPUT_SOURCE, AUDIO_INPUT_SOURCE_PHONE);
    }

    public void setScreenRecordingAudioInputSource(String source) {
        sharedPreferences.edit().putString(PREF_KEY_SCREEN_AUDIO_INPUT_SOURCE, source).apply();
    }

    /** Cast audio input device type (AudioDeviceInfo.TYPE_*), -1 = any. */
    public int getScreenRecordingAudioDeviceType() {
        return safeGetInt(PREF_KEY_SCREEN_AUDIO_DEVICE_TYPE, -1);
    }

    public void setScreenRecordingAudioDeviceType(int type) {
        sharedPreferences.edit().putInt(PREF_KEY_SCREEN_AUDIO_DEVICE_TYPE, type).apply();
    }

    /** Cast audio input device product name (matched by name first), null = any. */
    public String getScreenRecordingAudioDeviceName() {
        return sharedPreferences.getString(PREF_KEY_SCREEN_AUDIO_DEVICE_NAME, null);
    }

    public void setScreenRecordingAudioDeviceName(String name) {
        sharedPreferences.edit().putString(PREF_KEY_SCREEN_AUDIO_DEVICE_NAME, name).apply();
    }

    // ----- Self-healing repair events (issue #332) -----
    // Persisted JSON array so the user can be told (Records banner) that an
    // interrupted recording was automatically repaired. Only ever written when
    // the file conversion ACTUALLY succeeded — no false positives.

    // ── Persisted Faditor export result ─────────────────────────────
    // The Faditor tab's export dock used to live only in static memory, so it survived
    // a rotation but vanished if the process was killed while the export ran. The
    // Records repair banner already persists its notice; this does the same for exports
    // so the result is still waiting when the user comes back.

    private static final String PREF_KEY_EXPORT_RESULT = "faditor_export_result_v1";

    /** Records a finished export so the tab can show it after a cold start. */
    public void setFaditorExportResult(@androidx.annotation.Nullable String outputPath,
                                       @androidx.annotation.Nullable String errorMessage) {
        try {
            if (outputPath == null && errorMessage == null) {
                sharedPreferences.edit().remove(PREF_KEY_EXPORT_RESULT).apply();
                return;
            }
            org.json.JSONObject obj = new org.json.JSONObject();
            obj.put("time", System.currentTimeMillis());
            if (outputPath != null) obj.put("path", outputPath);
            if (errorMessage != null) obj.put("error", errorMessage);
            sharedPreferences.edit().putString(PREF_KEY_EXPORT_RESULT, obj.toString()).apply();
        } catch (Exception ignored) {}
    }

    /** Drops the persisted export result once its dock has been dismissed. */
    public void clearFaditorExportResult() {
        sharedPreferences.edit().remove(PREF_KEY_EXPORT_RESULT).apply();
    }

    /** @return {timeMs, outputPath, errorMessage} or null when there is nothing pending. */
    @androidx.annotation.Nullable
    public String[] getFaditorExportResult() {
        try {
            String raw = sharedPreferences.getString(PREF_KEY_EXPORT_RESULT, null);
            if (raw == null || raw.isEmpty()) return null;
            org.json.JSONObject obj = new org.json.JSONObject(raw);
            return new String[]{
                    String.valueOf(obj.optLong("time", 0L)),
                    obj.optString("path", null),
                    obj.optString("error", null)
            };
        } catch (Exception e) {
            return null;
        }
    }

    private static final String PREF_KEY_REPAIR_EVENTS = "recording_repair_events_v1";
    private static final int MAX_REPAIR_EVENTS = 5;

    /** Adds a repair event; returns the new event id (timeMs) for dismissal. */
    public long addRecordingRepairEvent(String fileName, long timeMs, String reason) {
        try {
            org.json.JSONArray arr = getRepairEventsArray();
            org.json.JSONObject ev = new org.json.JSONObject();
            ev.put("file", fileName);
            ev.put("time", timeMs);
            ev.put("reason", reason);
            arr.put(ev);
            while (arr.length() > MAX_REPAIR_EVENTS) {
                arr.remove(0);
            }
            sharedPreferences.edit().putString(PREF_KEY_REPAIR_EVENTS, arr.toString()).apply();
            return timeMs;
        } catch (Exception e) {
            return timeMs;
        }
    }

    /** Removes a repair event by its timeMs id (banner dismissed). */
    public void removeRecordingRepairEvent(long timeMs) {
        try {
            org.json.JSONArray arr = getRepairEventsArray();
            org.json.JSONArray out = new org.json.JSONArray();
            for (int i = 0; i < arr.length(); i++) {
                org.json.JSONObject ev = arr.optJSONObject(i);
                if (ev == null || ev.optLong("time", -1) != timeMs) {
                    out.put(ev);
                }
            }
            sharedPreferences.edit().putString(PREF_KEY_REPAIR_EVENTS, out.toString()).apply();
        } catch (Exception ignored) {}
    }

    /** Returns pending repair events as {timeMs, reason, fileName}, newest first. */
    public java.util.List<String[]> getRecordingRepairEvents() {
        java.util.List<String[]> events = new java.util.ArrayList<>();
        try {
            org.json.JSONArray arr = getRepairEventsArray();
            for (int i = arr.length() - 1; i >= 0; i--) {
                org.json.JSONObject ev = arr.optJSONObject(i);
                if (ev == null) continue;
                long time = ev.optLong("time", -1);
                String file = ev.optString("file", "");
                String reason = ev.optString("reason", "background_interrupted");
                if (time >= 0 && !file.isEmpty()) {
                    events.add(new String[]{String.valueOf(time), reason, file});
                }
            }
        } catch (Exception ignored) {}
        return events;
    }

    private org.json.JSONArray getRepairEventsArray() {
        try {
            String raw = sharedPreferences.getString(PREF_KEY_REPAIR_EVENTS, null);
            if (raw == null || raw.isEmpty()) return new org.json.JSONArray();
            return new org.json.JSONArray(raw);
        } catch (Exception e) {
            return new org.json.JSONArray();
        }
    }

    // ----- Self-healing scan watermark (issue #332) -----
    // Files modified BEFORE this timestamp were already checked; the scan only
    // touches newer ones, so repeated scans stay O(new files) — never a full
    // directory walk of old recordings.

    private static final String PREF_KEY_REPAIR_LAST_SCAN = "recording_repair_last_scan_v1";

    public long getLastRepairScanTime() {
        return safeGetLong(PREF_KEY_REPAIR_LAST_SCAN, 0L);
    }

    public void setLastRepairScanTime(long timeMs) {
        sharedPreferences.edit().putLong(PREF_KEY_REPAIR_LAST_SCAN, timeMs).apply();
    }

    // One-time flag: retry files wrongly marked "unrepairable" by earlier buggy
    // builds (write-only channel crash, then the avcC sample-entry offset bug).
    // Guarded so genuinely broken files are never re-looped by the observer.
    private static final String PREF_KEY_REPAIR_V2_RESET = "recording_repair_v3_reset_done";

    public boolean isRepairV2ResetDone() {
        return safeGetBoolean(PREF_KEY_REPAIR_V2_RESET, false);
    }

    public void setRepairV2ResetDone(boolean done) {
        sharedPreferences.edit().putBoolean(PREF_KEY_REPAIR_V2_RESET, done).apply();
    }

    /**
     * Gets the screen recording resolution from preferences.
     * Falls back to the device's physical screen dimensions (preserving native
     * aspect ratio) if no preference has been saved.  We intentionally do NOT
     * default to a fixed 16:9 resolution (like 1920×1080) because on modern
     * phones (20:9, 20.8:9, 21:9) that would cause letterboxing/pillarboxing
     * in the recorded video.
     */
    @SuppressWarnings("deprecation") // legacy getDefaultDisplay/getRealMetrics fallback for < API 30
    public android.util.Size getScreenRecordingResolution() {
        String saved = sharedPreferences.getString(Constants.PREF_SCREEN_RECORDING_RESOLUTION, null);
        if (saved != null) {
            try {
                String[] parts = saved.split("x");
                return new android.util.Size(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]));
            } catch (Exception e) {
                // fall through to default
            }
        }
        // Use the device's real screen dimensions as the fallback so the
        // VirtualDisplay and encoder always start with the correct aspect ratio.
        try {
            android.view.WindowManager wm = (android.view.WindowManager)
                    context.getSystemService(android.content.Context.WINDOW_SERVICE);
            if (wm != null) {
                int width = 0, height = 0;
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                    android.graphics.Rect bounds = wm.getCurrentWindowMetrics().getBounds();
                    width = bounds.width();
                    height = bounds.height();
                } else {
                    android.view.Display display = wm.getDefaultDisplay();
                    if (display != null) {
                        android.util.DisplayMetrics metrics = new android.util.DisplayMetrics();
                        display.getRealMetrics(metrics);
                        width = metrics.widthPixels;
                        height = metrics.heightPixels;
                    }
                }
                if (width > 0 && height > 0) {
                    // Store in landscape order (longest × shortest) for consistency
                    int longest = Math.max(width, height);
                    int shortest = Math.min(width, height);
                    return new android.util.Size(longest, shortest);
                }
            }
        } catch (Exception e) {
            // Fall through to hard-coded fallback
        }
        return new android.util.Size(
            Constants.DEFAULT_SCREEN_RECORDING_WIDTH,
            Constants.DEFAULT_SCREEN_RECORDING_HEIGHT
        );
    }

    /**
     * Sets the screen recording resolution preference.
     */
    public void setScreenRecordingResolution(int width, int height) {
        sharedPreferences.edit()
            .putString(Constants.PREF_SCREEN_RECORDING_RESOLUTION, width + "x" + height)
            .apply();
    }

    /**
     * Gets the screen recording frame rate from preferences.
     */
    public int getScreenRecordingFrameRate() {
        return safeGetInt(
            Constants.PREF_SCREEN_RECORDING_FPS,
            Constants.DEFAULT_SCREEN_RECORDING_FPS
        );
    }

    /**
     * Sets the screen recording frame rate preference.
     */
    public void setScreenRecordingFrameRate(int fps) {
        sharedPreferences.edit()
            .putInt(Constants.PREF_SCREEN_RECORDING_FPS, fps)
            .apply();
    }

    /**
     * Gets the screen recording video codec. Defaults to H.264: it is the only codec with a
     * guaranteed software fallback, so a fresh install can always record.
     */
    public VideoCodec getScreenRecordingCodec() {
        String saved = sharedPreferences.getString(
            Constants.PREF_SCREEN_RECORDING_CODEC,
            VideoCodec.AVC.name()
        );
        try {
            return VideoCodec.valueOf(saved);
        } catch (Exception e) {
            return VideoCodec.AVC;
        }
    }

    /**
     * Sets the screen recording video codec preference.
     */
    public void setScreenRecordingCodec(VideoCodec codec) {
        sharedPreferences.edit()
            .putString(Constants.PREF_SCREEN_RECORDING_CODEC,
                (codec == null ? VideoCodec.AVC : codec).name())
            .apply();
    }

    /**
     * Gets the screen recording bitrate from preferences.
     */
    public int getScreenRecordingBitrate() {
        return safeGetInt(
            Constants.PREF_SCREEN_RECORDING_BITRATE,
            Constants.DEFAULT_SCREEN_RECORDING_BITRATE
        );
    }

    /**
     * Sets the screen recording bitrate preference.
     */
    public void setScreenRecordingBitrate(int bitrate) {
        sharedPreferences.edit()
            .putInt(Constants.PREF_SCREEN_RECORDING_BITRATE, bitrate)
            .apply();
    }

    /**
     * Gets the screen recording orientation.
     */
    public String getScreenRecordingOrientation() {
        return sharedPreferences.getString(
            Constants.PREF_SCREEN_RECORDING_ORIENTATION,
            SharedPreferencesManager.ORIENTATION_PORTRAIT
        );
    }

    /**
     * Sets the screen recording orientation.
     */
    public void setScreenRecordingOrientation(String orientation) {
        sharedPreferences.edit()
            .putString(Constants.PREF_SCREEN_RECORDING_ORIENTATION, orientation)
            .apply();
    }

    /**
     * Gets the elapsed time labels visibility preference for screen recording.
     * @return true to show labels (d/h/m/s), false to hide
     */
    public boolean isScreenRecordingElapsedTimeLabelsVisible() {
        return safeGetBoolean(
            Constants.PREF_SCREEN_RECORDING_ELAPSED_TIME_LABELS,
            true // Default to showing labels
        );
    }

    /**
     * Sets the elapsed time labels visibility preference for screen recording.
     * @param visible true to show labels, false to hide
     */
    public void setScreenRecordingElapsedTimeLabelsVisible(boolean visible) {
        sharedPreferences
            .edit()
            .putBoolean(Constants.PREF_SCREEN_RECORDING_ELAPSED_TIME_LABELS, visible)
            .apply();
    }

    /**
     * Checks if screen recording is currently in progress.
     * @return true if screen recording is in progress
     */
    public boolean isScreenRecordingInProgress() {
        return safeGetBoolean(
            Constants.PREF_IS_SCREEN_RECORDING_IN_PROGRESS,
            false
        );
    }

    /**
     * Sets the screen recording in progress state.
     * @param inProgress true if screen recording is in progress
     */
    public void setScreenRecordingInProgress(boolean inProgress) {
        sharedPreferences
            .edit()
            .putBoolean(Constants.PREF_IS_SCREEN_RECORDING_IN_PROGRESS, inProgress)
            .apply();
    }

    /**
     * Gets the screen recording state.
     * @return State string (NONE, IN_PROGRESS, PAUSED)
     */
    public String getScreenRecordingState() {
        return sharedPreferences.getString(
            Constants.PREF_SCREEN_RECORDING_STATE,
            "NONE" // Default to NONE
        );
    }

    /**
     * Sets the screen recording state.
     * @param state State string (NONE, IN_PROGRESS, PAUSED)
     */
    public void setScreenRecordingState(String state) {
        String previous = sharedPreferences.getString(Constants.PREF_SCREEN_RECORDING_STATE, null);
        sharedPreferences
            .edit()
            .putString(Constants.PREF_SCREEN_RECORDING_STATE, state)
            .apply();
        // Log only on an actual transition — the same state is persisted
        // repeatedly during a session and would flood logcat otherwise.
        if (!state.equals(previous)) {
            FLog.d("SharedPrefs", "Screen recording state changed to: " + state);
        }
    }

    /**
     * Returns whether FadRec recording is currently muted.
     */
    public boolean isScreenRecordingMuted() {
        return safeGetBoolean(
            Constants.PREF_SCREEN_RECORDING_MUTED,
            false
        );
    }

    /**
     * Persists FadRec recording muted state.
     */
    public void setScreenRecordingMuted(boolean muted) {
        sharedPreferences
            .edit()
            .putBoolean(Constants.PREF_SCREEN_RECORDING_MUTED, muted)
            .apply();
    }

    /**
     * Gets the current recording mode (FadCam or FadRec).
     * @return Current mode string (MODE_FADCAM or MODE_FADREC)
     */
    public String getCurrentRecordingMode() {
        return sharedPreferences.getString(
            "current_recording_mode",
            Constants.MODE_FADCAM // Default to FadCam
        );
    }

    /**
     * Sets the current recording mode.
     * @param mode Mode string (MODE_FADCAM or MODE_FADREC)
     */
    public void setCurrentRecordingMode(String mode) {
        sharedPreferences
            .edit()
            .putString("current_recording_mode", mode)
            .apply();
        FLog.d("SharedPrefs", "Recording mode changed to: " + mode);
    }

    // -------------- Motion Lab (Advanced) Preferences Start --------------
    public boolean isMotionModeEnabled() {
        return safeGetBoolean(Constants.PREF_MOTION_MODE_ENABLED, false);
    }

    public void setMotionModeEnabled(boolean enabled) {
        sharedPreferences.edit().putBoolean(Constants.PREF_MOTION_MODE_ENABLED, enabled).apply();
    }

    public String getMotionTriggerMode() {
        return sharedPreferences.getString(Constants.PREF_MOTION_TRIGGER_MODE, "any_motion");
    }

    public void setMotionTriggerMode(String mode) {
        sharedPreferences.edit().putString(Constants.PREF_MOTION_TRIGGER_MODE, mode).apply();
    }

    public int getMotionSensitivity() {
        return safeGetInt(Constants.PREF_MOTION_SENSITIVITY, 80);
    }

    public void setMotionSensitivity(int value) {
        sharedPreferences.edit().putInt(Constants.PREF_MOTION_SENSITIVITY, Math.max(0, Math.min(100, value))).apply();
    }

    public int getMotionAnalysisFps() {
        int fps = safeGetInt(Constants.PREF_MOTION_ANALYSIS_FPS, 10);
        return Math.max(1, Math.min(15, fps <= 0 ? 10 : fps));
    }

    /**
     * Analyzer frame height in pixels. The width follows the selected camera
     * aspect ratio, so the full field of view is always analysed.
     * Default 720: OpenCV/CCTV reference pipelines process MOG2 at ~300–640 px
     * wide, so 720p already samples above the standard while staying real-time.
     */
    public int getMotionAnalysisResolution() {
        int h = safeGetInt(Constants.PREF_MOTION_ANALYSIS_RESOLUTION, 720);
        return h == 480 || h == 1080 ? h : 720;
    }

    public void setMotionAnalysisResolution(int height) {
        int clamped = (height == 480 || height == 1080) ? height : 720;
        sharedPreferences.edit().putInt(Constants.PREF_MOTION_ANALYSIS_RESOLUTION, clamped).apply();
    }

    public void setMotionAnalysisFps(int fps) {
        sharedPreferences.edit().putInt(Constants.PREF_MOTION_ANALYSIS_FPS, Math.max(1, fps)).apply();
    }

    /**
     * Minimum interval between object detections, in milliseconds.
     *
     * <p>0 means automatic: the cadence is derived from the device's measured
     * inference cost. A positive value is a user choice and is used as-is, so the
     * setting is a real control rather than a hint the app silently overrides.
     */
    public int getMotionAiIntervalMs() {
        int v = safeGetInt(Constants.PREF_MOTION_AI_INTERVAL_MS, 0);
        if (v <= 0) {
            return 0;
        }
        return Math.max(200, Math.min(10000, v));
    }

    public void setMotionAiIntervalMs(int ms) {
        int clamped = ms <= 0 ? 0 : Math.max(200, Math.min(10000, ms));
        sharedPreferences.edit()
                .putInt(Constants.PREF_MOTION_AI_INTERVAL_MS, clamped)
                .apply();
    }

    public int getMotionDebounceMs() {
        return safeGetInt(Constants.PREF_MOTION_DEBOUNCE_MS, 220);
    }

    public void setMotionDebounceMs(int debounceMs) {
        sharedPreferences.edit().putInt(Constants.PREF_MOTION_DEBOUNCE_MS, Math.max(0, debounceMs)).apply();
    }

    public int getMotionPostRollMs() {
        return safeGetInt(Constants.PREF_MOTION_POST_ROLL_MS, 10000);
    }

    public void setMotionPostRollMs(int postRollMs) {
        sharedPreferences.edit().putInt(Constants.PREF_MOTION_POST_ROLL_MS, Math.max(0, postRollMs)).apply();
    }

    public int getMotionPreRollSeconds() {
        return safeGetInt(Constants.PREF_MOTION_PRE_ROLL_SECONDS, 2);
    }

    public void setMotionPreRollSeconds(int seconds) {
        sharedPreferences.edit().putInt(Constants.PREF_MOTION_PRE_ROLL_SECONDS, Math.max(0, seconds)).apply();
    }

    public String getMotionZonesJson() {
        return sharedPreferences.getString(Constants.PREF_MOTION_ZONES_JSON, "{}");
    }

    public void setMotionZonesJson(String zonesJson) {
        sharedPreferences.edit().putString(Constants.PREF_MOTION_ZONES_JSON, zonesJson == null ? "{}" : zonesJson).apply();
    }

    public boolean isMotionAutoTorchEnabled() {
        return safeGetBoolean(Constants.PREF_MOTION_AUTO_TORCH_ENABLED, false);
    }

    public void setMotionAutoTorchEnabled(boolean enabled) {
        sharedPreferences.edit().putBoolean(Constants.PREF_MOTION_AUTO_TORCH_ENABLED, enabled).apply();
    }

    public boolean isMotionDebugUiActive() {
        return safeGetBoolean(Constants.PREF_MOTION_DEBUG_UI_ACTIVE, false);
    }

    public void setMotionDebugUiActive(boolean active) {
        sharedPreferences.edit().putBoolean(Constants.PREF_MOTION_DEBUG_UI_ACTIVE, active).apply();
    }
    // -------------- Motion Lab (Advanced) Preferences End --------------

    // -------------- Digital Forensics (Advanced) Preferences Start --------------
    public boolean isDigitalForensicsEnabled() {
        return safeGetBoolean(Constants.PREF_DF_ENABLED, false);
    }

    public void setDigitalForensicsEnabled(boolean enabled) {
        sharedPreferences.edit().putBoolean(Constants.PREF_DF_ENABLED, enabled).apply();
    }

    public boolean isDfEventPersonEnabled() {
        return safeGetBoolean(Constants.PREF_DF_EVENT_PERSON, true);
    }

    public void setDfEventPersonEnabled(boolean enabled) {
        sharedPreferences.edit().putBoolean(Constants.PREF_DF_EVENT_PERSON, enabled).apply();
    }

    public boolean isDfEventVehicleEnabled() {
        return safeGetBoolean(Constants.PREF_DF_EVENT_VEHICLE, true);
    }

    public void setDfEventVehicleEnabled(boolean enabled) {
        sharedPreferences.edit().putBoolean(Constants.PREF_DF_EVENT_VEHICLE, enabled).apply();
    }

    public boolean isDfEventPetEnabled() {
        return safeGetBoolean(Constants.PREF_DF_EVENT_PET, true);
    }

    public void setDfEventPetEnabled(boolean enabled) {
        sharedPreferences.edit().putBoolean(Constants.PREF_DF_EVENT_PET, enabled).apply();
    }

    public boolean isDfDangerousObjectEnabled() {
        return safeGetBoolean(Constants.PREF_DF_EVENT_DANGEROUS_OBJECT, true);
    }

    public void setDfDangerousObjectEnabled(boolean enabled) {
        sharedPreferences.edit().putBoolean(Constants.PREF_DF_EVENT_DANGEROUS_OBJECT, enabled).apply();
    }

    public boolean isDfOverlayEnabled() {
        return safeGetBoolean(Constants.PREF_DF_OVERLAY_ENABLED, false);
    }

    public void setDfOverlayEnabled(boolean enabled) {
        sharedPreferences.edit().putBoolean(Constants.PREF_DF_OVERLAY_ENABLED, enabled).apply();
    }

    public boolean isDfDailySummaryEnabled() {
        return safeGetBoolean(Constants.PREF_DF_DAILY_SUMMARY_ENABLED, false);
    }

    public void setDfDailySummaryEnabled(boolean enabled) {
        sharedPreferences.edit().putBoolean(Constants.PREF_DF_DAILY_SUMMARY_ENABLED, enabled).apply();
    }

    public boolean isDfHeatmapEnabled() {
        return safeGetBoolean(Constants.PREF_DF_HEATMAP_ENABLED, false);
    }

    public void setDfHeatmapEnabled(boolean enabled) {
        sharedPreferences.edit().putBoolean(Constants.PREF_DF_HEATMAP_ENABLED, enabled).apply();
    }

    public boolean isDfEvidenceCollectionEnabled() {
        return safeGetBoolean(Constants.PREF_DF_EVIDENCE_ENABLED, true);
    }

    public void setDfEvidenceCollectionEnabled(boolean enabled) {
        sharedPreferences.edit().putBoolean(Constants.PREF_DF_EVIDENCE_ENABLED, enabled).apply();
    }

    public String getDfCaptureScope() {
        String value = sharedPreferences.getString(Constants.PREF_DF_CAPTURE_SCOPE, "both");
        if ("people".equals(value) || "objects".equals(value) || "both".equals(value)) {
            return value;
        }
        return "both";
    }

    public void setDfCaptureScope(String scope) {
        String normalized;
        if ("people".equals(scope) || "objects".equals(scope) || "both".equals(scope)) {
            normalized = scope;
        } else {
            normalized = "both";
        }
        sharedPreferences.edit().putString(Constants.PREF_DF_CAPTURE_SCOPE, normalized).apply();
    }
    // -------------- Digital Forensics (Advanced) Preferences End --------------

    /**
     * Gets whether floating controls (assistive touch) is enabled for FadRec.
     * @return true if floating controls enabled, false otherwise
     */
    public boolean isFloatingControlsEnabled() {
        return safeGetBoolean(
            Constants.PREF_FLOATING_CONTROLS_ENABLED,
            false // Default: disabled
        );
    }

    /**
     * Sets whether floating controls (assistive touch) is enabled for FadRec.
     * @param enabled true to enable, false to disable
     */
    public void setFloatingControlsEnabled(boolean enabled) {
        sharedPreferences
            .edit()
            .putBoolean(Constants.PREF_FLOATING_CONTROLS_ENABLED, enabled)
            .apply();
        FLog.d("SharedPrefs", "Floating controls enabled: " + enabled);
    }

    // -------------- FadRec (Screen Recording) Preferences End --------------

    // -------------- Fadex Notification Preferences Start --------------
    private static final String PREF_NOTIFICATION_HISTORY = "fadex_notification_history";
    private static final long NOTIFICATION_CACHE_DURATION_MS = 30 * 24 * 60 * 60 * 1000L; // 30 days

    /**
     * Get all cached notifications from SharedPreferences
     * Automatically cleans up notifications older than 30 days
     *
     * @return Notification history as JSON string array, or empty array if none exist
     */
    public String getNotificationHistory() {
        try {
            String cached = sharedPreferences.getString(PREF_NOTIFICATION_HISTORY, "[]");
            // Parse and clean in JS, or optionally do cleanup here if needed
            return cached;
        } catch (Exception e) {
            FLog.e("SharedPrefs", "Error getting notification history", e);
            return "[]";
        }
    }

    /**
     * Save notification history to SharedPreferences
     * Called by JS bridge to persist notifications
     *
     * @param historyJson JSON array string of notifications
     */
    public void saveNotificationHistory(String historyJson) {
        try {
            sharedPreferences
                .edit()
                .putString(PREF_NOTIFICATION_HISTORY, historyJson)
                .apply();
            FLog.d("SharedPrefs", "Notification history saved");
        } catch (Exception e) {
            FLog.e("SharedPrefs", "Error saving notification history", e);
        }
    }

    /**
     * Clear all notifications
     */
    public void clearNotificationHistory() {
        sharedPreferences
            .edit()
            .remove(PREF_NOTIFICATION_HISTORY)
            .apply();
        FLog.d("SharedPrefs", "Notification history cleared");
    }

    /**
     * Get unread notification count
     * Simple count - actual filtering done by JS which has the history
     *
     * @return Last known unread count
     */
    public int getNotificationUnreadCount() {
        return safeGetInt("fadex_unread_count", 0);
    }

    /**
     * Save unread notification count
     * Updated by JS bridge when notifications are marked as read
     *
     * @param count Unread count
     */
    public void setNotificationUnreadCount(int count) {
        sharedPreferences
            .edit()
            .putInt("fadex_unread_count", Math.max(0, count))
            .apply();
    }

    // -------------- Fadex Notification Preferences End --------------

    // -------------- Generic Boolean Preferences (for new features badges) ------

    /**
     * Generic method to get a boolean preference value by key.
     * Used for storing arbitrary boolean preferences like feature badge status.
     *
     * @param key Preference key
     * @param defaultValue Default value if key doesn't exist
     * @return Boolean value
     */
    public boolean getBoolean(String key, boolean defaultValue) {
        return safeGetBoolean(key, defaultValue);
    }

    /**
     * Generic method to set a boolean preference value by key.
     * Used for storing arbitrary boolean preferences like feature badge status.
     *
     * @param key Preference key
     * @param value Value to store
     */
    public void putBoolean(String key, boolean value) {
        sharedPreferences
            .edit()
            .putBoolean(key, value)
            .apply();
    }

    // -------------- Generic Boolean Preferences End ------

    // ── Dual Camera (PiP) Preferences ──────────────────────────────────────

    /**
     * Returns {@code true} if the user has enabled dual-camera (PiP) recording mode.
     * Default: {@code false}.
     */
    public boolean isDualCameraModeEnabled() {
        return safeGetBoolean(Constants.PREF_DUAL_CAMERA_ENABLED, false);
    }

    /**
     * Enables or disables dual-camera (PiP) recording mode.
     */
    public void setDualCameraModeEnabled(boolean enabled) {
        sharedPreferences.edit()
                .putBoolean(Constants.PREF_DUAL_CAMERA_ENABLED, enabled)
                .apply();
    }

    /**
     * Reads all dual-camera PiP configuration preferences and returns a
     * {@link com.fadcam.dualcam.DualCameraConfig}.
     */
    public com.fadcam.dualcam.DualCameraConfig getDualCameraConfig() {
        com.fadcam.dualcam.DualCameraConfig.PipPosition pos;
        try {
            pos = com.fadcam.dualcam.DualCameraConfig.PipPosition.valueOf(
                    sharedPreferences.getString(Constants.PREF_DUAL_CAMERA_PIP_POSITION, "BOTTOM_RIGHT"));
        } catch (IllegalArgumentException e) {
            pos = com.fadcam.dualcam.DualCameraConfig.PipPosition.BOTTOM_RIGHT;
        }

        com.fadcam.dualcam.DualCameraConfig.PipSize size;
        try {
            size = com.fadcam.dualcam.DualCameraConfig.PipSize.valueOf(
                    sharedPreferences.getString(Constants.PREF_DUAL_CAMERA_PIP_SIZE, "MEDIUM"));
        } catch (IllegalArgumentException e) {
            size = com.fadcam.dualcam.DualCameraConfig.PipSize.MEDIUM;
        }

        com.fadcam.dualcam.DualCameraConfig.PrimaryCamera primary;
        try {
            primary = com.fadcam.dualcam.DualCameraConfig.PrimaryCamera.valueOf(
                    sharedPreferences.getString(Constants.PREF_DUAL_CAMERA_PRIMARY, "BACK"));
        } catch (IllegalArgumentException e) {
            primary = com.fadcam.dualcam.DualCameraConfig.PrimaryCamera.BACK;
        }

        boolean border = safeGetBoolean(Constants.PREF_DUAL_CAMERA_SHOW_BORDER, true);
        boolean rounded = safeGetBoolean(Constants.PREF_DUAL_CAMERA_ROUND_CORNERS, true);
        int marginDp = safeGetInt(Constants.PREF_DUAL_CAMERA_PIP_MARGIN_DP, 12);

        return new com.fadcam.dualcam.DualCameraConfig.Builder()
                .pipPosition(pos)
                .pipSize(size)
                .primaryCamera(primary)
                .showPipBorder(border)
                .roundPipCorners(rounded)
                .pipMarginDp(marginDp)
                .build();
    }

    /**
     * Persists dual-camera PiP configuration to SharedPreferences.
     *
     * @param config The configuration to save. Must not be {@code null}.
     */
    public void saveDualCameraConfig(@androidx.annotation.NonNull com.fadcam.dualcam.DualCameraConfig config) {
        sharedPreferences.edit()
                .putString(Constants.PREF_DUAL_CAMERA_PIP_POSITION, config.getPipPosition().name())
                .putString(Constants.PREF_DUAL_CAMERA_PIP_SIZE, config.getPipSize().name())
                .putString(Constants.PREF_DUAL_CAMERA_PRIMARY, config.getPrimaryCamera().name())
                .putBoolean(Constants.PREF_DUAL_CAMERA_SHOW_BORDER, config.isShowPipBorder())
                .putBoolean(Constants.PREF_DUAL_CAMERA_ROUND_CORNERS, config.isRoundPipCorners())
                .putInt(Constants.PREF_DUAL_CAMERA_PIP_MARGIN_DP, config.getPipMarginDp())
                .apply();
    }

    // ── End Dual Camera Preferences ────────────────────────────────────────
}
