package com.fadcam.ui;

import com.fadcam.Log;
import android.Manifest;
import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.app.ActivityManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.UriPermission;
import android.content.pm.PackageManager;
import android.content.res.AssetManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.SurfaceTexture;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.Settings;
import android.transition.AutoTransition;
import android.transition.TransitionManager;
import android.text.Html;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.format.Formatter;
import android.text.style.ForegroundColorSpan;
import android.util.Range;
import android.util.Size;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.KeyEvent;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView; // <<< ADD IMPORT FOR ImageView
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.annotation.RequiresApi;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.cardview.widget.CardView; // Add this
import androidx.core.app.ActivityCompat;
import androidx.constraintlayout.widget.ConstraintLayout;
import androidx.constraintlayout.widget.ConstraintSet;
import androidx.core.content.ContextCompat;
import androidx.core.content.res.ResourcesCompat;
import androidx.documentfile.provider.DocumentFile;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager; // <<< ADD IMPORT FOR FragmentManager
import androidx.fragment.app.FragmentTransaction; // <<< ADD IMPORT FOR FragmentTransaction
import com.google.android.material.card.MaterialCardView;
import com.fadcam.BuildConfig;
import com.fadcam.CameraType;
import com.fadcam.MainActivity;
import com.fadcam.Constants;
import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.RecordingControlIntents;
import com.fadcam.RecordingState;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.Utils;
import com.fadcam.VideoCodec;
import com.fadcam.services.RecordingService;
import com.fadcam.services.TorchService;
import com.fadcam.dualcam.service.DualCameraRecordingService;
import com.fadcam.pro.ProReminderManager;
import com.fadcam.pro.ProReminderNotification;
import com.fadcam.ui.helpers.HomeFragmentHelper;
import com.fadcam.ui.components.ModeSwitcherComponent;
import com.fadcam.utils.DebouncedRunnable;
import com.fadcam.utils.DeviceHelper;
import com.fadcam.utils.ServiceStartPolicy;
import com.fadcam.utils.StorageInfoCache;
import com.fadcam.utils.DisplayLocale;
import com.fadcam.utils.VideoStatsCache;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet; // For combining lists
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Random;
import java.util.Set; // For combining lists
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class HomeFragment extends BaseFragment {

    private static final String TAG = "HomeFragment";
    private static final long UPDATE_CHECK_INTERVAL_MS = 60L * 60L * 1000L;
    private static final long PRO_REMINDER_SETTLE_MS = 1500L;
    private static final long AFTER_PRO_SETTLE_MS = 350L;

    private final Runnable proReminderRunnable = this::maybeShowProReminder;
    private final Runnable afterProRunnable = this::showAfterProIfPending;
    /**
     * The dossier only opens after a recording finishes in this session, so opening the app
     * to start an urgent recording never puts a modal upsell in the way. Reset by process
     * death; design mode bypasses it for previews.
     */
    private boolean proReminderAfterRecording;
    /** A cold start can still be laying out Home when the first check fires; retry briefly. */
    private int proReminderVisibilityRetries;
    /** Plain AlertDialogs are not fragments, so track the one Home may be showing. */
    private AlertDialog visibleAlertDialog;
    private static final int LOCATION_PERMISSION_REQUEST_CODE = 100;
    private static final String ELAPSED_ALIGNMENT_RESULT_KEY = "home_elapsed_alignment_picker";
    private static final String ELAPSED_DISPLAY_RESULT_KEY = "home_elapsed_display_picker";
    private static final String ELAPSED_SIZE_RESULT_KEY = "home_elapsed_size_picker";
    private static final String ELAPSED_FONT_RESULT_KEY = "home_elapsed_font_picker";
    private static final String ELAPSED_FLAG_RESULT_KEY = "home_elapsed_flag_picker";
    private static final String ELAPSED_BACKGROUND_RESULT_KEY = "home_elapsed_background_picker";
    private static final String ELAPSED_CUSTOMIZE_RESULT_KEY = "home_elapsed_customize_picker";
    private static final String STORAGE_INDICATOR_STYLE_RESULT_KEY = "home_storage_indicator_style_picker";
    private static final String STORAGE_CUSTOMIZE_RESULT_KEY = "home_storage_customize_picker";
    private static final String STORAGE_TOTAL_RESULT_KEY = "home_storage_total_picker";
    private static final String TIME_LEFT_COLOR_RESULT_KEY = "home_time_left_color_picker";
    private static final String CLOCK_CUSTOMIZE_RESULT_KEY = "home_clock_customize_picker";
    private static final String CLOCK_DISPLAY_RESULT_KEY = "home_clock_display_picker";
    private static final String CLOCK_COLOR_RESULT_KEY = "home_clock_color_picker";
    private static final String CLOCK_HOUR_FORMAT_RESULT_KEY = "home_clock_hour_format_picker";
    private static final String ELAPSED_ALIGNMENT_CENTER = "center";
    private static final String ELAPSED_ALIGNMENT_START = "start";
    private static final String ELAPSED_DISPLAY_COMPACT_INLINE = "compact_inline";
    private static final String ELAPSED_DISPLAY_DIGITAL = "digital";
    private static final String ELAPSED_SIZE_SMALL = "small";
    private static final String ELAPSED_SIZE_MEDIUM = "medium";
    private static final String ELAPSED_SIZE_LARGE = "large";
    private static final String ELAPSED_FONT_UBUNTU = "ubuntu";
    private static final String ELAPSED_FONT_MONOSPACE = "monospace";
    private static final String ELAPSED_FONT_DOTO = "doto";
    private static final String ELAPSED_FLAG_SHOW = "show";
    private static final String ELAPSED_FLAG_HIDE = "hide";
    private static final String ELAPSED_BACKGROUND_TRANSPARENT = "transparent";
    private static final String ELAPSED_BACKGROUND_BLACK = "black";
    private static final String ELAPSED_BACKGROUND_WHITE = "white";
    private static final String STORAGE_INDICATOR_RING = "ring";
    private static final String STORAGE_INDICATOR_MICRO_PILL = "micro_pill_bar";
    private static final String STORAGE_INDICATOR_VERTICAL_BAR = "vertical_bar";
    private static final String STORAGE_TOTAL_VISIBLE = "visible";
    private static final String STORAGE_TOTAL_HIDDEN = "hidden";
    private static final String CLOCK_HOUR_FORMAT_12 = "12h";
    private static final String CLOCK_HOUR_FORMAT_24 = "24h";

    private HomeFragmentHelper fragmentHelper;

    private static final String[] CLOCK_COLOR_NAMES = {
        "Purple",
        "Blue",
        "Green",
        "Teal",
        "Orange",
        "Red",
        "Dark Grey",
        "App Theme Dark",
        "Amoled Gray",
        "Gold",
        "Pink",
    };
    private static final String[] CLOCK_COLOR_HEX_VALUES = {
        "#673AB7",
        "#2196F3",
        "#4CAF50",
        "#009688",
        "#FF9800",
        "#F44336",
        "#424242",
        "#302745",
        "#CCCCCC",
        "#FFD700",
        "#F06292",
    };
    
    // OPTIMIZATION: Clock color calculation caching (Phase 3)
    private int lastClockBackgroundColor = -1;
    private int cachedClockTextColor = Color.WHITE;
    private long lastClockColorCalcTime = 0;
    private static final long CLOCK_COLOR_CACHE_MS = 1000; // Recalculate every 1 second

    private long recordingStartTime;
    private long recordingPauseStartedAt;
    private long recordingAccumulatedPausedDurationMs;
    private long videoBitrate;

    private double latitude;
    private double longitude;

    private Handler handlerClock = new Handler(android.os.Looper.getMainLooper());
    private Runnable updateInfoRunnable;
    private Runnable updateClockRunnable; // Declare here
    private boolean clockUpdatesRunning;
    private boolean infoUpdatesRunning;
    
    private DebouncedRunnable debouncedStartRecording;
    private DebouncedRunnable debouncedStopRecording;

    // Storage calculation executor for background processing
    private ExecutorService executorService;

    private TextureView textureView;
    private View pausedPreviewOverlay;
    private GridOverlayView gridOverlay;

    private Handler tipHandler = new Handler(android.os.Looper.getMainLooper());
    private int typingIndex = 0;
    private boolean isTypingIn = true;
    private String currentTip = "";

    private TextView tvCameraTitle;
    private TextView tvCameraSubtitle;
    private ImageView ivCameraIcon;
    protected TextView tvEstimateTitle;
    protected TextView tvEstimateSubtitle;
    private ImageView ivEstimateIcon;
    protected TextView tvSpaceTitle;
    protected TextView tvSpaceSubtitle;
    protected com.fadcam.ui.utils.StorageProgressRingView storageProgressRing;
    // inline total will be rendered in tvSpaceTitle using spans
    
    /**
     * Changed from private to protected to allow FadRecHomeFragment to update timer displays.
     */
    protected TextView tvElapsedTitle;
    protected TextView tvElapsedSubtitle;
    protected TextView tvElapsedReadable;
    private com.fadcam.ui.utils.ElapsedCompactAnimatedView viewElapsedCompact;
    protected TextView tvRemainingTitle;
    protected TextView tvRemainingSubtitle;
    private MaterialCardView cardElapsedHero;
    private ConstraintLayout homeRootLayout;
    private ImageView tvElapsedStateIcon;
    private ImageView ivElapsedAccent;
    private LinearLayout layoutElapsedContent;
    private LinearLayout layoutElapsedMetaRow;
    private View rowStorageAvailable;
    private View rowEstimateTime;
    private View rowCamera;
    private boolean cameraRowUiInitialized = false;
    private View layoutCards;
    private View layoutCardRailSection;
    private View leftPanel;
    private View rightPanel;
    private View cardRailTogglePortrait;
    private View cardRailToggleLandscape;
    private ImageView ivCardRailTogglePortrait;
    private ImageView ivCardRailToggleLandscape;
    
    private ImageView btnHamburgerMenu;
    private TextView hamburgerBadgeDot;
    private ImageView ivAppTitle; // App logo in header
    private TextView tvPreviewPlaceholder;
    private TextView tvPreviewHint; // Hint text for long press to enable preview
    
    /**
     * Changed from private to protected to allow FadRecHomeFragment to access in overridden methods.
     */
    protected MaterialButton buttonStartStop;
    protected MaterialButton buttonPauseResume;
    protected Button buttonCamSwitch;
    protected MaterialButton buttonTorchSwitch;
    private TextView torchStatusLabel;
    private TextView mirrorStatusLabel;
    protected MaterialButton buttonMirrorSwitch;
    
    private boolean isPreviewEnabled = true;
    private boolean isPreviewOnlyActive = false;
    private boolean isPreviewOnlyStartPending = false;
    private long lastPreviewOnlyToggleDispatchMs = 0L;
    private static final long PREVIEW_ONLY_TOGGLE_DEBOUNCE_MS = 500L;
    private long previewOnlyStartPendingDeadlineMs = 0L;
    private android.view.ScaleGestureDetector previewScaleGestureDetector;
    private float previewPinchZoomRatio = 1.0f;
    private long previewZoomDispatchMs = 0L;
    private float previewUiScale = 1.0f;
    private float previewUiPanX = 0f;
    private float previewUiPanY = 0f;
    /** True while a pinch-zoom gesture is active; used to suppress tap-to-focus
     *  when the pinch releases and to re-anchor panning between gestures. */
    private boolean previewPinchGestureActive = false;
    private boolean isPanningPreview = false;
    private float previewLastTouchX = 0f;
    private float previewLastTouchY = 0f;
    private boolean previewLongPressTriggered = false;
    private final Handler previewLongPressHandler = new Handler(Looper.getMainLooper());
    private Runnable pendingPreviewLongPressRunnable;
    private final Handler previewOnlyStartHandler = new Handler(Looper.getMainLooper());
    private Runnable pendingPreviewOnlyStartTimeoutRunnable;
    private View containerPreviewZoomHud;
    private TextView textPreviewZoomHud;
    private View containerPreviewZoomMap;
    private View viewPreviewZoomMapViewport;
    private MaterialButton btnPreviewZoomReset;

    private View cardPreview;
    private View btnFullscreenPreview;
    private View btnCaptureShotPreview;
    private View btnQuickMuteAudio;
    private View btnQuickTimer;
    private TextView tvQuickTimerValue;
    private ImageView ivQuickMuteIcon;
    private TextView tvQuickMuteLabel;
    private boolean quickAudioMuted = false;

    // Quick-actions rearrange (hold → drag → release)
    private android.view.ViewGroup quickActionsRow;
    private boolean quickActionsEditMode = false;
    private final java.util.ArrayList<android.animation.ObjectAnimator> quickJiggleAnimators =
            new java.util.ArrayList<>();
    private View quickDragView = null;
    private float quickDragStartRawX = 0f;
    private float quickDragBaseX = 0f;
    private final android.os.Handler quickActionsHandler =
            new android.os.Handler(android.os.Looper.getMainLooper());
    private Runnable quickLongPressRunnable = null;
    // Snap-point markers shown while dragging
    private final java.util.ArrayList<View> quickSnapMarkers = new java.util.ArrayList<>();
    private final java.util.HashMap<View, Integer> quickSlotMap = new java.util.HashMap<>();
    private int quickSlotWidth = 0;
    private float quickSlotStep = 0f; // content width / slot count (equal spacing)
    private int quickSlotCount = 0;
    private int quickHighlightedSlot = -1;
    private View quickActionsScrim = null;
    private final android.graphics.RectF quickScrimWindow = new android.graphics.RectF();
    private boolean isLaunchingPhotoCapture = false;
    private Vibrator vibrator;
    private ImageView ivBubbleBackground; // Rotating bubble shape behind camera icon (legacy, null after layout update)
    private android.view.animation.Animation bubbleRotationAnimation; // Animation instance to preserve state across tab switches

    // ── Preview Avatar (replaces bubble + CCTV icon) ──────────────────────────
    private ImageView ivPreviewAvatar;
    private ImageView ivPreviewEyeOverlay;
    private View zzzHomeBadgeGroup;
    private View tvHomeZ1, tvHomeZ2, tvHomeZ3;
    private ValueAnimator homeBreathingAnimator;
    private ObjectAnimator homeAvatarFloatAnim;  // gentle bob up/down for sleeping avatar
    private final List<ObjectAnimator> homeFloatingZAnims = new ArrayList<>();
    private final Handler homeBlinkHandler = new Handler(Looper.getMainLooper());
    private Runnable homeBlinkRunnable;
    private final Random homeBlinkRandom = new Random();
    private boolean homeAvatarLastEnabled = false;
    /**
     * True while MainActivity's splash overlay owns the avatar view. The Home
     * avatar stays INVISIBLE and its idle animations are suppressed until the
     * overlay lands exactly on top of it.
     */
    private boolean splashTransitionActive = false;
    private final Handler splashHandoffHandler = new Handler(Looper.getMainLooper());
    private Runnable splashHandoffTimeout;

    // ── Header Logo Avatar blink loop ────────────────────────────────────────
    private final Handler headerBlinkHandler = new Handler(Looper.getMainLooper());
    private Runnable headerBlinkRunnable;
    private final Random headerBlinkRandom = new Random();
    /** When true, the next updatePreviewVisibility() call will animate the avatar↔preview crossfade. */
    private boolean animateNextPreviewTransition = false;
    /**
     * True while the iris-close (Preview→Avatar) circular reveal is in flight.
     * During this window, {@link #updatePreviewVisibility()} must NOT touch
     * textureView or flAvatar — the service's "recording stopped" broadcast fires
     * ~50 ms after the animation starts and would otherwise kill it mid-reveal.
     */
    private boolean isPreviewCloseAnimating = false;
    /** True while the Avatar→Preview iris-open animation is playing (~980 ms). Blocks re-entrant
     *  updatePreviewVisibility() calls (e.g. the service's "started" broadcast arriving ~50 ms
     *  later) from resetting textureView alpha or avatar visibility mid-animation. */
    private boolean isPreviewOpenAnimating = false;
    /** True once the iris-open postDelayed fires and we are waiting for the first camera frame
     *  to arrive in onSurfaceTextureUpdated before performing the circular reveal.  This avoids
     *  revealing a blank/black TextureView during the first-start service-init hitch. */
    private volatile boolean pendingIrisOpenReveal = false;
    /**
     * Tracks whether the header logo slide-up animation has already played this
     * process session.  Static so it survives fragment recreation (e.g. switching
     * app modes) but resets on cold-start — exactly the desired UX.
     */
    private static boolean sLogoAnimationPlayed = false;
    /** Slow alpha pulse on the moon/stars ambiance ImageView while avatar is sleeping. */
    private ObjectAnimator ambianceTwinkleAnim = null;
    /** Sun wake-up ambiance ImageView (ic_wake_sun) — shown when avatar wakes before preview opens. */
    private ImageView ivWakeSun;
    // ── End Preview Avatar fields ──────────────────────────────────────────────

    private CardView cardClock;
    private TextView tvClock, tvDateEnglish, tvDateArabic;
    private LinearLayout layoutClockInner;
    private LinearLayout layoutClockContent;
    protected String latestElapsedDisplay = "00:00";

    // FragmentActivity tipres = requireActivity();
    private String[] tips;

    private int currentTipIndex = 0;

    /** Animated value showing video count (label is static in layout) */
    private TextView tvVideoCount;
    /** Animated value showing total recording size (label is static in layout) */
    private TextView tvVideoSize;
    /** Static view showing "/ XX.X GB" total device storage after tvSpaceTitle */
    protected TextView tvSpaceTotal;

    /**
     * Localized storage unit suffix, e.g. {@code " GB"}, {@code " ГБ"}, {@code " غيغابايت"}.
     *
     * <p>The unit is rendered once, after the total, so the row reads "1.13 / 229.08 GB"
     * instead of repeating it. Subclasses that paint the same row use this too, which keeps
     * the unit localized instead of hardcoding "GB".</p>
     */
    protected String unitSuffix = " GB";

    // Track last known good values for stats to prevent 0-value display during scans
    /**
     * Last known video stats for fallback when 0 is detected (race condition)
     */
    private long lastKnownVideoCount = 0;
    private long lastKnownSizeMB = 0;

    /**
     * Last animated stats for smooth transitions
     */
    private int lastAnimatedVideoCount = 0;
    private long lastAnimatedSizeMB = 0;

    // Recording tile controls
    private TextView tileAfToggle;
    private TextView tileExp;
    private TextView tileExpLabel;
    private TextView tileZoomLabel;
    private TextView tileAfStatusIcon;
    private TextView tileZoom;

    // overlay (removed - using PickerBottomSheetFragment instead)
    // private com.fadcam.ui.CompactControlOverlay compactOverlay;

    // local control state
    private boolean aeLocked = false;
    private int currentEvIndex = 0; // exposure compensation index
    private int afMode =
        android.hardware.camera2.CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO;

    private static final int REQUEST_PERMISSIONS = 1;
    // deleted WakeLock field
    // private static final String PREF_FIRST_LAUNCH = "first_launch";

    private RecordingState recordingState = RecordingState.NONE;
    /** Last state applied to the UI via the state-callback broadcast; used to skip duplicate resets. */
    private RecordingState lastAppliedServiceState = null;
    private boolean lastAppliedPreviewOnlyActive = false;

    private BroadcastReceiver broadcastOnRecordingStarted;
    private BroadcastReceiver broadcastOnRecordingResumed;
    private BroadcastReceiver broadcastOnRecordingPaused;
    private BroadcastReceiver broadcastOnRecordingStopped;
    private BroadcastReceiver broadcastOnRecordingStateCallback;
    private BroadcastReceiver broadcastOnPreviewOnlyStarted;
    private BroadcastReceiver broadcastOnPreviewOnlyStopped;
    private BroadcastReceiver segmentCompleteStatsReceiver; // For segment completion to update stats

    // Camera switch broadcast receivers
    private BroadcastReceiver broadcastOnCameraSwitchStarted;
    private BroadcastReceiver broadcastOnCameraSwitchComplete;
    private BroadcastReceiver broadcastOnCameraSwitchFailed;
    private BroadcastReceiver broadcastOnMirrorChanged;
    private BroadcastReceiver broadcastOnZoomChanged;
    private BroadcastReceiver broadcastOnExposureChanged;
    private volatile boolean isCameraSwitchInProgress = false;
    private volatile long lastCameraSwitchCompleteTime = 0; // Debounce duplicate toasts
    private volatile long lastCameraSwitchTime = 0; // Track when switch completed to prevent button disable

    // ── Dual Camera ────────────────────────────────────────────────────
    /** {@code true} while a dual-camera recording session is active. */
    private volatile boolean isDualRecordingActive = false;
    /**
     * Guard flag: set before launching fullscreen preview to prevent
     * {@link #onPause()} from sending a null surface to the service.
     */
    private volatile boolean isLaunchingFullscreen = false;

    /**
     * Guard flag: set when returning from fullscreen to prevent
     * {@link #onSurfaceTextureDestroyed()} from sending null surface
     * during texture recreation. Cleared when new surface is ready.
     */
    private volatile boolean isReturningFromFullscreen = false;
    private BroadcastReceiver broadcastOnDualRecordingStarted;
    private BroadcastReceiver broadcastOnDualRecordingStopped;
    private BroadcastReceiver broadcastOnDualRecordingPaused;
    private BroadcastReceiver broadcastOnDualRecordingResumed;
    private BroadcastReceiver broadcastOnDualCameraError;
    private BroadcastReceiver broadcastOnDualCamerasSwapped;
    private boolean isDualBroadcastsRegistered = false;

    private BroadcastReceiver cameraResourceAvailabilityReceiver;
    private boolean isCameraResourceAvailabilityReceiverRegistered = false;
    private boolean areCameraResourcesAvailable = true; // Default to true
    private boolean hasRequiredRecordingHardware = true;
    private boolean isHardwareSupportToastShown = false;

    // buttonTorchSwitch declaration moved to line 195 (changed to protected)

    private CameraManager cameraManager;
    private String cameraId;
    private boolean isTorchOn = false;
    /** Service-reported: the current PAUSED session keeps the live stream running. */
    private boolean pausedWithLiveView = false;
    /**
     * Hardware torch callback. {@link Constants#PREF_TORCH_STATE} is only a cache:
     * the torch can be turned off by the system tile, another app, or the camera
     * being closed, so the button must follow the device, not a stale preference.
     */
    private CameraManager.TorchCallback homeTorchCallback;
    private boolean homeTorchCallbackRegistered = false;

    private BroadcastReceiver torchReceiver;
    private GpsProviderReceiver gpsProviderReceiver;

    private Surface textureViewSurface; // To hold the Surface from TextureView

    // --- Fields Needed for Stats Update ---
    private SharedPreferencesManager sharedPreferencesManager;
    // Listener for realtime preference updates (camera/resolution/fps)
    private SharedPreferences.OnSharedPreferenceChangeListener prefsListener;
    private BroadcastReceiver recordingCompleteReceiver;
    // Cache last-known available bytes for custom storage (SD card / SAF) when we
    // cannot probe it directly
    private long lastKnownCustomAvailableBytes = -1;
    // private boolean isStatsReceiverRegistered = false; // This seemed to be for
    // the general recordingCompleteReceiver
    private boolean isSegmentCompleteStatsReceiverRegistered = false;

    // important
    private void requestEssentialPermissions() {
        FLog.d(
            TAG,
            "requestEssentialPermissions: Requesting essential permissions"
        );
        List<String> permissions;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // Android 11 and above
            permissions = new ArrayList<>(
                Arrays.asList(
                    Manifest.permission.CAMERA,
                    Manifest.permission.RECORD_AUDIO,
                    Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE
                )
            );

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                permissions.add(Manifest.permission.READ_MEDIA_VIDEO);
                permissions.add(Manifest.permission.POST_NOTIFICATIONS);
            }
        } else {
            // Below Android 11
            permissions = new ArrayList<>(
                Arrays.asList(
                    Manifest.permission.CAMERA,
                    Manifest.permission.RECORD_AUDIO,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE,
                    Manifest.permission.READ_EXTERNAL_STORAGE
                )
            );
        }

        List<String> permissionsToRequest = new ArrayList<>();
        for (String permission : permissions) {
            if (
                ContextCompat.checkSelfPermission(
                    requireContext(),
                    permission
                ) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                FLog.d(
                    TAG,
                    "requestEssentialPermissions: Requesting permission: " +
                    permission
                );
                permissionsToRequest.add(permission);
            }
        }

        if (!permissionsToRequest.isEmpty()) {
            ActivityCompat.requestPermissions(
                requireActivity(),
                permissionsToRequest.toArray(new String[0]),
                REQUEST_PERMISSIONS
            );
        }

        // Request to disable battery optimization
        requestBatteryOptimizationPermission();
    }

    private void requestBatteryOptimizationPermission() {
        android.os.PowerManager powerManager =
            (android.os.PowerManager) requireActivity().getSystemService(
                Context.POWER_SERVICE
            ); // Full path and context adjusted
        String packageName = requireActivity().getPackageName(); // Correct package retrieval

        if (!powerManager.isIgnoringBatteryOptimizations(packageName)) {
            if (!powerManager.isIgnoringBatteryOptimizations(packageName)) {
                Intent intent = new Intent(
                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS
                );
                intent.setData(Uri.parse("package:" + packageName));
                startActivity(intent);
            }
        }
    }

    // deleted acquireWakeLock and releaseWakeLock methods

    private void setupLongPressListener() {
        // Attach long-press to the preview card to preserve original behavior
        cardPreview.setOnLongClickListener(v -> {
            performHapticFeedback();
            // Reuse the extracted handler for toggling preview
            handlePreviewLongPress();
            return true;
        });
    }

    /**
     * Centralized handler for preview long-press actions.
     * This is extracted so it can be invoked from multiple input sources
     * (card long-press, texture long-press via GestureDetector).
     */
    private void handlePreviewLongPress() {
        if (previewUiScale > 1.001f) {
            FLog.d(TAG, "Ignoring long-press toggle while zoom/pan gesture mode is active");
            return;
        }
        // Unified Card Bounce Animation (Down then Up)
        AnimatorSet cardBounceAnim = new AnimatorSet();
        ObjectAnimator scaleDownX = ObjectAnimator.ofFloat(
            cardPreview,
            "scaleX",
            0.97f
        );
        ObjectAnimator scaleDownY = ObjectAnimator.ofFloat(
            cardPreview,
            "scaleY",
            0.97f
        );
        scaleDownX.setDuration(50); // Fast scale down
        scaleDownY.setDuration(50);

        ObjectAnimator scaleUpX = ObjectAnimator.ofFloat(
            cardPreview,
            "scaleX",
            1.0f
        );
        ObjectAnimator scaleUpY = ObjectAnimator.ofFloat(
            cardPreview,
            "scaleY",
            1.0f
        );
        scaleUpX.setDuration(70); // Fast rebound
        scaleUpY.setDuration(70);

        cardBounceAnim.play(scaleDownX).with(scaleDownY); // Play scale down
        cardBounceAnim.play(scaleUpX).with(scaleUpY).after(scaleDownX); // Play scale up immediately after scale down completes

        cardBounceAnim.addListener(
            new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    super.onAnimationEnd(animation);

                    if (handleModeSpecificPreviewLongPress()) {
                        return;
                    }

                    if (!isRecordingOrPaused()) {
                        if (!isAdded() || getContext() == null) {
                            return;
                        }
                        long now = SystemClock.elapsedRealtime();
                        if (now - lastPreviewOnlyToggleDispatchMs < PREVIEW_ONLY_TOGGLE_DEBOUNCE_MS) {
                            FLog.d(TAG, "Ignoring preview-only toggle due to debounce window");
                            return;
                        }
                        lastPreviewOnlyToggleDispatchMs = now;

                        CameraType cameraType = sharedPreferencesManager.getCameraSelection();
                        if (cameraType == null || cameraType.isDual()) {
                            Utils.showQuickToast(getContext(), R.string.preview_dual_not_supported);
                            return;
                        }
                        Intent previewIntent = new Intent(getContext(), RecordingService.class);
                        boolean shouldStopPreviewOnly = isPreviewOnlyActive
                                && textureView != null
                                && textureView.getVisibility() == View.VISIBLE;
                        previewIntent.setAction(shouldStopPreviewOnly
                                ? Constants.INTENT_ACTION_STOP_PREVIEW_ONLY
                                : Constants.INTENT_ACTION_START_PREVIEW_ONLY);
                        if (!shouldStopPreviewOnly) {
                            isPreviewOnlyStartPending = true;
                            previewOnlyStartPendingDeadlineMs = SystemClock.elapsedRealtime() + 1800L;
                            isPreviewEnabled = true;
                            savePreviewState();
                            resetTextureView(); // avoid stale last frame from previous recording session
                            ensureTextureViewSurfaceForPreviewStart();
                            if (textureViewSurface != null && textureViewSurface.isValid()) {
                                previewIntent.putExtra("SURFACE", textureViewSurface);
                                previewIntent.putExtra("SURFACE_WIDTH", textureView.getWidth());
                                previewIntent.putExtra("SURFACE_HEIGHT", textureView.getHeight());
                            }
                            schedulePreviewOnlySurfacePushBurst();
                            schedulePreviewOnlyStartTimeout();
                        } else {
                            clearPreviewOnlyPendingState(true);
                            isPreviewOnlyActive = false;
                            // Turning the preview off has to persist too. This branch used to
                            // return without touching the flag, so the in-memory value stayed
                            // true (set when the preview-only session started) and the next
                            // recording re-enabled the preview while the sidebar, reading the
                            // untouched preference, still showed it as off. Only a restart
                            // reloaded the preference and cleared it.
                            isPreviewEnabled = false;
                            savePreviewState();
                        }
                        ServiceStartPolicy.startRecordingAction(requireContext(), previewIntent);
                        if (!shouldStopPreviewOnly) {
                            schedulePreviewOnlySurfacePushBurst();
                        }
                        animateNextPreviewTransition = true;
                        updatePreviewVisibility();
                        return;
                    }

                    // Core logic: toggle preview, update UI, save state (runs AFTER card bounce)
                    boolean wasEnabled = isPreviewEnabled;
                    isPreviewEnabled = !isPreviewEnabled;
                    animateNextPreviewTransition = true;
                    updatePreviewVisibility(); // Main visual change for enabling/disabling preview
                    savePreviewState();

                    // If we're enabling the preview (it was disabled before), reset the TextureView
                    // to ensure we don't see any stale frames
                    if (!wasEnabled && isPreviewEnabled) {
                        resetTextureView();
                    }

                    // Surface handling logic
                    if (isRecordingOrPaused()) {
                        // Only update service if recording/paused
                        if (
                            isPreviewEnabled &&
                            textureView != null &&
                            textureView.isAvailable() &&
                            textureViewSurface != null
                        ) {
                            FLog.d(
                                TAG,
                                "Preview enabled (post-anim): TextureView available, sending surface to service."
                            );
                            updateServiceWithCurrentSurface(textureViewSurface);
                        } else {
                            FLog.d(
                                TAG,
                                "Preview enabled (post-anim): TextureView not yet available, will send surface on callback."
                            );
                            updateServiceWithCurrentSurface(null);
                        }
                    } else {
                        FLog.d(
                            TAG,
                            "Preview disabled (post-anim): Sending null surface to service."
                        );
                        updateServiceWithCurrentSurface(null);
                    }

                    // Notify sidebar and other listeners about the changed preview state
                    try {
                        Bundle result = new Bundle();
                        result.putBoolean("preview_enabled", isPreviewEnabled);
                        getParentFragmentManager().setFragmentResult(
                            "home_sidebar_result",
                            result
                        );
                    } catch (Exception ignored) {}
                }
            }
        );
        cardBounceAnim.start();
    }

    private void updatePreviewVisibility() {
        if (!isAdded() || textureView == null || tvPreviewPlaceholder == null) {
            FLog.e(
                TAG,
                "updatePreviewVisibility: Fragment not attached or views null"
            );
            return;
        }

        // Keep the grid overlay in sync with the live preview on every call.
        updateGridOverlayVisibility();

        if (usesModeSpecificPreviewBehavior()) {
            updateModeSpecificPreviewVisibility();
            return;
        }

        // During the iris-close (Preview→Avatar) circular reveal (~480ms), ALL updatePreviewVisibility
        // calls must be ignored.  The service's "recording stopped" broadcast fires ~50ms into the
        // animation and would otherwise hide textureView (losing the camera background) and make
        // flAvatar visible immediately — cancelling the reveal mid-flight.
        if (isPreviewCloseAnimating) return;
        if (isPreviewOpenAnimating) return;

        if (isRecording() || isPaused() || isPreviewOnlyActive) {
            if (isPreviewEnabled) {
                // Show preview
                textureView.setVisibility(View.VISIBLE);
                // If animating, keep textureView transparent until the circular reveal plays
                if (animateNextPreviewTransition) textureView.setAlpha(0f);
                tvPreviewPlaceholder.setVisibility(View.GONE);
                setHintVisibilityAnimated(false);
                applyPreviewTransform();

                // Ensure surface is sent to service
                if (
                    textureViewSurface != null &&
                    textureViewSurface.isValid() &&
                    (isRecordingOrPaused() || isPreviewOnlyActive)
                ) {
                    updateServiceWithCurrentSurface(textureViewSurface);
                }
            } else {
                // Hide preview but show hint text (using layered icons with hint)
                textureView.setVisibility(View.INVISIBLE);
                resetPreviewTransform();
                tvPreviewPlaceholder.setVisibility(View.GONE); // Keep hidden
                setHintVisibilityAnimated(true);
                FLog.d(
                    TAG,
                    "Preview disabled but recording - showing hint text"
                );

                // Send null surface to service
                updateServiceWithCurrentSurface(null);
            }
        } else {
            boolean pendingStillFresh = isPreviewOnlyStartPending
                    && SystemClock.elapsedRealtime() < previewOnlyStartPendingDeadlineMs;
            if (isPreviewOnlyStartPending && !pendingStillFresh) {
                isPreviewOnlyStartPending = false;
                previewOnlyStartPendingDeadlineMs = 0L;
            }
            if (pendingStillFresh && isPreviewEnabled) {
                textureView.setVisibility(View.VISIBLE);
                if (animateNextPreviewTransition) textureView.setAlpha(0f);
                tvPreviewPlaceholder.setVisibility(View.GONE);
                if (tvPreviewHint != null) tvPreviewHint.setText(getPreviewEnableHintResId());
                setHintVisibilityAnimated(true);
                schedulePreviewOnlyStartTimeout();
                if (textureViewSurface != null && textureViewSurface.isValid()) {
                    updateServiceWithCurrentSurface(textureViewSurface, textureView.getWidth(), textureView.getHeight());
                }
                updateFullscreenButtonVisibility();
                updateGridOverlayVisibility();
                return;
            }
            // Not recording, keep placeholder and hint hidden (using layered icons only)
            textureView.setVisibility(View.INVISIBLE);
            resetPreviewTransform();
            tvPreviewPlaceholder.setVisibility(View.GONE); // Keep hidden
            if (tvPreviewHint != null) tvPreviewHint.setText(getPreviewEnableHintResId());
            setHintVisibilityAnimated(true);
            // log removed
        }

        // Show/hide the preview avatar container (complement TextureView visibility)
        View flAvatar = getView() != null ? getView().findViewById(R.id.fl_preview_avatar) : null;
        if (flAvatar != null) {
            boolean livePreviewShowing = textureView != null && textureView.getVisibility() == View.VISIBLE;
            if (animateNextPreviewTransition) {
                animateNextPreviewTransition = false;
                boolean avatarCurrentlyVisible = flAvatar.getVisibility() == View.VISIBLE;
                if (livePreviewShowing) {
                    // Ensure avatar is in a fully visible/reset state before wake animation,
                    // even if it was previously hidden (INVISIBLE) by a prior enable cycle.
                    if (!avatarCurrentlyVisible) {
                        flAvatar.setVisibility(View.VISIBLE);
                        flAvatar.setAlpha(1f);
                        flAvatar.setScaleX(1f);
                        flAvatar.setScaleY(1f);
                        flAvatar.setEnabled(true);
                    }
                    // Guard: isPreviewOpenAnimating blocks the service's "started" broadcast
                    // (~50ms later) from calling updatePreviewVisibility() and overwriting
                    // textureView alpha / avatar visibility mid-animation.
                    isPreviewOpenAnimating = true;
                    // Step 1: Wake the avatar (wake-up AVD ~420ms: eyes open + brighten)
                    applyHomeAvatarState(true, true);
                    // Step 2: After wake animation, shrink avatar out + iris-open camera
                    final View capturedAvatar = flAvatar;
                    new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
                        if (!isAdded() || capturedAvatar == null || textureView == null) return;
                        capturedAvatar.animate().cancel();
                        capturedAvatar.animate()
                            .alpha(0f).scaleX(0.72f).scaleY(0.72f)
                            .setDuration(280)
                            .setInterpolator(new android.view.animation.AccelerateInterpolator())
                            .withEndAction(() -> {
                                // Use INVISIBLE (not GONE) so the view retains its layout
                                // dimensions — required for createCircularReveal on the
                                // reverse (Preview→Avatar) path.  Disable to avoid
                                // intercepting touches on the preview beneath it.
                                capturedAvatar.setVisibility(View.INVISIBLE);
                                capturedAvatar.setEnabled(false);
                                capturedAvatar.setAlpha(1f);
                                capturedAvatar.setScaleX(1f);
                                capturedAvatar.setScaleY(1f);
                            }).start();
                        // Iris-open circular reveal on TextureView.
                        // We wait for the first actual camera frame via onSurfaceTextureUpdated
                        // rather than revealing immediately — avoids showing a blank TextureView
                        // during the first-start service-init hitch.
                        pendingIrisOpenReveal = true;
                        // Fallback: if no camera frame arrives within 2.5 s, reveal anyway.
                        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
                            if (pendingIrisOpenReveal && isAdded()) {
                                pendingIrisOpenReveal = false;
                                performIrisOpenReveal();
                            }
                        }, 2500);
                    }, 480);
                } else if (!livePreviewShowing && !avatarCurrentlyVisible) {
                    // Preview → Avatar: mirror of the iris-open animation.
                    //
                    // IMPORTANT: textureView renders ON TOP of fl_preview_avatar in the
                    // FrameLayout (declared after it in XML).  Running createCircularReveal
                    // on fl_preview_avatar would be completely hidden.  Instead, contract
                    // textureView from maxRadius→0 — the camera feed "closes like an iris",
                    // revealing the sleeping avatar underneath.
                    //
                    // Guard: isPreviewCloseAnimating prevents the service's "stopped"
                    // broadcast (~50ms later) from calling updatePreviewVisibility() and
                    // hiding textureView/replacing flAvatar mid-animation.
                    isPreviewCloseAnimating = true;

                    final View capturedFlAvatar = flAvatar;

                    // Show avatar in AWAKE state before fl_preview_avatar becomes visible —
                    // keeps the "awake → asleep" narrative: the avatar wakes for the preview,
                    // then the preview closes and the avatar falls asleep again.
                    stopBubbleRotation();
                    applyHomeAvatarState(true, false); // instant awake (no animation)

                    // Show fl_preview_avatar now (on bottom layer) so avatar is ready
                    capturedFlAvatar.setEnabled(true);
                    capturedFlAvatar.setAlpha(1f);
                    capturedFlAvatar.setScaleX(1f);
                    capturedFlAvatar.setScaleY(1f);
                    capturedFlAvatar.setVisibility(View.VISIBLE);

                    // IMPORTANT: line 809 already set textureView INVISIBLE (the normal "not recording"
                    // path runs before we get here).  Restore it to VISIBLE now so the camera's frozen
                    // last frame is visible for the iris-close animation to contract over.
                    if (textureView != null) {
                        textureView.setVisibility(View.VISIBLE);
                        textureView.setAlpha(1f);
                    }

                    // Contract textureView from maxRadius → 0 (iris-close).
                    if (textureView != null && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.LOLLIPOP) {
                        final int tvW = textureView.getWidth();
                        final int tvH = textureView.getHeight();
                        if (tvW > 0) {
                            final int cx = tvW / 2, cy = tvH / 2;
                            final float maxR = (float) Math.hypot(cx, cy);
                            Animator irisClose = android.view.ViewAnimationUtils.createCircularReveal(
                                    textureView, cx, cy, maxR, 0f);
                            irisClose.setDuration(480);
                            irisClose.setInterpolator(new android.view.animation.AccelerateInterpolator(1.3f));
                            irisClose.addListener(new AnimatorListenerAdapter() {
                                @Override public void onAnimationEnd(Animator a) {
                                    isPreviewCloseAnimating = false;
                                    if (textureView != null) textureView.setVisibility(View.INVISIBLE);
                                    updateGridOverlayVisibility();
                                    if (!isAdded()) return;
                                    // Brief hold so user sees the awake avatar before sleeping.
                                    // ~650ms matches the sun spin-in duration (520ms + small buffer).
                                    final View anchor = ivPreviewAvatar;
                                    if (anchor != null) {
                                        anchor.postDelayed(() -> {
                                            if (isAdded()) applyHomeAvatarState(false, true);
                                        }, 650);
                                    } else {
                                        applyHomeAvatarState(false, true);
                                    }
                                }
                            });
                            irisClose.start();
                        } else {
                            isPreviewCloseAnimating = false;
                            textureView.setVisibility(View.INVISIBLE);
                            updateGridOverlayVisibility();
                        }
                    } else {
                        // Fallback: fade textureView out
                        if (textureView != null) {
                            textureView.animate().alpha(0f).setDuration(340)
                                .withEndAction(() -> {
                                    isPreviewCloseAnimating = false;
                                    textureView.setVisibility(View.INVISIBLE);
                                    textureView.setAlpha(1f);
                                    updateGridOverlayVisibility();
                                    if (isAdded()) applyHomeAvatarState(false, true);
                                }).start();
                        } else {
                            isPreviewCloseAnimating = false;
                        }
                    }
                } else {
                    // Neither animated condition fired (e.g. state is already correct).
                    // Use INVISIBLE (not GONE) so the view keeps its layout dimensions
                    // for a future createCircularReveal on close.
                    if (livePreviewShowing) {
                        flAvatar.setVisibility(View.INVISIBLE);
                        flAvatar.setEnabled(false);
                    } else {
                        flAvatar.setVisibility(View.VISIBLE);
                        flAvatar.setEnabled(true);
                    }
                }
            } else {
                // Non-animated path: same INVISIBLE rule.
                if (livePreviewShowing) {
                    flAvatar.setVisibility(View.INVISIBLE);
                    flAvatar.setEnabled(false);
                } else {
                    flAvatar.setVisibility(View.VISIBLE);
                    flAvatar.setEnabled(true);
                }
            }
        }

        // Show fullscreen button only when preview is active and recording
        updateFullscreenButtonVisibility();
    }

    /**
     * Show/hide the rule-of-thirds grid overlay with a short fade. The grid is
     * visible only when the Grid Lines setting is enabled AND the live preview
     * is currently shown; it disappears (fades out) whenever the preview closes,
     * recording stops, or the avatar returns.
     */
    private void updateGridOverlayVisibility() {
        if (gridOverlay == null) return;
        boolean prefEnabled = false;
        try {
            if (sharedPreferencesManager == null) {
                sharedPreferencesManager = SharedPreferencesManager.getInstance(requireContext());
            }
            prefEnabled = sharedPreferencesManager.isGridLinesEnabled();
        } catch (Exception ignored) {}
        boolean livePreviewShowing =
                textureView != null && textureView.getVisibility() == View.VISIBLE;
        boolean shouldShow = prefEnabled && livePreviewShowing;

        // Cancel any in-flight fade so rapid state changes don't leave stale callbacks.
        gridOverlay.animate().cancel();

        if (shouldShow) {
            if (gridOverlay.getVisibility() != View.VISIBLE) {
                gridOverlay.setAlpha(0f);
                gridOverlay.setVisibility(View.VISIBLE);
            }
            gridOverlay.animate().alpha(1f).setDuration(250).start();
        } else if (gridOverlay.getVisibility() == View.VISIBLE) {
            final View g = gridOverlay;
            g.animate().alpha(0f).setDuration(250)
                .withEndAction(() -> {
                    // Only hide if we actually finished fading out (not re-shown meanwhile).
                    if (g.getAlpha() < 0.01f) {
                        g.setVisibility(View.GONE);
                        g.setAlpha(1f);
                    }
                }).start();
        }
    }

    /**
     * Performs the iris-open circular reveal on textureView.
     * Called from onSurfaceTextureUpdated (first camera frame) or from a timeout fallback,
     * so the reveal only starts when the camera feed is actually available.
     */
    private void performIrisOpenReveal() {
        if (textureView == null || !isAdded()) {
            isPreviewOpenAnimating = false;
            return;
        }
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.LOLLIPOP) {
            int cx = textureView.getWidth() / 2;
            int cy = textureView.getHeight() / 2;
            float maxR = (float) Math.hypot(cx, cy);
            Animator reveal = android.view.ViewAnimationUtils.createCircularReveal(
                    textureView, cx, cy, 0f, maxR);
            reveal.setDuration(500);
            reveal.setInterpolator(new android.view.animation.DecelerateInterpolator(1.5f));
            reveal.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationStart(Animator a) {
                    if (textureView != null) textureView.setAlpha(1f);
                }
                @Override
                public void onAnimationEnd(Animator a) {
                    isPreviewOpenAnimating = false;
                }
            });
            reveal.start();
        } else {
            textureView.animate().alpha(1f).setDuration(450)
                    .withEndAction(() -> isPreviewOpenAnimating = false).start();
        }
    }

    /**
     * Smoothly shows or hides the preview hint text with a fade + scale animation.
     * Replaces bare setVisibility calls so the label appears/disappears in vibe with the
     * preview iris-reveal and avatar transitions.
     *
     * @param show true to fade the hint in, false to fade it out.
     */
    private void setHintVisibilityAnimated(boolean show) {
        if (tvPreviewHint == null) return;
        // Keep the hint above the quick-action icons and clear their space:
        // raise the bottom margin when the icon row is visible.
        updatePreviewHintPosition();
        if (show) {
            if (tvPreviewHint.getVisibility() == View.VISIBLE && tvPreviewHint.getAlpha() >= 0.99f) return;
            tvPreviewHint.animate().cancel();
            tvPreviewHint.setAlpha(0f);
            tvPreviewHint.setScaleX(0.88f);
            tvPreviewHint.setScaleY(0.88f);
            tvPreviewHint.setVisibility(View.VISIBLE);
            tvPreviewHint.animate()
                .alpha(1f).scaleX(1f).scaleY(1f)
                .setDuration(380)
                .setInterpolator(new android.view.animation.DecelerateInterpolator(1.5f))
                .start();
        } else {
            if (tvPreviewHint.getVisibility() != View.VISIBLE) return;
            tvPreviewHint.animate().cancel();
            tvPreviewHint.animate()
                .alpha(0f).scaleX(0.88f).scaleY(0.88f)
                .setDuration(260)
                .setInterpolator(new android.view.animation.AccelerateInterpolator())
                .withEndAction(() -> {
                    if (tvPreviewHint != null) {
                        tvPreviewHint.setVisibility(View.GONE);
                        tvPreviewHint.setAlpha(1f);
                        tvPreviewHint.setScaleX(1f);
                        tvPreviewHint.setScaleY(1f);
                    }
                })
                .start();
        }
    }

    /**
     * Keeps the preview hint above the quick-action icon row: raises it in z-order
     * and lifts its bottom margin so the icon row keeps its own space.
     */
    private void updatePreviewHintPosition() {
        if (tvPreviewHint == null) return;
        try {
            tvPreviewHint.bringToFront();
            boolean quickVisible = btnQuickMuteAudio != null
                    && btnQuickMuteAudio.getVisibility() == View.VISIBLE;

            // Derive the hint's position from the avatar's ACTUAL measured bounds rather than a
            // fixed bottom margin. The avatar is centred in the preview card, so its position
            // shifts with the card's height — and that height changes per locale because a
            // script whose font falls back to a taller line box makes the cards above grow.
            // A hardcoded margin therefore collided with the avatar in Arabic while looking
            // right in English.
            View parent = (View) tvPreviewHint.getParent();
            if (parent == null || ivPreviewAvatar == null || parent.getHeight() == 0) {
                return;
            }

            int[] avatarLoc = new int[2];
            int[] parentLoc = new int[2];
            ivPreviewAvatar.getLocationInWindow(avatarLoc);
            parent.getLocationInWindow(parentLoc);
            int avatarBottomInParent = avatarLoc[1] + ivPreviewAvatar.getHeight() - parentLoc[1];

            int gapPx = dpToPxInt(8);
            int hintHeight = tvPreviewHint.getHeight() > 0
                    ? tvPreviewHint.getHeight()
                    : dpToPxInt(18);
            int desired = parent.getHeight() - avatarBottomInParent - gapPx - hintHeight;

            // Keep the hint inside the card and clear of the quick-action row when it shows.
            int minMargin = dpToPxInt(4);
            int maxMargin = dpToPxInt(quickVisible ? 76 : 48);
            int target = Math.max(minMargin, Math.min(desired, maxMargin));

            android.view.ViewGroup.MarginLayoutParams lp =
                    (android.view.ViewGroup.MarginLayoutParams) tvPreviewHint.getLayoutParams();
            if (lp != null && lp.bottomMargin != target) {
                lp.bottomMargin = target;
                tvPreviewHint.setLayoutParams(lp);
            }
        } catch (Exception e) {
            FLog.w(TAG, "updatePreviewHintPosition failed: " + e.getMessage());
        }
    }

    /**
     * Clears the recording timeline (elapsed anchor + countdown latch) and repaints the
     * quick-action timer badge.
     *
     * <p>Must be reached from BOTH ways the UI can learn that a recording ended:
     * {@link #onRecordingStopped()} (stop broadcast, used by the in-app stop button) and
     * {@link #handleServiceStateUpdate(RecordingState)} with {@code NONE} — the path taken when
     * the app re-syncs with the service (e.g. a stop performed from the shortcut while the app was
     * in the background). Missing the state-callback path left the elapsed anchor set and the
     * countdown badge ticking after the recording had already stopped.
     */
    private void resetRecordingTimeline() {
        quickCountdownSessionActive = false;
        recordingStartTime = 0L;
        recordingPauseStartedAt = 0L;
        recordingAccumulatedPausedDurationMs = 0L;
        latestElapsedDisplay = buildElapsedDisplayText(0L);
        refreshQuickTimerValue();
    }

    private void resetTimers() {
        // Avoid blindly resetting if we are in the middle of an existing recording.
        if (isRecording() || isPaused()) {
            FLog.w(
                TAG,
                "resetTimers: Suppressed reset while recording. recordingStartTime=" + recordingStartTime
            );
            return;
        }
        recordingStartTime = 0L;
        recordingPauseStartedAt = 0L;
        recordingAccumulatedPausedDurationMs = 0L;
        latestElapsedDisplay = buildElapsedDisplayText(0L);
        updateStorageInfo();
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        Log.init(requireContext());

        FLog.d(TAG, "[FragmentLifecycle] onCreate: HomeFragment being created, savedInstanceState=" + (savedInstanceState == null ? "null" : "exists"));

        // Request essential permissions on every launch
        // requestEssentialPermissions(); // <-- Disabled, handled in onboarding only

        sharedPreferencesManager = SharedPreferencesManager.getInstance(
            requireContext()
        );

        // Note: No need to restore recordingStartTime here.
        // Service is the single source of truth and will broadcast it via
        // BROADCAST_ON_RECORDING_STATE_CALLBACK when we call fetchRecordingState() in onResume().

        // Check if it's the first launch
        // boolean isFirstLaunch = sharedPreferences.getBoolean(PREF_FIRST_LAUNCH,
        // true);
        // if (isFirstLaunch) {
        // // Request essential permissions
        // requestEssentialPermissions();
        //
        // // Set first launch to false
        // sharedPreferences.edit().putBoolean(PREF_FIRST_LAUNCH, false).apply();
        // }
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    @Override
    public void onStart() {
        super.onStart();
        FLog.d(TAG, "onStart: HomeFragment");
        // Moved receiver registration here from onResume for consistency
        // and to ensure they are ready before any onResume logic might need them.
        registerBroadcastReceivers(); // Centralized registration

        // Initialize SharedPreferencesManager if null
        if (sharedPreferencesManager == null) {
            sharedPreferencesManager = SharedPreferencesManager.getInstance(
                requireContext()
            );
        }
        // Initialize ExecutorService if null or shutdown
        if (executorService == null || executorService.isShutdown()) {
            executorService = Executors.newSingleThreadExecutor();
        }

        // Register SharedPreferences listener for realtime updates to storage widget
        if (sharedPreferencesManager != null && prefsListener == null) {
            prefsListener = (sharedPreferences, key) -> {
                if (key == null) return;
                switch (key) {
                    case Constants.PREF_CAMERA_SELECTION:
                    case Constants.PREF_VIDEO_RESOLUTION_WIDTH:
                    case Constants.PREF_VIDEO_RESOLUTION_HEIGHT:
                    case Constants.PREF_VIDEO_FRAME_RATE:
                    case Constants.PREF_VIDEO_FRAME_RATE_FRONT:
                    case Constants.PREF_VIDEO_FRAME_RATE_BACK:
                    case Constants.PREF_AUDIO_BITRATE: // audio bitrate changed
                    case "bitrate_mode_custom": // custom bitrate mode toggled
                    case "bitrate_custom_value": // custom bitrate value changed (kbps)
                    case Constants.PREF_VIDEO_BITRATE:
                    case SharedPreferencesManager.PREF_VIDEO_ORIENTATION: // video orientation changed
                        refreshPrefsAndUpdateStorage();
                        break;
                    case SharedPreferencesManager.PREF_MAX_RECORDING_DURATION_OPTION:
                    case SharedPreferencesManager.PREF_MAX_RECORDING_DURATION_CUSTOM_SECONDS:
                        // Max-duration changes (settings or quick action) reflect on
                        // the timer badge immediately — no stale state.
                        refreshQuickTimerValue();
                        break;
                    default:
                        break;
                }
            };
            sharedPreferencesManager.sharedPreferences.registerOnSharedPreferenceChangeListener(
                prefsListener
            );
        }

        // Evaluate hardware capabilities (important for watches with limited hardware).
        hasRequiredRecordingHardware = hasRequiredRecordingHardware();
        areCameraResourcesAvailable = hasRequiredRecordingHardware;
        isHardwareSupportToastShown = false;

        // Fetch initial state and update UI
        fetchRecordingState(); // Get current service state
        updateStats(); // Update file count/size stats
        updateStorageInfo(); // Update available storage info
        updateClock(); // Update clock display
        startUpdatingClock(); // Start periodic clock updates
        startUpdatingInfo(); // Start periodic storage/estimate updates
        showCurrentCameraSelection(); // Show selected camera
        // Restore preview state (use centralized SharedPreferencesManager API)
        isPreviewEnabled = sharedPreferencesManager.isPreviewEnabled();
        updatePreviewVisibility();

        // Only register segment complete stats receiver if fragment is attached
        if (
            isAdded() &&
            !isDetached() &&
            getActivity() != null &&
            !getActivity().isFinishing()
        ) {
            try {
                registerSegmentCompleteStatsReceiver(requireContext());
            } catch (IllegalStateException e) {
                FLog.e(
                    TAG,
                    "Failed to register segment complete stats receiver",
                    e
                );
            }
        } else {
            FLog.d(
                TAG,
                "Skipping segment stats receiver registration - fragment not in valid state"
            );
        }

        // registerBroadcastReceivers -----
        // Camera resource availability registration is now handled in
        // registerBroadcastReceivers()

        // Ensure we have the latest state
        fetchRecordingState();
        updateStartButtonAvailability();
        if (!hasRequiredRecordingHardware) {
            showUnsupportedHardwareMessage();
        }

        // ----- Update Check (Atom feed) -----
        if (
            com.fadcam.SharedPreferencesManager.isAutoUpdateCheckEnabled(
                requireContext()
            ) &&
            DeviceHelper.isInternetAvailable(requireContext())
        ) {
            if (
                getParentFragmentManager().findFragmentByTag(
                    "UpdateAvailableBottomSheet"
                ) ==
                null
            ) {
                ExecutorService updateExecutor =
                    Executors.newSingleThreadExecutor();
                updateExecutor.execute(() -> {
                    try {
                        // Rate-limit: GitHub feeds are re-fetched at most once an hour
                        // (timestamp persisted at each check). Inside the window we still
                        // USE the cached last result so the UI keeps showing updates.
                        long now = System.currentTimeMillis();
                        String currentVersion = getAppVersionForUpdates();
                        com.fadcam.services.UpdateCheckService.UpdateCheckResult result;
                        if (now - sharedPreferencesManager.getLong(
                                Constants.LAST_UPDATE_CHECK_KEY, 0L)
                                < UPDATE_CHECK_INTERVAL_MS) {
                            result = com.fadcam.services.UpdateCheckService.getLastResult();
                            if (result == null) return;
                        } else {
                            result = com.fadcam.services.UpdateCheckService.checkForUpdate(currentVersion);
                        }

                        if (result.errorOccurred) {
                            FLog.w(TAG, "Update check returned error, skipping UI");
                            return;
                        }
                        sharedPreferencesManager.putLong(
                            Constants.LAST_UPDATE_CHECK_KEY, System.currentTimeMillis());

                        // Auto-popup on app open:
                        //  - BETA app (package com.fadcam.beta): show the BETA update
                        //    sheet DIRECTLY so beta testers see urgent releases
                        //    immediately (badge-only was too quiet for them).
                        //  - Stable app: only stable updates pop (existing behavior).
                        //    (On the beta app a newer STABLE still pops if no beta
                        //    is available — e.g. current beta < next stable.)
                        final boolean isBetaApp =
                                com.fadcam.BuildConfig.APPLICATION_ID.endsWith(".beta");
                        FLog.d("UpdateCheck", "Home check: package="
                                + com.fadcam.BuildConfig.APPLICATION_ID
                                + " isBetaApp=" + isBetaApp
                                + " current=" + currentVersion
                                + " stable=" + result.stableVersion + "(" + result.hasStable + ")"
                                + " beta=" + result.betaVersion + "(" + result.hasBeta + ")"
                                + " pro=" + result.proVersion + "(" + result.hasPro + ")");
                        if ((isBetaApp && result.hasBeta) || (!isBetaApp && result.hasStable)) {
                            requireActivity().runOnUiThread(() -> {
                                if (isAdded() && !isDetached()
                                        && getActivity() != null
                                        && !getActivity().isFinishing()) {
                                    try {
                                        if (isBetaApp && result.hasBeta) {
                                            BetaUpdateBottomSheet.newInstance(
                                                    result.betaVersion, result.betaUrl,
                                                    currentVersion
                                            ).show(getParentFragmentManager(),
                                                   "BetaUpdateSheet");
                                        } else {
                                            UpdateAvailableBottomSheet.newInstance(
                                                result.stableVersion, "", result.stableUrl
                                            ).show(getParentFragmentManager(),
                                                   "UpdateAvailableBottomSheet");
                                        }
                                    } catch (IllegalStateException e) {
                                        FLog.e(TAG, "Cannot show update sheet", e);
                                    }
                                }
                            });
                        }

                        // Update hamburger badge — show when update available, hide when not
                        requireActivity().runOnUiThread(() -> updateUpdateBadge(result.hasAnyUpdate()));

                    } catch (Exception e) {
                        FLog.e(TAG, "Update check failed", e);
                    }
                });
            }
        } else {
            FLog.i(
                TAG,
                "Auto update check is disabled or no internet available, not showing update bottom sheet"
            );
            // Hide badge in case it was previously shown
            if (hamburgerBadgeDot != null) {
                hamburgerBadgeDot.setVisibility(View.GONE);
            }
        }
        // ----- Update Check Bottom Sheet End -----
    }

    /**
     * Displays a toast message showing the currently selected camera based on
     * shared preferences
     */
    private void showCurrentCameraSelection() {
        CameraType currentCameraType =
            sharedPreferencesManager.getCameraSelection();
        String currentCameraTypeString = "";
        if (currentCameraType.equals(CameraType.FRONT)) {
            currentCameraTypeString = getString(R.string.front);
        } else if (currentCameraType.equals(CameraType.BACK)) {
            currentCameraTypeString = getString(R.string.back);
        } else if (currentCameraType.equals(CameraType.DUAL_PIP)) {
            currentCameraTypeString = getString(R.string.button_settings_cam_dual);
        }

        // Toast.makeText(getContext(), this.getString(R.string.current_camera) + ": " +
        // currentCameraTypeString.toLowerCase(), Toast.LENGTH_SHORT).show();
    }

    protected void fetchRecordingState() {
        // ── Dual Camera: if service is running, restore dual state ─────
        if (isMyServiceRunning(DualCameraRecordingService.class)) {
            FLog.d(TAG, "fetchRecordingState: DualCameraRecordingService is running");
            isDualRecordingActive = true;
            if (recordingState == RecordingState.NONE) {
                recordingState = RecordingState.IN_PROGRESS;
                // Restore timing from SharedPreferences (same keys as normal recording)
                android.content.SharedPreferences sp = requireContext()
                        .getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE);
                recordingStartTime = sp.getLong(Constants.PREF_RECORDING_START_TIME, 0L);
                recordingPauseStartedAt = sp.getLong(Constants.PREF_RECORDING_PAUSE_STARTED_AT, 0L);
                recordingAccumulatedPausedDurationMs = sp.getLong(
                        Constants.PREF_RECORDING_ACCUMULATED_PAUSED_DURATION, 0L);
                setUIForRecordingActive();
            }
            return;
        } else {
            // Service is not running — clear dual flag if it was set
            if (isDualRecordingActive) {
                FLog.d(TAG, "fetchRecordingState: DualCameraRecordingService not running, clearing dual flag");
                isDualRecordingActive = false;
            }
        }

        Intent startIntent = new Intent(getActivity(), RecordingService.class);
        startIntent.setAction(Constants.BROADCAST_ON_RECORDING_STATE_REQUEST);
        requireActivity().startService(startIntent);
    }

    private void onRecordingStarted(boolean toast) {
        FLog.d(TAG, "📍 onRecordingStarted(toast=" + toast + ") - Timer managed by service in SharedPreferences");
        // Note: Timer value (recordingStartTime) is managed by RecordingService
        // Fragment reads it from SharedPreferences when calculating elapsed time
        // This method only updates UI state

        recordingState = RecordingState.IN_PROGRESS;
        // Recording is running: any paused state carried over from before is stale.
        // Without this the paused overlay and the pausedWithLiveView flag survived a
        // resume, so the overlay stayed on screen while the file was recording.
        pausedWithLiveView = false;
        hidePausedOverlay();
        latestElapsedDisplay = buildElapsedDisplayText(0L);
        recordingPauseStartedAt = 0L;
        recordingAccumulatedPausedDurationMs = 0L;
        setUIForRecordingActive();
        if (tvElapsedTitle != null) {
            renderElapsedDisplay(latestElapsedDisplay, false);
        }
        if (toast) Utils.showQuickToast(
            requireContext(),
            R.string.video_recording_started
        );
        // WakeLock moved to service
        
        // OPTIMIZATION: Disable debug logging during recording to save CPU/battery
        Log.setRecordingActive(true);
        
        updateStats(); // Update stats when recording starts

        // Always start the info update timer to keep elapsed time current
        startUpdatingInfo();

        // Respect user's preview preference; only flag animation for preview transitions
        animateNextPreviewTransition = true;
        updatePreviewVisibility();

        // When recording starts, ensure we have a valid surface
        if (textureView != null) {
            // If TextureView has a valid SurfaceTexture, create a Surface from it
            if (
                textureView.isAvailable() &&
                textureView.getSurfaceTexture() != null
            ) {
                // Release any existing surface to avoid leaks
                if (textureViewSurface != null) {
                    textureViewSurface.release();
                }

                // Create a new Surface from the SurfaceTexture
                textureViewSurface = new Surface(
                    textureView.getSurfaceTexture()
                );
                FLog.d(
                    TAG,
                    "onRecordingStarted: Created new surface from available TextureView"
                );

                // Send the surface to the service
                updateServiceWithCurrentSurface(textureViewSurface);
            } else {
                // If no SurfaceTexture is available, reset the TextureView to trigger creation
                FLog.d(
                    TAG,
                    "onRecordingStarted: TextureView not available, forcing a reset"
                );
                resetTextureView();

                // Add a delayed retry to create and send the surface
                handlerClock.postDelayed(
                    () -> {
                        if (textureView.getSurfaceTexture() != null) {
                            textureViewSurface = new Surface(
                                textureView.getSurfaceTexture()
                            );
                            updateServiceWithCurrentSurface(textureViewSurface);
                            FLog.d(
                                TAG,
                                "onRecordingStarted: Created surface after delay"
                            );
                        }
                    },
                    100
                );
            }
        }
    }

    private void onRecordingResumed() {
        recordingState = RecordingState.IN_PROGRESS;
        hidePausedOverlay();

        buttonPauseResume.setIcon(
            AppCompatResources.getDrawable(
                requireContext(),
                R.drawable.pause_rounded
            )
        );
        buttonPauseResume.setEnabled(true);

        applyButtonTransition(buttonStartStop, getString(R.string.button_stop),
                AppCompatResources.getDrawable(requireContext(), R.drawable.stop_rounded), () -> {
            buttonStartStop.setBackgroundResource(R.drawable.control_button_bg_red);;
            buttonStartStop.setEnabled(true);
        });
        updateStartStopButtonForFoldedState();

        // Re-enable camera switch button (may have been disabled during WAITING_FOR_CAMERA)
        if (buttonCamSwitch != null) {
            buttonCamSwitch.setEnabled(true);
            buttonCamSwitch.setAlpha(1.0f);
        }

        // Re-enable torch button (may have been disabled during WAITING_FOR_CAMERA)
        if (buttonTorchSwitch != null) {
            buttonTorchSwitch.setEnabled(true);
            buttonTorchSwitch.setAlpha(1.0f);
        }

        // Restore preview visibility — respect the user's saved preference.
        // Do NOT force-enable: if the user explicitly disabled preview before pausing,
        // it should remain disabled after resuming.
        updatePreviewVisibility();

        startUpdatingInfo();
        updateStorageInfo();
    }

    private void onRecordingPaused(boolean liveViewActive) {
        // Remember the service's decision so tab switches / re-renders use the same
        // rule instead of guessing "paused means frozen preview".
        pausedWithLiveView = liveViewActive;
        recordingState = RecordingState.PAUSED;

        buttonPauseResume.setIcon(
            AppCompatResources.getDrawable(requireContext(), R.drawable.play_button_rounded)
        );
        buttonPauseResume.setEnabled(true);

        // Keep camera switch button ENABLED for live switching even when paused
        // Don't disable it here

        applyButtonTransition(buttonStartStop, getString(R.string.button_stop),
                AppCompatResources.getDrawable(requireContext(), R.drawable.stop_rounded), () -> {
            buttonStartStop.setBackgroundResource(R.drawable.control_button_bg_red);;
        });
        updateStartStopButtonForFoldedState();
        updateStorageInfo();
        updateElapsedHeroAppearance();
        
        if (liveViewActive) {
            // The camera/encoder are still running for the live stream, so keep
            // showing the live preview instead of the paused overlay.
            hidePausedOverlay();
        } else {
            // Real pause: the preview is frozen/stale. Hide it behind the overlay.
            showPausedOverlay();
        }
    }

    private void showPausedOverlay() {
        if (pausedPreviewOverlay == null || textureView == null) {
            FLog.w(TAG, "showPausedOverlay: view null, overlay=" + (pausedPreviewOverlay == null) + " texture=" + (textureView == null));
            return;
        }
        pausedPreviewOverlay.animate().cancel();
        textureView.animate().cancel();
        textureView.setAlpha(0f);
        pausedPreviewOverlay.setAlpha(0f);
        pausedPreviewOverlay.setVisibility(View.VISIBLE);
        pausedPreviewOverlay.animate().alpha(1f).setDuration(300).start();
    }

    private void hidePausedOverlay() {
        if (pausedPreviewOverlay == null || textureView == null) {
            FLog.w(TAG, "hidePausedOverlay: view null, overlay=" + (pausedPreviewOverlay == null) + " texture=" + (textureView == null));
            return;
        }
        // log removed
        pausedPreviewOverlay.animate().cancel();
        textureView.animate().cancel();
        pausedPreviewOverlay.setAlpha(1f);
        pausedPreviewOverlay.animate().alpha(0f).setDuration(200).withEndAction(() -> {
            if (pausedPreviewOverlay != null) {
                pausedPreviewOverlay.setVisibility(View.GONE);
                // log removed
            }
        }).start();
        textureView.setAlpha(1f);
    }

    // --- Receiver for MediaRecorder Stopped signal ---
    /**
     * Called when the BROADCAST_ON_RECORDING_STOPPED is received,
     * indicating the MediaRecorder engine has stopped and hardware resources
     * are likely released or being released immediately by the service.
     * This method resets the UI to the IDLE state.
     */
    private void onRecordingStopped() {
        pausedWithLiveView = false;
        // log removed

        // OPTIMIZATION: Re-enable debug logging now that recording has stopped
        Log.setRecordingActive(false);

        // Clear dual recording flag
        isDualRecordingActive = false;

        // First update the recording state
        recordingState = RecordingState.NONE;
        // Reset timer (service will have cleared its value too)
        resetRecordingTimeline();
        // log removed

        // Release wake lock if it was acquired
        // WakeLock moved to service

        // Reset all buttons to idle state
        try {
            resetUIButtonsToIdleState();

            // Handle visual elements for preview and timers
            // If preview was showing during recording, animate the iris-close transition
            // (camera feed contracts like an iris, revealing the sleeping avatar).
            if (isPreviewEnabled && textureView != null
                    && textureView.getVisibility() == View.VISIBLE) {
                pendingIrisOpenReveal = false; // cancel any pending iris-open
                isPreviewOpenAnimating = false; // ensure open guard doesn't block the close anim
                animateNextPreviewTransition = true;
            }
            updatePreviewVisibility(); // Triggers iris-close or direct hide
            stopUpdatingInfo(); // Stop updating storage info
            updateStorageInfo(); // Update UI to hide labels per preference (recording is now stopped)

            FLog.d(
                TAG,
                "onRecordingStopped: UI reset to IDLE state. Background processing may continue."
            );
        } catch (Exception e) {
            FLog.e(TAG, "Error in onRecordingStopped", e);
        }

        // Check if the service is actually running
        if (!isMyServiceRunning(RecordingService.class)) {
            FLog.d(
                TAG,
                "RecordingService is not running, force setting recordingState to NONE"
            );
            recordingState = RecordingState.NONE;
            updateStartButtonAvailability();
        }

        // Refresh stats: invalidate cache + update Room DB with new video,
        // then update UI so the Home card shows the correct count/size.
        VideoStatsCache.invalidateStats(sharedPreferencesManager);
        com.fadcam.data.VideoIndexRepository.getInstance(requireContext()).invalidateIndex();
        updateStats(); // Will query Room DB (fast) then background delta scan updates it
        if (BuildConfig.ENABLE_PRO_REMINDER) {
            proReminderAfterRecording = true;
            scheduleProReminderCheck(2000L);
        }
    }

    // Inside HomeFragment.java

    /**
     * Safely resets the main control buttons (Start, Pause, CamSwitch, Torch)
     * and related UI elements (like preview) to their default IDLE state.
     * This means recording is stopped and the user can initiate a new one.
     * Should only be called when the fragment is attached and view is available.
     * 
     * Note: Changed from private to protected to allow FadRecHomeFragment to override
     * with screen recording-specific behavior.
     */
    protected void resetUIButtonsToIdleState() {
        // log removed
        if (!isAdded() || getContext() == null || getView() == null) {
            FLog.w(
                TAG,
                "resetUIButtonsToIdleState: Fragment/context unavailable"
            );
            return;
        }
        try {
            String themeName =
                sharedPreferencesManager.sharedPreferences.getString(
                    com.fadcam.Constants.PREF_APP_THEME,
                    Constants.DEFAULT_APP_THEME
                );
            boolean isAmoledLocal =
                "AMOLED".equalsIgnoreCase(themeName) ||
                "Amoled".equalsIgnoreCase(themeName) ||
                "Faded Night".equalsIgnoreCase(themeName);
            if (buttonStartStop != null) {
                applyButtonTransition(buttonStartStop, getString(R.string.button_start),
                        AppCompatResources.getDrawable(getContext(), R.drawable.play_button_rounded), () -> {
                    // Always use green color for start button regardless of theme
                    buttonStartStop.setBackgroundResource(R.drawable.control_button_bg_green);
                    // Force enable the button when resetting to idle state, regardless of any debouncing
                    buttonStartStop.setEnabled(true);
                    buttonStartStop.setAlpha(1.0f);
                });
                updateStartStopButtonForFoldedState();
                // log removed
            }
            if (buttonPauseResume != null) {
                // Cancel any fade-in animation first: animateControlButton() fades
                // alpha to 1.0, which would otherwise override the disabled 0.5
                // alpha below and leave the button looking ENABLED while idle.
                buttonPauseResume.animate().cancel();
                buttonPauseResume.setEnabled(false);
                buttonPauseResume.setAlpha(0.5f);
                buttonPauseResume.setIcon(
                    AppCompatResources.getDrawable(
                        getContext(),
                        R.drawable.pause_rounded
                    )
                );
            }
            if (buttonCamSwitch != null) {
                buttonCamSwitch.setEnabled(true);
                animateControlButtonScale(buttonCamSwitch, true, null);
                buttonCamSwitch.setAlpha(1f);
            }
            if (buttonTorchSwitch != null) {
                buttonTorchSwitch.setEnabled(true);
                buttonTorchSwitch.setAlpha(1f);
            }
            updateStartButtonAvailability();
            FLog.d(
                TAG,
                "resetUIButtonsToIdleState: All UI elements reset to idle state"
            );
            hidePausedOverlay();
        } catch (Exception e) {
            FLog.e(TAG, "Error in resetUIButtonsToIdleState", e);
        }
    }

    /**
     * Updates the start button state based on camera resource availability.
     * 
     * Note: Changed from private to protected to allow FadRecHomeFragment to override
     * with screen recording-specific behavior.
     */
    protected void updateStartButtonAvailability() {
        if (!isAdded() || buttonStartStop == null) {
            return;
        }

        // Only update if we're in a state where the start button would normally be
        // enabled
        if (recordingState == RecordingState.NONE) {
            boolean shouldEnable = areCameraResourcesAvailable && hasRequiredRecordingHardware;
            buttonStartStop.setEnabled(shouldEnable);
            buttonStartStop.setAlpha(shouldEnable ? 1.0f : 0.5f);

            // Always maintain green color even when disabled
            buttonStartStop.setBackgroundResource(R.drawable.control_button_bg_green);;

            if (!shouldEnable) {
                FLog.d(
                    TAG,
                    "Start button disabled due to camera resources/hardware availability"
                );
            } else {
            }
        }
    }

    private boolean hasRequiredRecordingHardware() {
        if (!isAdded() || getContext() == null) {
            return true;
        }
        try {
            PackageManager pm = requireContext().getPackageManager();
            boolean hasCamera =
                pm.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) ||
                pm.hasSystemFeature(PackageManager.FEATURE_CAMERA);
            boolean hasMic = pm.hasSystemFeature(PackageManager.FEATURE_MICROPHONE);
            return hasCamera && hasMic;
        } catch (Exception e) {
            FLog.w(
                TAG,
                "Unable to check required recording hardware: " + e.getMessage()
            );
            return true;
        }
    }

    private boolean ensureRecordingHardwareSupported() {
        if (!hasRequiredRecordingHardware) {
            showUnsupportedHardwareMessage();
            updateStartButtonAvailability();
            return false;
        }
        return true;
    }

    private void showUnsupportedHardwareMessage() {
        if (!isAdded() || getContext() == null || isHardwareSupportToastShown) {
            return;
        }
        isHardwareSupportToastShown = true;
        Toast.makeText(
            requireContext(),
            getString(R.string.watch_recording_hardware_not_supported),
            Toast.LENGTH_LONG
        ).show();
    }

    /**
     * Helper for resetUIButtonsToIdleState to check flash without throwing checked
     * exception
     */
    private String getCameraWithFlashQuietly() {
        // Ensure cameraManager is initialized (e.g., in onViewCreated or onAttach)
        if (cameraManager == null) {
            try {
                cameraManager =
                    (CameraManager) requireContext().getSystemService(
                        Context.CAMERA_SERVICE
                    );
            } catch (Exception e) {
                FLog.e(
                    TAG,
                    "Failed to get CameraManager in getCameraWithFlashQuietly",
                    e
                );
                return null;
            }
        }
        if (cameraManager == null) return null; // Check again if getSystemService failed

        try {
            // Assuming getCameraWithFlash is defined elsewhere and throws
            // CameraAccessException
            return getCameraWithFlash();
        } catch (CameraAccessException e) {
            FLog.w(
                TAG,
                "CameraAccessException checking flash quietly: " +
                e.getMessage()
            ); // Changed to warning
            return null;
        } catch (Exception e) {
            FLog.e(TAG, "Unexpected error checking flash quietly", e);
            return null;
        }
    }

    @Override
    public void onStop() {
        super.onStop();
        removeProReminderCallbacks();
        // unregisterStatsReceiver(); // Unregister receiver when fragment stops

        FLog.d(TAG, "HomeFragment stopped");

        // Reset dedup state so the first callback after next resume always applies.
        lastAppliedServiceState = null;
        lastAppliedPreviewOnlyActive = false;

        // Do NOT tear the receivers down while our own camera capture screen is on top.
        // PhotoCaptureActivity starts over this fragment and reports back with
        // ACTION_RECORDING_COMPLETE; unregistering here meant the result broadcast had no
        // listener, so the home card's file count and used size stayed stale until the
        // user changed tabs or restarted the app.
        if (!com.fadcam.ui.CaptureFlow.inProgress) {
            unregisterBroadcastReceivers();
        }

        // Unregister SharedPreferences listener if present
        if (sharedPreferencesManager != null && prefsListener != null) {
            try {
                sharedPreferencesManager.sharedPreferences.unregisterOnSharedPreferenceChangeListener(
                    prefsListener
                );
            } catch (Exception ignored) {}
            prefsListener = null;
        }

        // Surface update is handled properly at line ~2828 via updateServiceWithCurrentSurface()
        // which correctly routes to RecordingService or DualCameraRecordingService
        // and includes the IS_FULLSCREEN_TRANSITION flag when needed

        unregisterCameraResourceAvailabilityReceiver();

        stopUpdatingInfo();
    }

    // --- `onResume()` Method (Simplified - focuses on fetch state) ---
    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    @Override
    public void onResume() {
        super.onResume();
        FLog.d(TAG, "[FragmentLifecycle] onResume: Fragment resuming, isAdded=" + isAdded() + ", isVisible=" + isVisible() + ", isHidden=" + isHidden());
        if (!isAdded() || getContext() == null || getActivity() == null) {
            FLog.e(TAG, "[FragmentLifecycle] onResume: Not attached!");
            return;
        }
        
        // With hide/show navigation, onResume is called for ALL fragments when app returns
        // from background. Only perform heavy ops if this fragment is actually visible.
        if (isHidden()) {
            FLog.d(TAG, "onResume: Fragment is hidden, skipping heavy operations");
            return;
        }
        
        performResumeOperations();
    }

    /**
     * Shared logic for resuming fragment operations.
     * Called from both onResume (when visible) and onHiddenChanged(false).
     */
    private void performResumeOperations() {
        if (sharedPreferencesManager == null) {
            sharedPreferencesManager = SharedPreferencesManager.getInstance(
                requireContext()
            );
        }
        if (fragmentHelper != null) {
            fragmentHelper.syncModeSwitcherToCurrentPreference();
        }
        // Always clear stale "starting preview" pending state when Home becomes visible.
        // Service callback is the source of truth and will re-assert active preview state.
        clearPreviewOnlyPendingState(true);

        registerBroadcastReceivers(); // Centralized registration
        
        // Resume update handlers when fragment returns to foreground
        resumeUpdateHandlers();

        // Refresh header logo style in case user changed it in settings
        applyHeaderLogoStyle();

        // Note: No need to restore recordingStartTime from SharedPreferences.
        // We'll fetch state from service which will broadcast the correct start time.
        FLog.d(TAG, "onResume: Fetching recording state from service (source of truth)...");
        fetchRecordingState(); // Service will broadcast state + start time via callback

        // Re-load preview state from SharedPreferences to ensure consistency
        isPreviewEnabled = sharedPreferencesManager.isPreviewEnabled();
        syncPreviewZoomStateFromPrefs(false);
        FLog.d(
            TAG,
            "onResume: Loaded isPreviewEnabled state = " + isPreviewEnabled
        );

        // Note: recordingStartTime already restored earlier (before fetchRecordingState)
        // to prevent reset when onRecordingStarted is called

        // Update the preview visibility based on current state
        updatePreviewVisibility();

        // Critical: When resuming, send the appropriate surface to the service
        // This ensures preview shows correctly after app is minimized/restored
        if (isPreviewEnabled && (isRecordingOrPaused() || isPreviewOnlyActive || isPreviewOnlyStartPending)) {
            // Attempt to recover surface if it was lost
            if (textureViewSurface == null || !textureViewSurface.isValid()) {
                FLog.d(TAG, "onResume: Surface null/invalid, attempting recovery via resetTextureView");
                resetTextureView();
            }
            if (textureViewSurface != null && textureViewSurface.isValid()) {
                FLog.d(TAG, "onResume: Preview enabled, sending valid surface to service");
                updateServiceWithCurrentSurface(textureViewSurface);
                if (isPreviewOnlyStartPending) {
                    schedulePreviewOnlySurfacePushBurst();
                    schedulePreviewOnlyStartTimeout();
                }
            } else {
                FLog.d(TAG, "onResume: Surface still unavailable after reset — onSurfaceTextureAvailable will handle it");
                if (isPreviewOnlyStartPending && !isPreviewOnlyActive) {
                    schedulePreviewOnlyStartTimeout();
                }
            }
        } else if (!isPreviewEnabled || (!isRecordingOrPaused() && !isPreviewOnlyActive)) {
            // If preview is disabled or not recording, send null surface
            FLog.d(
                TAG,
                "onResume: Preview disabled or not recording, sending null surface"
            );
            updateServiceWithCurrentSurface(null);
        }

        FLog.d(TAG, "onResume: Triggering stats update.");
        // Always invalidate cache on resume so we query Room DB for fresh data.
        // This ensures stats reflect any changes made in Records tab or after recording.
        VideoStatsCache.invalidateStats(sharedPreferencesManager);
        updateStats();

        // Same for the storage card: the StatFs read is cached for 30s and nothing
        // refreshed the card while the tab was hidden, so a delete made in Records or
        // Trash could leave the old free-space/time-left values on screen indefinitely.
        StorageInfoCache.clearCache();
        updateStorageInfo();
        ensureHomeTorchCallback();
        reconcileTorchStateWithHardware();
        updateMirrorButtonVisibilityAndState(false); // instant on resume
        if (isRecordingOrPaused() || isPreviewOnlyActive) {
            pushFrontMirrorToService(sharedPreferencesManager.isFrontVideoMirrorEnabled());
        }

        // Start bubble rotation animation when visible (battery optimization)
        startBubbleRotation();
        isLaunchingPhotoCapture = false;

        // The Pro reminder waits for the screen to settle, then re-checks every safe guard.
        // The after-Pro confirmation is one-shot; this also covers process death while the
        // Pro screen was open. Ownership builds compile this flag false and schedule nothing.
        if (BuildConfig.ENABLE_PRO_REMINDER) {
            proReminderVisibilityRetries = 0;
            scheduleAfterProCheck(AFTER_PRO_SETTLE_MS);
            scheduleProReminderCheck(PRO_REMINDER_SETTLE_MS);
        }
    }

    private void scheduleProReminderCheck(long delayMs) {
        View root = getView();
        if (root == null) return;
        root.removeCallbacks(proReminderRunnable);
        root.postDelayed(proReminderRunnable, delayMs);
    }

    private void scheduleAfterProCheck(long delayMs) {
        View root = getView();
        if (root == null) return;
        root.removeCallbacks(afterProRunnable);
        root.postDelayed(afterProRunnable, delayMs);
    }

    private void removeProReminderCallbacks() {
        View root = getView();
        if (root == null) return;
        root.removeCallbacks(proReminderRunnable);
        root.removeCallbacks(afterProRunnable);
    }

    /**
     * Shows the weekly Pro prompt only on a settled, focused Home screen. Never during a
     * recording/preview, never over a sheet/dialog, never from a shortcut or background start.
     */
    private void maybeShowProReminder() {
        if (!BuildConfig.ENABLE_PRO_REMINDER || !ProReminderManager.isSupported()) return;
        if (!isAdded() || getContext() == null || getActivity() == null) return;
        if (isHidden() || !isResumed()) return;
        if (!isVisible()) {
            // The fragment can be resumed a frame or two before its view is actually shown
            // on a slow cold start. Retry briefly instead of dropping this visit entirely.
            if (proReminderVisibilityRetries++ < 6) {
                scheduleProReminderCheck(500L);
            }
            return;
        }
        proReminderVisibilityRetries = 0;
        if (recordingState != RecordingState.NONE
                || isPreviewOnlyActive || isPreviewOnlyStartPending
                || isLaunchingPhotoCapture) return;
        if (isScreenRecordingActive()) return;
        if (getActivity().isFinishing() || getActivity().isDestroyed()) return;
        if (!getActivity().hasWindowFocus()) return;
        if (getParentFragmentManager().isStateSaved()) return;
        if (isProReminderDialogShowing() || hasVisibleDialogOrSheet()) return;

        if (ProReminderManager.isAfterProPending(requireContext())) {
            showAfterProIfPending();
            return;
        }

        // Both touchpoints are mandatory. If the alarm was late/missed, or the app opened
        // first, post the notification now and only then raise the dossier. shouldPostNotification
        // covers both the first cycle (3 days + one recording) and the 7-day alarm cycles, and
        // it also respects the notification permission/channel state.
        if (ProReminderManager.shouldPostNotification(requireContext())) {
            if (ProReminderNotification.post(requireContext())) {
                ProReminderManager.markNotificationPosted(requireContext());
            }
        }

        // The tray notification is asynchronous, but the card is modal. Only raise it at a
        // natural boundary - right after a recording finishes. If the user does not record,
        // fall back to the first Home visit after day six of the cycle.
        if (!proReminderAfterRecording) {
            long fallbackAt = ProReminderManager.getCardFallbackAt(requireContext());
            if (fallbackAt <= 0L || System.currentTimeMillis() < fallbackAt) {
                return;
            }
        }

        int copyIndex = ProReminderManager.claimPresentation(requireContext());
        if (copyIndex < 0) return;
        // Do not cancel the tray notification here: both touchpoints are required in a cycle.
        try {
            ProReminderDialogFragment.newInstance(copyIndex)
                    .show(getParentFragmentManager(), ProReminderDialogFragment.TAG);
        } catch (IllegalStateException e) {
            ProReminderManager.releaseClaim(requireContext());
        }
    }

    private void showAfterProIfPending() {
        if (!BuildConfig.ENABLE_PRO_REMINDER || !ProReminderManager.isSupported()) return;
        if (!isAdded() || getContext() == null || getActivity() == null) return;
        if (isHidden() || !isResumed() || !isVisible()) return;
        if (isScreenRecordingActive()) return;
        if (recordingState != RecordingState.NONE
                || isPreviewOnlyActive || isPreviewOnlyStartPending
                || isLaunchingPhotoCapture) return;
        if (getParentFragmentManager().isStateSaved()) return;
        if (isAfterProDialogShowing() || hasVisibleDialogOrSheet()) return;
        if (!ProReminderManager.isAfterProPending(requireContext())) return;
        try {
            // Do not stack a fresh reminder behind the confirmation in the same Home visit.
            View root = getView();
            if (root != null) root.removeCallbacks(proReminderRunnable);
            new ProReminderAfterDialogFragment()
                    .show(getParentFragmentManager(), ProReminderAfterDialogFragment.TAG);
        } catch (IllegalStateException ignored) {
        }
    }

    private boolean isAfterProDialogShowing() {
        try {
            Fragment fragment = getParentFragmentManager()
                    .findFragmentByTag(ProReminderAfterDialogFragment.TAG);
            return fragment instanceof DialogFragment && fragment.isAdded();
        } catch (Exception e) {
            return false;
        }
    }

    private boolean isScreenRecordingActive() {
        try {
            return SharedPreferencesManager.getInstance(requireContext())
                    .isScreenRecordingInProgress();
        } catch (Exception e) {
            return false;
        }
    }

    private boolean isProReminderDialogShowing() {
        try {
            Fragment fragment = getParentFragmentManager()
                    .findFragmentByTag(ProReminderDialogFragment.TAG);
            return fragment instanceof DialogFragment && fragment.isAdded();
        } catch (Exception e) {
            return false;
        }
    }

    /** Shows a plain AlertDialog and remembers it for the safe-screen guard. */
    private void showTrackedDialog(AlertDialog dialog) {
        if (dialog == null) return;
        visibleAlertDialog = dialog;
        dialog.setOnDismissListener(d -> {
            if (visibleAlertDialog == d) visibleAlertDialog = null;
        });
        dialog.show();
    }

    private boolean hasVisibleDialogOrSheet() {
        try {
            if (visibleAlertDialog != null && visibleAlertDialog.isShowing()) return true;
            if (hasVisibleDialogOrSheet(getParentFragmentManager().getFragments())) return true;
            if (hasVisibleDialogOrSheet(getChildFragmentManager().getFragments())) return true;
            if (getActivity() != null) {
                View overlay = getActivity().findViewById(R.id.overlay_fragment_container);
                if (overlay != null && overlay.getVisibility() == View.VISIBLE) return true;
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    private boolean hasVisibleDialogOrSheet(List<Fragment> fragments) {
        if (fragments == null) return false;
        for (Fragment fragment : fragments) {
            if (fragment instanceof DialogFragment && fragment.isAdded()
                    && !fragment.isHidden()) {
                return true;
            }
        }
        return false;
    }

    private void dismissProReminderDialog() {
        try {
            Fragment fragment = getParentFragmentManager()
                    .findFragmentByTag(ProReminderDialogFragment.TAG);
            if (fragment instanceof DialogFragment) {
                ((DialogFragment) fragment).dismissAllowingStateLoss();
            }
        } catch (Exception ignored) {
        }
    }

    private void clearPreviewOnlyPendingState(boolean resetHintText) {
        isPreviewOnlyStartPending = false;
        previewOnlyStartPendingDeadlineMs = 0L;
        if (pendingPreviewOnlyStartTimeoutRunnable != null) {
            previewOnlyStartHandler.removeCallbacks(pendingPreviewOnlyStartTimeoutRunnable);
        }
        if (resetHintText && tvPreviewHint != null && !isRecordingOrPaused() && !isPreviewOnlyActive) {
            tvPreviewHint.setText(getPreviewEnableHintResId());
            setHintVisibilityAnimated(true);
        }
    }

    // Inside HomeFragment.java

    // --- Receiver Field Declarations (Should already exist near top of
    // HomeFragment) ---
    // private BroadcastReceiver broadcastOnRecordingStarted;
    // private BroadcastReceiver broadcastOnRecordingResumed;
    // private BroadcastReceiver broadcastOnRecordingPaused;
    // private BroadcastReceiver broadcastOnRecordingStopped; // Handles UI idle
    // reset now
    // private BroadcastReceiver broadcastOnRecordingStateCallback; // Handles
    // initial sync
    // private BroadcastReceiver recordingCompleteReceiver; // Handles stats update
    // after processing
    // private BroadcastReceiver torchReceiver;

    // --- Registration Flags (Optional but recommended for robust unregistering)
    // ---
    private boolean isStateReceiversRegistered = false;
    private boolean isCompletionReceiverRegistered = false; // Renamed from isStatsReceiverRegistered
    private boolean isTorchReceiverRegistered = false;
    private boolean isRecordingFailedReceiverRegistered = false; // Guard for double registration
    // Receiver for recording failure broadcasts
    private android.content.BroadcastReceiver recordingFailedReceiver;

    // --- MAIN Registration Method ---
    /**
     * Centralized method to register all necessary BroadcastReceivers for this
     * fragment.
     * Ensures initialization and calls individual registration helpers.
     * Should be called from onResume or onStart.
     */
    @SuppressLint("UnspecifiedRegisterReceiverFlag") // Suppress only if targeting older SDKs AND necessary
    protected void registerBroadcastReceivers() {
        Context context = requireContext();
        if (context == null) {
            FLog.e(
                TAG,
                "registerBroadcastReceivers: Context is null, cannot register."
            );
            return;
        }
        // OPTIMIZATION: Removed generic initialization log (not needed during recording)

        // Initialize if they are null (first time or after unregistration)
        initializeRecordingStateReceivers(); // Initializes all state-related receivers
        initializeRecordingCompleteReceiver();
        initializeTorchReceiver();
        initializeSegmentCompleteStatsReceiver();

        initializeCameraResourceAvailabilityReceiver();

        // Register them
        // method(registerBroadcastReceivers_update_isStateReceiversRegistered_flag_logic)-----
        // registerRecordingStateReceivers now returns a boolean indicating success
        isStateReceiversRegistered = registerRecordingStateReceivers(context);
        // method(registerBroadcastReceivers_update_isStateReceiversRegistered_flag_logic)-----

        // Always register. This used to be API 33+ only, which meant Android 7 to 12
        // (including the Android 11 test device) never received ACTION_RECORDING_COMPLETE.
        // The home card's file count and used-space values then stayed stale until the
        // tab was re-entered or the app restarted.
        registerRecordingCompleteReceiver(context);
        registerTorchReceiver(context);
        registerSegmentCompleteStatsReceiver(context); // Register the new one
        // Register recording failed receiver
        registerRecordingFailedReceiver(context);
        
        // Register camera switch receivers
        registerCameraSwitchReceivers(context);

        // Register dual camera broadcast receivers
        registerDualCameraBroadcastReceivers();

        // -----
        registerCameraResourceAvailabilityReceiver();

        // method(registerBroadcastReceivers_update_isStateReceiversRegistered_flag_logic)-----
        // isStateReceiversRegistered = true; // Assuming
        // registerRecordingStateReceivers sets this -> Moved up and tied to actual
        // success
        // method(registerBroadcastReceivers_update_isStateReceiversRegistered_flag_logic)-----
        // isCompletionReceiverRegistered is managed by
        // registerRecordingCompleteReceiver
        // isTorchReceiverRegistered is managed by registerTorchReceiver
        // OPTIMIZATION: Removed generic completion log (reduced from 2x/sec to 0 during recording)
        //     TAG,
        //     "All HomeFragment broadcast receivers registration attempt finished."
        // );
    }

    private void registerRecordingFailedReceiver(Context context) {
        // Guard: Don't register twice
        if (isRecordingFailedReceiverRegistered) {
            FLog.d(TAG, "Recording failed receiver already registered, skipping.");
            return;
        }
        
        if (context == null) {
            FLog.e(TAG, "Context is null, cannot register recording failed receiver");
            return;
        }
        
        if (recordingFailedReceiver == null) {
            recordingFailedReceiver = new android.content.BroadcastReceiver() {
                @Override
                public void onReceive(Context c, Intent intent) {
                    if (intent == null || !isAdded()) return;
                    if (
                        Constants.ACTION_RECORDING_FAILED.equals(
                            intent.getAction()
                        )
                    ) {
                        String errorMessage = intent.getStringExtra(
                            Constants.EXTRA_ERROR_MESSAGE
                        );
                        String stackTrace = intent.getStringExtra(
                            Constants.EXTRA_STACK_TRACE
                        );
                        String encoderDiagnostics = intent.getStringExtra(
                            Constants.EXTRA_ENCODER_DIAGNOSTICS
                        );
                        showRecordingFailedDialog(errorMessage, stackTrace, encoderDiagnostics);
                    }
                }
            };
        }
        
        try {
            IntentFilter filter = new IntentFilter(
                Constants.ACTION_RECORDING_FAILED
            );
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(
                    recordingFailedReceiver,
                    filter,
                    Context.RECEIVER_NOT_EXPORTED
                );
            } else {
                ContextCompat.registerReceiver(context, recordingFailedReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED);
            }
            isRecordingFailedReceiverRegistered = true;
            FLog.d(TAG, "Recording failed receiver registered.");
        } catch (IllegalArgumentException e) {
            FLog.w(TAG, "Error registering recording failed receiver: " + e.getMessage());
            isRecordingFailedReceiverRegistered = false;
        }
    }

    private void showRecordingFailedDialog(
        String errorMessage,
        String stackTrace,
        String encoderDiagnostics
    ) {
        if (getContext() == null || !isAdded()) return;

        String fullErrorMessage =
            "FadCam could not start recording.\n\nPlease copy this error and report it on GitHub or Discord.\n\n" +
            "-----------------------------------\n" +
            "Error Message:\n" +
            (errorMessage != null ? errorMessage : "No message") +
            "\n\n" +
            "Device Info:\n" +
            "MANUFACTURER: " +
            Build.MANUFACTURER +
            "\n" +
            "MODEL: " +
            Build.MODEL +
            "\n" +
            "ANDROID: " +
            Build.VERSION.RELEASE +
            " (API " +
            Build.VERSION.SDK_INT +
            ")\n" +
            (encoderDiagnostics != null && !encoderDiagnostics.trim().isEmpty()
                ? "\nEncoder Diagnostics:\n" + encoderDiagnostics + "\n"
                : "") +
            "\nStack Trace:\n" +
            (stackTrace != null ? stackTrace : "No stack trace") +
            "\n-----------------------------------";

        AlertDialog failureDialog =
            new com.google.android.material.dialog.MaterialAlertDialogBuilder(
                requireContext()
            )
            .setTitle(getString(R.string.home_recording_failed_title))
            .setMessage(fullErrorMessage)
            .setPositiveButton("OK", (dialog, which) -> dialog.dismiss())
            .setNeutralButton("Copy Error", (dialog, which) -> {
                android.content.ClipboardManager clipboard =
                    (android.content.ClipboardManager) requireContext().getSystemService(
                        Context.CLIPBOARD_SERVICE
                    );
                android.content.ClipData clip =
                    android.content.ClipData.newPlainText(
                        "FadCam Error",
                        fullErrorMessage
                    );
                clipboard.setPrimaryClip(clip);
                android.widget.Toast.makeText(
                    getContext(),
                    getString(R.string.home_error_copied),
                    android.widget.Toast.LENGTH_SHORT
                ).show();
            })
            .create();
        showTrackedDialog(failureDialog);
    }

    // --- Initialization Helper Methods ---

    /** Initializes the BroadcastReceiver instances for recording state changes */
    private void initializeRecordingStateReceivers() {
        // Initialize Receiver for START action
        if (broadcastOnRecordingStarted == null) {
            broadcastOnRecordingStarted = new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent i) {
                    if (!isAdded() || i == null) return;

                    // Get timestamp from the service with current time as fallback
                    applyRecordingTimelineFromIntent(i);

                    // Perform non-UI actions previously in onRecordingStarted(true)
                    // WakeLock moved to service
                    setVideoBitrate();

                    // Call the main UI state updater
                    handleServiceStateUpdate(RecordingState.IN_PROGRESS);

                    // Note: start vibration is fired by the RecordingService itself
                    // (works for widgets/tiles/shortcuts too) — not here, to avoid
                    // a double vibration.
                }
            };
            FLog.d(
                TAG,
                "Initialized broadcastOnRecordingStarted receiver (New Handler)"
            );
        }
        // Initialize Receiver for RESUME action
        if (broadcastOnRecordingResumed == null) {
            broadcastOnRecordingResumed = new BroadcastReceiver() {
                @Override
                public void onReceive(Context c, Intent i) {
                    if (isAdded()) {
                        applyRecordingTimelineFromIntent(i);
                        onRecordingResumed();
                    }
                }
            };
            FLog.d(TAG, "Initialized broadcastOnRecordingResumed receiver");
        }
        // Initialize Receiver for PAUSE action
        if (broadcastOnRecordingPaused == null) {
            broadcastOnRecordingPaused = new BroadcastReceiver() {
                @Override
                public void onReceive(Context c, Intent i) {
                    if (isAdded()) {
                        applyRecordingTimelineFromIntent(i);
                        onRecordingPaused(i.getBooleanExtra(
                                Constants.INTENT_EXTRA_RECORDING_LIVE_VIEW_ACTIVE, false));
                    }
                }
            };
            FLog.d(TAG, "Initialized broadcastOnRecordingPaused receiver");
        }
        // Initialize Receiver for STOPPED action (triggers UI Idle)
        if (broadcastOnRecordingStopped == null) {
            broadcastOnRecordingStopped = new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent i) {
                    if (isAdded()) onRecordingStopped();
                }
            };
            FLog.d(TAG, "Initialized broadcastOnRecordingStopped receiver");
        }
        // Initialize Receiver for SERVICE STATE CALLBACK
        if (broadcastOnRecordingStateCallback == null) {
            broadcastOnRecordingStateCallback = new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent i) {
                    if (!isAdded() || i == null) return;
                    // Get the state reported by the service
                    RecordingState serviceState = com.fadcam.Utils.getSerializableExtraCompat(
                            i, Constants.INTENT_EXTRA_RECORDING_STATE, RecordingState.class);
                    isPreviewOnlyActive = i.getBooleanExtra(
                        Constants.EXTRA_PREVIEW_ONLY_ACTIVE,
                        false
                    );
                    FLog.i(
                        TAG,
                        "Received Service State Callback: " + serviceState + ", previewOnly=" + isPreviewOnlyActive
                    );
                    if (serviceState == null) serviceState =
                        RecordingState.NONE; // Default to NONE

                    long callbackStartTime = i.getLongExtra(
                        Constants.INTENT_EXTRA_RECORDING_START_TIME,
                        0L
                    );

                    // Deduplicate: skip redundant UI resets when the same NONE state arrives
                    // multiple times in quick succession (e.g. 3x onResume startup queries).
                    boolean previewOnlyChanged = (isPreviewOnlyActive != lastAppliedPreviewOnlyActive);
                    boolean stateChanged = (serviceState != lastAppliedServiceState);
                    boolean startTimeChanged = (callbackStartTime > 0L && callbackStartTime != recordingStartTime);
                    if (!stateChanged && !previewOnlyChanged && !startTimeChanged) {
                        return;
                    }
                    lastAppliedServiceState = serviceState;
                    lastAppliedPreviewOnlyActive = isPreviewOnlyActive;

                    applyRecordingTimelineFromIntent(i);

                    // *** CALL the handler method ***
                    handleServiceStateUpdate(serviceState);
                    updatePreviewVisibility();
                }
            };
            FLog.d(
                TAG,
                "Initialized broadcastOnRecordingStateCallback receiver"
            );
        }
        if (broadcastOnPreviewOnlyStarted == null) {
            broadcastOnPreviewOnlyStarted = new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent i) {
                    isPreviewOnlyStartPending = false;
                    previewOnlyStartPendingDeadlineMs = 0L;
                    if (pendingPreviewOnlyStartTimeoutRunnable != null) {
                        previewOnlyStartHandler.removeCallbacks(pendingPreviewOnlyStartTimeoutRunnable);
                    }
                    isPreviewOnlyActive = true;
                    isPreviewEnabled = true;
                    updatePreviewVisibility();
                    resetTextureView();
                    if (textureViewSurface != null && textureViewSurface.isValid()) {
                        updateServiceWithCurrentSurface(textureViewSurface);
                        if (textureView != null) {
                            textureView.postDelayed(() -> {
                                if (textureViewSurface != null && textureViewSurface.isValid()) {
                                    updateServiceWithCurrentSurface(textureViewSurface);
                                }
                            }, 120L);
                        }
                    }
                }
            };
        }
        if (broadcastOnPreviewOnlyStopped == null) {
            broadcastOnPreviewOnlyStopped = new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent i) {
                    isPreviewOnlyStartPending = false;
                    previewOnlyStartPendingDeadlineMs = 0L;
                    if (pendingPreviewOnlyStartTimeoutRunnable != null) {
                        previewOnlyStartHandler.removeCallbacks(pendingPreviewOnlyStartTimeoutRunnable);
                    }
                    isPreviewOnlyActive = false;
                    updatePreviewVisibility();
                    updateServiceWithCurrentSurface(null);
                    updateMainSwipeGestureGate(false);
                }
            };
        }
    }

    private void applyRecordingTimelineFromIntent(@Nullable Intent intent) {
        if (intent == null) {
            return;
        }
        long startTime = intent.getLongExtra(
            Constants.INTENT_EXTRA_RECORDING_START_TIME,
            0L
        );
        long pauseStartedAt = intent.getLongExtra(
            Constants.INTENT_EXTRA_RECORDING_PAUSE_STARTED_AT,
            0L
        );
        long accumulatedPausedDuration = intent.getLongExtra(
            Constants.INTENT_EXTRA_RECORDING_ACCUMULATED_PAUSED_DURATION,
            0L
        );
        if (startTime > 0L) {
            recordingStartTime = startTime;
        }
        recordingPauseStartedAt = pauseStartedAt;
        recordingAccumulatedPausedDurationMs = Math.max(0L, accumulatedPausedDuration);
    }

    // ── Dual Camera Broadcast Receivers ────────────────────────────────

    /**
     * Initialises broadcast receivers for dual-camera recording events.
     * These mirror the pattern used by single-camera receivers.
     */
    private void initializeDualCameraBroadcastReceivers() {
        if (broadcastOnDualRecordingStarted == null) {
            broadcastOnDualRecordingStarted = new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent i) {
                    if (!isAdded()) return;
                    FLog.d(TAG, "✅ DUAL_RECORDING_STARTED received");
                    isDualRecordingActive = true;
                    recordingState = RecordingState.IN_PROGRESS;
                    applyRecordingTimelineFromIntent(i);
                    setUIForRecordingActive();
                    if (getContext() != null) {
                        Utils.showQuickToast(requireContext(), R.string.dual_recording_started);
                    }
                    // Start vibration is fired by DualCameraRecordingService.
                }
            };
        }
        if (broadcastOnDualRecordingStopped == null) {
            broadcastOnDualRecordingStopped = new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent i) {
                    if (!isAdded()) return;
                    FLog.d(TAG, "⏹️ DUAL_RECORDING_STOPPED received");
                    isDualRecordingActive = false;
                    onRecordingStopped();
                    if (getContext() != null) {
                        Utils.showQuickToast(requireContext(), R.string.dual_recording_stopped);
                    }
                }
            };
        }
        if (broadcastOnDualRecordingPaused == null) {
            broadcastOnDualRecordingPaused = new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent i) {
                    if (!isAdded()) return;
                    FLog.d(TAG, "⏸️ DUAL_RECORDING_PAUSED received");
                    applyRecordingTimelineFromIntent(i);
                    onRecordingPaused(false);
                }
            };
        }
        if (broadcastOnDualRecordingResumed == null) {
            broadcastOnDualRecordingResumed = new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent i) {
                    if (!isAdded()) return;
                    FLog.d(TAG, "▶️ DUAL_RECORDING_RESUMED received");
                    applyRecordingTimelineFromIntent(i);
                    onRecordingResumed();
                }
            };
        }
        if (broadcastOnDualCameraError == null) {
            broadcastOnDualCameraError = new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent i) {
                    if (!isAdded()) return;
                    String reason = i != null ? i.getStringExtra("error_reason") : "Unknown error";
                    FLog.e(TAG, "❌ DUAL_CAMERA_ERROR: " + reason);
                    isDualRecordingActive = false;
                    onRecordingStopped();
                    if (getContext() != null) {
                        Toast.makeText(getContext(),
                                getString(R.string.dual_camera_error, reason),
                                Toast.LENGTH_LONG).show();
                    }
                }
            };
        }
        if (broadcastOnDualCamerasSwapped == null) {
            broadcastOnDualCamerasSwapped = new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent i) {
                    if (!isAdded()) return;
                    FLog.d(TAG, "🔄 DUAL_CAMERAS_SWAPPED received");
                    if (getContext() != null) {
                        Utils.showQuickToast(requireContext(), R.string.dual_cameras_swapped);
                    }
                }
            };
        }
        FLog.d(TAG, "Initialized dual camera broadcast receivers");
    }

    /**
     * Registers dual-camera broadcast receivers with the application context.
     */
    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private void registerDualCameraBroadcastReceivers() {
        if (isDualBroadcastsRegistered) return;
        Context ctx = getContext();
        if (ctx == null) return;

        initializeDualCameraBroadcastReceivers();

        String[] actions = {
            Constants.BROADCAST_ON_DUAL_RECORDING_STARTED,
            Constants.BROADCAST_ON_DUAL_RECORDING_STOPPED,
            Constants.BROADCAST_ON_DUAL_RECORDING_PAUSED,
            Constants.BROADCAST_ON_DUAL_RECORDING_RESUMED,
            Constants.BROADCAST_ON_DUAL_CAMERA_ERROR,
            Constants.BROADCAST_ON_DUAL_CAMERAS_SWAPPED
        };
        BroadcastReceiver[] receivers = {
            broadcastOnDualRecordingStarted,
            broadcastOnDualRecordingStopped,
            broadcastOnDualRecordingPaused,
            broadcastOnDualRecordingResumed,
            broadcastOnDualCameraError,
            broadcastOnDualCamerasSwapped
        };

        for (int idx = 0; idx < actions.length; idx++) {
            IntentFilter filter = new IntentFilter(actions[idx]);
            androidx.core.content.ContextCompat.registerReceiver(
                    ctx,
                    receivers[idx],
                    filter,
                    androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED
            );
        }
        isDualBroadcastsRegistered = true;
        FLog.d(TAG, "Dual camera broadcast receivers registered");
    }

    /**
     * Unregisters dual-camera broadcast receivers.
     */
    private void unregisterDualCameraBroadcastReceivers() {
        if (!isDualBroadcastsRegistered) return;
        Context ctx = getContext();
        if (ctx == null) return;

        BroadcastReceiver[] receivers = {
            broadcastOnDualRecordingStarted,
            broadcastOnDualRecordingStopped,
            broadcastOnDualRecordingPaused,
            broadcastOnDualRecordingResumed,
            broadcastOnDualCameraError,
            broadcastOnDualCamerasSwapped
        };
        for (BroadcastReceiver r : receivers) {
            if (r != null) {
                try { ctx.unregisterReceiver(r); } catch (IllegalArgumentException ignored) {}
            }
        }
        isDualBroadcastsRegistered = false;
        FLog.d(TAG, "Dual camera broadcast receivers unregistered");
    }

    /**
     * **Definition:** Updates the HomeFragment UI based on the definitive state
     * reported by the RecordingService's state callback.
     *
     * @param reportedState The RecordingState received from the service.
     */
    private void handleServiceStateUpdate(RecordingState reportedState) {
        if (!isAdded()) {
            // Check if fragment is attached
            FLog.w(
                TAG,
                "handleServiceStateUpdate: Fragment not attached, ignoring state update: " +
                reportedState
            );
            return;
        }

        // Update the local recording state variable
        RecordingState previousState = recordingState;
        recordingState = reportedState;

        // Update UI elements based on the state
        switch (reportedState) {
            case IN_PROGRESS:
                // On a fresh recording start (not re-delivering the same state), respect user's preview
                // preference and flag the transition for the avatar → preview animation.
                if (previousState != RecordingState.IN_PROGRESS) {
                    // Only set animation flag; respect user's saved preview preference
                    animateNextPreviewTransition = true;
                }
                setUIForRecordingActive(); // Call helper to set Stop/Pause buttons etc.
                break;
            case PAUSED:
                setUIForRecordingPaused(); // Call helper to set Stop/Resume buttons etc.
                break;
            case WAITING_FOR_CAMERA:
                // Camera was taken by another app, recording continues with black frames
                // Show UI similar to paused but indicate camera is being recaptured
                setUIForWaitingForCamera();
                break;
            case NONE:
            default:
                // Service state is NONE. Recording is stopped.
                // UI *should* be idle unless background processing is happening
                // for a *previous* video. Reset UI directly here as this confirms
                // the *current* recording attempt is definitely stopped.
                if (!isPreviewOnlyActive) {
                    isPreviewOnlyStartPending = false;
                    previewOnlyStartPendingDeadlineMs = 0L;
                    if (pendingPreviewOnlyStartTimeoutRunnable != null) {
                        previewOnlyStartHandler.removeCallbacks(pendingPreviewOnlyStartTimeoutRunnable);
                    }
                }
                resetUIButtonsToIdleState();
                // The service is the source of truth: when it reports NONE the timeline must be
                // cleared here too. A recording stopped from the shortcut while the app was in the
                // background never delivers the stop broadcast, so this is the only place the UI
                // learns about it — without this the elapsed anchor stayed set and the countdown
                // badge kept ticking after the recording had ended.
                if (previousState != RecordingState.NONE) {
                    resetRecordingTimeline();
                    Log.setRecordingActive(false);
                }
                break;
        }
    }

    /** Helper to set UI elements for the ACTIVE recording state */
    private void setUIForRecordingActive() {
        if (!isAdded() || getContext() == null) return;
        try {
            // Ensure interaction buttons reflect recording
            applyButtonTransition(buttonStartStop, getString(R.string.button_stop),
                    AppCompatResources.getDrawable(requireContext(), R.drawable.stop_rounded), () -> {
                buttonStartStop.setEnabled(true); // Enable STOP
                buttonStartStop.setBackgroundResource(R.drawable.control_button_bg_red);;
            });

            buttonPauseResume.setEnabled(true); // Enable PAUSE
            buttonPauseResume.setIcon(
                AppCompatResources.getDrawable(
                    requireContext(),
                    R.drawable.pause_rounded
                )
            );
            buttonPauseResume.setAlpha(1.0f); // Make fully visible when enabled
            buttonPauseResume.setBackgroundResource(R.drawable.control_button_bg_orange);;

            // Keep button enabled ALWAYS during recording (for live camera switching)
            // Even if state updates happen right after a switch, keep it enabled
            if (buttonCamSwitch != null) {
                buttonCamSwitch.setEnabled(true);
            }
            if (buttonTorchSwitch != null) {
                boolean hasFlash = getCameraWithFlashQuietly() != null;
                buttonTorchSwitch.setEnabled(hasFlash);
                buttonTorchSwitch.setAlpha(hasFlash ? 1.0f : 0.5f);
            }

            // Manage preview and timers
            updatePreviewVisibility();
            startUpdatingInfo();
            updateStorageInfo();
        } catch (Exception e) {
            FLog.e(TAG, "Error setting UI for Active state", e);
        }
    }

    /** Helper to set UI elements for the PAUSED recording state */
    private void setUIForRecordingPaused() {
        if (!isAdded() || getContext() == null) return;
        try {
            // Set buttons for Paused state (Stop ON, Resume(Play) ON, Switch OFF, Torch
            // OFF)
            applyButtonTransition(buttonStartStop, getString(R.string.button_stop),
                    AppCompatResources.getDrawable(requireContext(), R.drawable.stop_rounded), () -> {
                buttonStartStop.setEnabled(true); // Enable STOP
                buttonStartStop.setBackgroundResource(R.drawable.control_button_bg_red);;
            });

            buttonPauseResume.setEnabled(true); // Enable RESUME
            buttonPauseResume.setIcon(
                AppCompatResources.getDrawable(
                    requireContext(),
                    R.drawable.play_button_rounded
                )
            ); // Show
            // Play
            // icon for
            // RESUME
            buttonPauseResume.setAlpha(1.0f); // Make fully visible when enabled
            buttonPauseResume.setBackgroundResource(R.drawable.control_button_bg_orange);;

            // Keep button enabled ALWAYS during recording (for live camera switching)
            // Even during pause, allow camera switch to resume recording
            if (buttonCamSwitch != null) {
                buttonCamSwitch.setEnabled(true);
            }
            if (buttonTorchSwitch != null) {
                boolean hasFlash = getCameraWithFlashQuietly() != null;
                buttonTorchSwitch.setEnabled(hasFlash);
                buttonTorchSwitch.setAlpha(hasFlash ? 1.0f : 0.5f);
            }

            // Manage preview and timers
            updatePreviewVisibility();
            stopUpdatingInfo(); // Show placeholder/last frame, stop timers
            updateStorageInfo();
            updateElapsedHeroAppearance();
        } catch (Exception e) {
            FLog.e(TAG, "Error setting UI for Paused state", e);
        }
    }

    /**
     * Helper to set UI elements for the WAITING_FOR_CAMERA state.
     * This state occurs when another app has taken the camera during recording.
     * Recording continues with black frames while attempting to recapture camera.
     */
    private void setUIForWaitingForCamera() {
        if (!isAdded() || getContext() == null) return;
        try {
            // Similar to PAUSED state but indicates camera is being recaptured
            applyButtonTransition(buttonStartStop, getString(R.string.button_stop),
                    AppCompatResources.getDrawable(requireContext(), R.drawable.stop_rounded), () -> {
                buttonStartStop.setEnabled(true); // Enable STOP (user can still stop recording)
                buttonStartStop.setBackgroundResource(R.drawable.control_button_bg_red);;
            });

            // Disable pause button during camera interruption (doesn't make sense)
            buttonPauseResume.setEnabled(false);
            buttonPauseResume.setAlpha(0.5f);
            buttonPauseResume.setIcon(
                AppCompatResources.getDrawable(
                    requireContext(),
                    R.drawable.pause_rounded
                )
            );

            // Disable camera switch (camera not available)
            if (buttonCamSwitch != null) {
                buttonCamSwitch.setEnabled(false);
                buttonCamSwitch.setAlpha(0.5f);
            }
            // Disable torch (camera not available)
            if (buttonTorchSwitch != null) {
                buttonTorchSwitch.setEnabled(false);
                buttonTorchSwitch.setAlpha(0.5f);
            }

            // Keep updating timer since recording is still ongoing (black frames)
            updatePreviewVisibility();
            // Keep timer running - recording is still in progress
            if (updateInfoRunnable == null) {
                startUpdatingInfo();
            }
        } catch (Exception e) {
            FLog.e(TAG, "Error setting UI for WaitingForCamera state", e);
        }
    }

    /** Initializes the BroadcastReceiver for ACTION_RECORDING_COMPLETE */
    private void initializeRecordingCompleteReceiver() {
        if (recordingCompleteReceiver == null) {
            recordingCompleteReceiver = new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    if (
                        !isAdded() ||
                        intent == null ||
                        intent.getAction() == null
                    ) return;
                    if (
                        Constants.ACTION_RECORDING_COMPLETE.equals(
                            intent.getAction()
                        )
                    ) {
                        FLog.i(
                            TAG,
                            "<<< Received ACTION_RECORDING_COMPLETE (Processing Finished) >>>"
                        );
                        if (getView() == null) {
                            FLog.w(TAG, "Completion: View null, skip stats UI");
                            return;
                        }

                        // Invalidate caches when new video is recorded.
                        // The index must be invalidated too: updateStats() reads the Room
                        // index first, and without this the count and size still reflect the
                        // pre-capture snapshot, so the widget only caught up after a tab
                        // change or restart.
                        VideoStatsCache.invalidateStats(
                            sharedPreferencesManager
                        );
                        try {
                            com.fadcam.data.VideoIndexRepository
                                    .getInstance(requireContext()).invalidateIndex();
                        } catch (Exception e) {
                            FLog.w(TAG, "Completion: invalidateIndex failed", e);
                        }
                        com.fadcam.utils.VideoSessionCache.invalidateOnNextAccess();
                        FLog.d(
                            TAG,
                            "Invalidated video caches after recording completion"
                        );

                        try {
                            updateStats();
                            // log removed
                        } catch (Exception e) {
                            FLog.e(TAG, "Completion: Err update stats", e);
                        }
                    }
                }
            };
            FLog.d(TAG, "Initialized recordingCompleteReceiver");
        }
    }

    /** Initializes the BroadcastReceiver for Torch State Changes */
    private void initializeTorchReceiver() {
        if (torchReceiver == null) {
            torchReceiver = new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    if (
                        !isAdded() ||
                        getActivity() == null ||
                        intent == null ||
                        intent.getAction() == null
                    ) return;
                    if (
                        Constants.BROADCAST_ON_TORCH_STATE_CHANGED.equals(
                            intent.getAction()
                        )
                    ) {
                        isTorchOn = intent.getBooleanExtra(
                            Constants.INTENT_EXTRA_TORCH_STATE,
                            false
                        );
                        FLog.d(
                            "TorchDebug",
                            "Received state update via Broadcast: " + isTorchOn
                        );
                        updateTorchUI(isTorchOn); // Update button visuals
                    }
                }
            };
            FLog.d(TAG, "Initialized torchReceiver");
        }
    }

    // --- Registration Helper Methods ---

    /** Helper to register all recording state change receivers */
    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    // method(registerRecordingStateReceivers_correct_signature_and_logic)-----
    private boolean registerRecordingStateReceivers(Context context) {
        // Ensure boolean return type
        // method(registerRecordingStateReceivers_correct_signature_and_logic)-----
        // OPTIMIZATION: Removed generic initialization log (called 2x/sec during recording)
        
        // Guard: Don't register twice
        if (isStateReceiversRegistered) {
            // OPTIMIZATION: Removed redundant already-registered log
            return true;
        }
        
        if (context == null) {
            FLog.e(TAG, "Context is null in registerRecordingStateReceivers");
            // method(registerRecordingStateReceivers_return_boolean_and_check_receivers)-----
            isStateReceiversRegistered = false;
            return false;
            // method(registerRecordingStateReceivers_return_boolean_and_check_receivers)-----
        }

        // Ensure receivers are initialized
        initializeRecordingStateReceivers();

        // method(registerRecordingStateReceivers_return_boolean_and_check_receivers)-----
        boolean allRegisteredSuccessfully = true;
        IntentFilter intentFilterStarted = new IntentFilter(
            Constants.BROADCAST_ON_RECORDING_STARTED
        );
        if (broadcastOnRecordingStarted != null) {
            androidx.core.content.ContextCompat.registerReceiver(
                context,
                broadcastOnRecordingStarted,
                intentFilterStarted,
                androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED
            );
            // OPTIMIZATION: Removed generic receiver registration log
        } else {
            allRegisteredSuccessfully = false;
            FLog.e(TAG, "broadcastOnRecordingStarted is null, not registering");
        }

        IntentFilter intentFilterResumed = new IntentFilter(
            Constants.BROADCAST_ON_RECORDING_RESUMED
        );
        if (broadcastOnRecordingResumed != null) {
            androidx.core.content.ContextCompat.registerReceiver(
                context,
                broadcastOnRecordingResumed,
                intentFilterResumed,
                androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED
            );
            // OPTIMIZATION: Removed generic receiver registration log
        } else {
            allRegisteredSuccessfully = false;
            FLog.e(TAG, "broadcastOnRecordingResumed is null, not registering");
        }

        IntentFilter intentFilterPaused = new IntentFilter(
            Constants.BROADCAST_ON_RECORDING_PAUSED
        );
        if (broadcastOnRecordingPaused != null) {
            androidx.core.content.ContextCompat.registerReceiver(
                context,
                broadcastOnRecordingPaused,
                intentFilterPaused,
                androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED
            );
            // OPTIMIZATION: Removed generic receiver registration log
        } else {
            allRegisteredSuccessfully = false;
            FLog.e(TAG, "broadcastOnRecordingPaused is null, not registering");
        }

        IntentFilter intentFilterStopped = new IntentFilter(
            Constants.BROADCAST_ON_RECORDING_STOPPED
        );
        if (broadcastOnRecordingStopped != null) {
            androidx.core.content.ContextCompat.registerReceiver(
                context,
                broadcastOnRecordingStopped,
                intentFilterStopped,
                androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED
            );
            // OPTIMIZATION: Removed generic receiver registration log
        } else {
            allRegisteredSuccessfully = false;
            FLog.e(TAG, "broadcastOnRecordingStopped is null, not registering");
        }

        IntentFilter intentFilterStateCallback = new IntentFilter(
            Constants.BROADCAST_ON_RECORDING_STATE_CALLBACK
        );
        if (broadcastOnRecordingStateCallback != null) {
            androidx.core.content.ContextCompat.registerReceiver(
                context,
                broadcastOnRecordingStateCallback,
                intentFilterStateCallback,
                androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED
            );
            // OPTIMIZATION: Removed generic receiver registration log
        } else {
            allRegisteredSuccessfully = false;
            FLog.e(
                TAG,
                "broadcastOnRecordingStateCallback is null, not registering"
            );
        }

        IntentFilter intentFilterPreviewOnlyStarted = new IntentFilter(
            Constants.BROADCAST_ON_PREVIEW_ONLY_STARTED
        );
        if (broadcastOnPreviewOnlyStarted != null) {
            androidx.core.content.ContextCompat.registerReceiver(
                context,
                broadcastOnPreviewOnlyStarted,
                intentFilterPreviewOnlyStarted,
                androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED
            );
        } else {
            allRegisteredSuccessfully = false;
            FLog.e(TAG, "broadcastOnPreviewOnlyStarted is null, not registering");
        }

        IntentFilter intentFilterPreviewOnlyStopped = new IntentFilter(
            Constants.BROADCAST_ON_PREVIEW_ONLY_STOPPED
        );
        if (broadcastOnPreviewOnlyStopped != null) {
            androidx.core.content.ContextCompat.registerReceiver(
                context,
                broadcastOnPreviewOnlyStopped,
                intentFilterPreviewOnlyStopped,
                androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED
            );
        } else {
            allRegisteredSuccessfully = false;
            FLog.e(TAG, "broadcastOnPreviewOnlyStopped is null, not registering");
        }

        isStateReceiversRegistered = allRegisteredSuccessfully;
        if (allRegisteredSuccessfully) {
            FLog.i(
                TAG,
                "All recording state receivers registered successfully."
            );
        } else {
            FLog.w(
                TAG,
                "One or more recording state receivers failed to register because they were null."
            );
        }
        return allRegisteredSuccessfully;
        // method(registerRecordingStateReceivers_return_boolean_and_check_receivers)-----
    }

    /** Helper to register the ACTION_RECORDING_COMPLETE receiver on every API level. */
    private void registerRecordingCompleteReceiver(Context context) {
        // Guard: Don't register twice
        if (isCompletionReceiverRegistered) {
            FLog.d(TAG, "Recording complete receiver already registered, skipping.");
            return;
        }
        
        if (
            context != null &&
            recordingCompleteReceiver != null
        ) {
            try {
                // Same-app broadcast: ContextCompat maps the flag to the right overload on
                // older APIs and uses RECEIVER_NOT_EXPORTED on 33+.
                androidx.core.content.ContextCompat.registerReceiver(
                    context,
                    recordingCompleteReceiver,
                    new IntentFilter(Constants.ACTION_RECORDING_COMPLETE),
                    androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED
                );
                isCompletionReceiverRegistered = true;
                FLog.d(TAG, "ACTION_RECORDING_COMPLETE receiver registered.");
            } catch (IllegalArgumentException e) {
                FLog.w(TAG, "Error registering ACTION_RECORDING_COMPLETE receiver: " + e.getMessage());
                isCompletionReceiverRegistered = false;
            }
        }
    }

    /** Helper to register the Torch receiver */
    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private void registerTorchReceiver(Context context) {
        if (isTorchReceiverRegistered) return;
        if (torchReceiver == null) {
            initializeTorchReceiver();
            if (torchReceiver == null) {
                FLog.e(TAG, "Cannot register: Failed init torch receiver");
                return;
            }
        }
        IntentFilter filter = new IntentFilter(
            Constants.BROADCAST_ON_TORCH_STATE_CHANGED
        );
        try {
            // method(registerTorchReceiver_add_export_flag_for_Tiramisu)-----
            androidx.core.content.ContextCompat.registerReceiver(
                    context,
                    torchReceiver,
                    filter,
                    androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED
            );
            // method(registerTorchReceiver_add_export_flag_for_Tiramisu)-----
            isTorchReceiverRegistered = true; // Use specific flag
            FLog.d(TAG, "Torch receiver registered.");
        } catch (Exception e) {
            FLog.e(TAG, "Error registering Torch Receiver", e);
            isTorchReceiverRegistered = false;
        }
    }

    /**
     * Initializes camera switch broadcast receivers for live camera switching feedback.
     */
    private void initializeCameraSwitchReceivers() {
        // Receiver for camera switch start
        broadcastOnCameraSwitchStarted = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                String fromType = intent.getStringExtra(Constants.BROADCAST_EXTRA_CAMERA_TYPE_FROM);
                String toType = intent.getStringExtra(Constants.BROADCAST_EXTRA_CAMERA_TYPE_TO);
                
                isCameraSwitchInProgress = true;
                // Keep button ENABLED during switch for responsive UI
                // The flag prevents multiple simultaneous switches
            }
        };

        // Receiver for camera switch complete
        broadcastOnCameraSwitchComplete = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                String fromType = intent.getStringExtra(Constants.BROADCAST_EXTRA_CAMERA_TYPE_FROM);
                String toType = intent.getStringExtra(Constants.BROADCAST_EXTRA_CAMERA_TYPE_TO);
                
                isCameraSwitchInProgress = false;
                lastCameraSwitchTime = System.currentTimeMillis(); // Track when switch completed
                if (buttonCamSwitch != null) {
                    buttonCamSwitch.setEnabled(true);
                }
                updateMirrorButtonVisibilityAndState();
                if ((isPreviewOnlyActive || isRecordingOrPaused()) && isPreviewEnabled) {
                    if (textureView != null && textureView.isAvailable()) {
                        resetTextureView();
                        if (textureViewSurface != null && textureViewSurface.isValid()) {
                            updateServiceWithCurrentSurface(textureViewSurface);
                        }
                    }
                }
                
                // Show success toast - debounce duplicates (ignore if within 500ms of last)
                long now = System.currentTimeMillis();
                if (now - lastCameraSwitchCompleteTime > 500) {
                    lastCameraSwitchCompleteTime = now;
                    String message = "Camera switched to " + (toType.equals("FRONT") ? "front" : "rear");
                    Toast.makeText(getContext(), message, Toast.LENGTH_SHORT).show();
                }
            }
        };

        // Receiver for camera switch failure
        broadcastOnCameraSwitchFailed = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                String errorReason = intent.getStringExtra(Constants.BROADCAST_EXTRA_SWITCH_ERROR_REASON);
                String attemptedType = intent.getStringExtra(Constants.BROADCAST_EXTRA_CAMERA_TYPE_ATTEMPTED);
                FLog.e(TAG, "❌ BROADCAST_ON_CAMERA_SWITCH_FAILED: " + errorReason + " (attempted: " + attemptedType + ")");
                
                isCameraSwitchInProgress = false;
                if (buttonCamSwitch != null) {
                    buttonCamSwitch.setEnabled(true);
                }
                
                // Show error toast - debounce duplicates (ignore if within 500ms of last)
                long now = System.currentTimeMillis();
                if (now - lastCameraSwitchCompleteTime > 500) {
                    lastCameraSwitchCompleteTime = now;
                    String message = "Camera switch failed: " + errorReason;
                    Toast.makeText(getContext(), message, Toast.LENGTH_LONG).show();
                }
            }
        };

        // Receiver: mirror state changed from web dashboard
        broadcastOnMirrorChanged = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                FLog.d(TAG, "📡 BROADCAST_ON_MIRROR_CHANGED received");
                updateMirrorButtonVisibilityAndState();
            }
        };

        // Receiver: zoom / pan changed from web dashboard
        broadcastOnZoomChanged = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                float ratio = intent.getFloatExtra(Constants.EXTRA_BROADCAST_ZOOM_RATIO, -1f);
                float panX  = intent.getFloatExtra(Constants.EXTRA_BROADCAST_PAN_X, 0f);
                float panY  = intent.getFloatExtra(Constants.EXTRA_BROADCAST_PAN_Y, 0f);

                // While the user is actively pinching/panning, the local mirror is the
                // authoritative source. The echo carries the LAST-SENT pan, which is
                // already behind the finger — applying it would yank the mirror backward
                // every frame (perceived lag). Keep external ratio sync only.
                if (isPanningPreview || previewPinchGestureActive) {
                    if (ratio > 0f) {
                        previewPinchZoomRatio = ratio;
                        previewUiScale = Math.max(1.0f, Math.min(4.0f, ratio));
                    }
                    return;
                }

                FLog.d(TAG, "📡 BROADCAST_ON_ZOOM_CHANGED ratio=" + ratio + " pan=" + panX + "," + panY);
                if (ratio > 0f) {
                    previewPinchZoomRatio = ratio;
                    previewUiScale = Math.max(1.0f, Math.min(4.0f, ratio));
                }
                applyNormalizedPreviewPan(panX, panY);
                applyPreviewTransform();
                updatePreviewZoomHudUi(previewPinchZoomRatio);
                refreshZoomTileTintFromState();
            }
        };

        broadcastOnExposureChanged = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                currentEvIndex = intent.getIntExtra(
                    Constants.EXTRA_BROADCAST_EXPOSURE_COMPENSATION,
                    sharedPreferencesManager.getSavedExposureCompensation()
                );
                refreshExposureTileTintFromState();
            }
        };
    }

    /**
     * Registers camera switch broadcast receivers for live camera switching feedback.
     */
    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private void registerCameraSwitchReceivers(Context context) {
        if (broadcastOnCameraSwitchStarted == null 
                || broadcastOnCameraSwitchComplete == null 
                || broadcastOnCameraSwitchFailed == null) {
            initializeCameraSwitchReceivers();
        }

        try {
            IntentFilter startFilter = new IntentFilter(Constants.BROADCAST_ON_CAMERA_SWITCH_STARTED);
            IntentFilter completeFilter = new IntentFilter(Constants.BROADCAST_ON_CAMERA_SWITCH_COMPLETE);
            IntentFilter failedFilter = new IntentFilter(Constants.BROADCAST_ON_CAMERA_SWITCH_FAILED);
            IntentFilter mirrorFilter = new IntentFilter(Constants.BROADCAST_ON_MIRROR_CHANGED);
            IntentFilter zoomFilter = new IntentFilter(Constants.BROADCAST_ON_ZOOM_CHANGED);
            IntentFilter exposureFilter = new IntentFilter(Constants.BROADCAST_ON_EXPOSURE_CHANGED);

            androidx.core.content.ContextCompat.registerReceiver(context, broadcastOnCameraSwitchStarted, startFilter, androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED);
            androidx.core.content.ContextCompat.registerReceiver(context, broadcastOnCameraSwitchComplete, completeFilter, androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED);
            androidx.core.content.ContextCompat.registerReceiver(context, broadcastOnCameraSwitchFailed, failedFilter, androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED);
            androidx.core.content.ContextCompat.registerReceiver(context, broadcastOnMirrorChanged, mirrorFilter, androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED);
            androidx.core.content.ContextCompat.registerReceiver(context, broadcastOnZoomChanged, zoomFilter, androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED);
            androidx.core.content.ContextCompat.registerReceiver(context, broadcastOnExposureChanged, exposureFilter, androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED);
            FLog.d(TAG, "Camera switch + control receivers registered successfully");
        } catch (Exception e) {
            FLog.e(TAG, "Error registering camera switch receivers", e);
        }
    }

    /**
     * Unregisters camera switch broadcast receivers.
     */
    private void unregisterCameraSwitchReceivers(Context context) {
        try {
            if (broadcastOnCameraSwitchStarted != null) {
                context.unregisterReceiver(broadcastOnCameraSwitchStarted);
            }
            if (broadcastOnCameraSwitchComplete != null) {
                context.unregisterReceiver(broadcastOnCameraSwitchComplete);
            }
            if (broadcastOnCameraSwitchFailed != null) {
                context.unregisterReceiver(broadcastOnCameraSwitchFailed);
            }
            if (broadcastOnMirrorChanged != null) {
                context.unregisterReceiver(broadcastOnMirrorChanged);
            }
            if (broadcastOnZoomChanged != null) {
                context.unregisterReceiver(broadcastOnZoomChanged);
            }
            if (broadcastOnExposureChanged != null) {
                context.unregisterReceiver(broadcastOnExposureChanged);
            }
            FLog.d(TAG, "Camera switch + control receivers unregistered");
        } catch (Exception e) {
            FLog.w(TAG, "Error unregistering camera switch receivers: " + e.getMessage());
        }
    }

    // --- Ensure Unregistration Logic ---
    // Place this method in HomeFragment.java and call it from onStop()
    private void unregisterBroadcastReceivers() {
        Context context = getContext(); // Use getContext() for fragment lifecycle safety
        if (context == null) {
            FLog.w(
                TAG,
                "unregisterBroadcastReceivers: Context is null, cannot unregister."
            );
            return;
        }
        FLog.d(
            TAG,
            "Unregistering all HomeFragment broadcast receivers if registered..."
        );

        // method(unregisterBroadcastReceivers_check_flags)-----
        if (isStateReceiversRegistered) {
            try {
                if (
                    broadcastOnRecordingStarted != null
                ) context.unregisterReceiver(broadcastOnRecordingStarted);
                if (
                    broadcastOnRecordingResumed != null
                ) context.unregisterReceiver(broadcastOnRecordingResumed);
                if (
                    broadcastOnRecordingPaused != null
                ) context.unregisterReceiver(broadcastOnRecordingPaused);
                if (
                    broadcastOnRecordingStopped != null
                ) context.unregisterReceiver(broadcastOnRecordingStopped);
                if (
                    broadcastOnRecordingStateCallback != null
                ) context.unregisterReceiver(broadcastOnRecordingStateCallback);
                if (
                    broadcastOnPreviewOnlyStarted != null
                ) context.unregisterReceiver(broadcastOnPreviewOnlyStarted);
                if (
                    broadcastOnPreviewOnlyStopped != null
                ) context.unregisterReceiver(broadcastOnPreviewOnlyStopped);
                FLog.i(TAG, "Unregistered recording state receivers.");
            } catch (IllegalArgumentException e) {
                FLog.w(
                    TAG,
                    "Error unregistering state receivers (already unregistered?): " +
                    e.getMessage()
                );
            }
            isStateReceiversRegistered = false;
        } else {
            FLog.d(
                TAG,
                "Recording state receivers were not registered, skipping unregistration."
            );
        }

        if (isCompletionReceiverRegistered) {
            try {
                if (
                    recordingCompleteReceiver != null
                ) context.unregisterReceiver(recordingCompleteReceiver);
                FLog.i(TAG, "Unregistered recordingCompleteReceiver.");
            } catch (IllegalArgumentException e) {
                FLog.w(
                    TAG,
                    "Error unregistering recordingCompleteReceiver: " +
                    e.getMessage()
                );
            }
            isCompletionReceiverRegistered = false;
        }

        if (isTorchReceiverRegistered) {
            try {
                if (torchReceiver != null) context.unregisterReceiver(
                    torchReceiver
                );
                FLog.i(TAG, "Unregistered torchReceiver.");
            } catch (IllegalArgumentException e) {
                FLog.w(
                    TAG,
                    "Error unregistering torchReceiver: " + e.getMessage()
                );
            }
            isTorchReceiverRegistered = false;
        }

        // Unregister camera switch receivers
        unregisterCameraSwitchReceivers(context);

        // Unregister dual camera broadcast receivers
        unregisterDualCameraBroadcastReceivers();

        if (isSegmentCompleteStatsReceiverRegistered) {
            try {
                if (
                    segmentCompleteStatsReceiver != null
                ) context.unregisterReceiver(segmentCompleteStatsReceiver);
                FLog.i(TAG, "Unregistered segmentCompleteStatsReceiver.");
            } catch (IllegalArgumentException e) {
                FLog.w(
                    TAG,
                    "Error unregistering segmentCompleteStatsReceiver: " +
                    e.getMessage()
                );
            }
            isSegmentCompleteStatsReceiverRegistered = false;
        }
        // method(unregisterBroadcastReceivers_check_flags)-----
        FLog.i(
            TAG,
            "All HomeFragment broadcast receivers unregistration attempt finished."
        );
        // Unregister recording failed receiver
        if (isRecordingFailedReceiverRegistered && recordingFailedReceiver != null) {
            try {
                requireContext().unregisterReceiver(recordingFailedReceiver);
                isRecordingFailedReceiverRegistered = false;
                FLog.d(TAG, "Unregistered recordingFailedReceiver.");
            } catch (IllegalArgumentException e) {
                FLog.w(TAG, "Error unregistering recordingFailedReceiver: " + e.getMessage());
                isRecordingFailedReceiverRegistered = false;
            }
        }
    }

    @Override
    public void onPause() {
        super.onPause();
        FLog.d(TAG, "HomeFragment paused.");
        updateMainSwipeGestureGate(false);
        if (!isRecordingOrPaused() && (isPreviewOnlyActive || isPreviewOnlyStartPending) && !isLaunchingFullscreen) {
            dispatchStopPreviewOnly();
            clearPreviewOnlyPendingState(true);
            isPreviewOnlyActive = false;
            updatePreviewVisibility();
        }
        if (pendingPreviewOnlyStartTimeoutRunnable != null && !isPreviewOnlyStartPending) {
            previewOnlyStartHandler.removeCallbacks(pendingPreviewOnlyStartTimeoutRunnable);
        }

        // Stop bubble rotation animation to save battery
        if (!isLaunchingPhotoCapture) {
            stopBubbleRotation();
        }

        if (textureViewSurface != null && !isReturningFromFullscreen) {
            FLog.d(TAG, "onPause: Explicitly sending null surface to service");
            updateServiceWithCurrentSurface(null, -1, -1, isLaunchingFullscreen);
        } else if (isReturningFromFullscreen) {
            FLog.d(TAG, "onPause: Skipping null surface — returning from fullscreen, new surface incoming");
        }
        // locationHelper.stopLocationUpdates();

        // Only unregister torch receiver if it was actually registered and flag is set
        // This prevents IllegalArgumentException crashes from double-unregistration
        if (isTorchReceiverRegistered && torchReceiver != null) {
            try {
                requireContext().unregisterReceiver(torchReceiver);
                isTorchReceiverRegistered = false;
                FLog.d(TAG, "Unregistered torchReceiver in onPause");
            } catch (IllegalArgumentException e) {
                FLog.w(TAG, "Receiver was not registered: " + e.getMessage());
                isTorchReceiverRegistered = false;
            }
        }
        
        // Pause update handlers to save battery when app is backgrounded
        pauseUpdateHandlers();
    }

    /**
     * Helper method to reset the TextureView when needed to avoid showing stale
     * frames
     * This should be called when the preview state changes, especially from
     * disabled to enabled
     */
    private void resetTextureView() {
        if (textureView == null) {
            return;
        }

        // First release any existing surface
        if (textureViewSurface != null) {
            textureViewSurface.release();
            textureViewSurface = null;
        }

        // If the TextureView is available, recreate the surface
        if (textureView.isAvailable()) {
            SurfaceTexture surfaceTexture = textureView.getSurfaceTexture();
            if (surfaceTexture != null) {
                textureViewSurface = new Surface(surfaceTexture);
                applyPreviewTransform();
                FLog.d(
                    TAG,
                    "resetTextureView: Created new surface from existing SurfaceTexture"
                );

                // If recording and preview enabled, update service with new surface
                if (isPreviewEnabled && (isRecordingOrPaused() || isPreviewOnlyActive || isPreviewOnlyStartPending)) {
                    updateServiceWithCurrentSurface(textureViewSurface);
                    FLog.d(
                        TAG,
                        "resetTextureView: Updated service with new surface"
                    );
                }
            }
        } else {
            FLog.d(
                TAG,
                "resetTextureView: TextureView not available, can't create surface yet"
            );
        }
    }

    // @Override
    // public void onRequestPermissionsResult(int requestCode, @NonNull String[]
    // permissions, @NonNull int[] grantResults) {
    // super.onRequestPermissionsResult(requestCode, permissions, grantResults);
    // if (requestCode == REQUEST_PERMISSIONS) {
    // boolean allGranted = true;
    // for (int result : grantResults) {
    // if (result != PackageManager.PERMISSION_GRANTED) {
    // allGranted = false;
    // break;
    // }
    // }
    // if (allGranted) {
    // startRecording();
    // } else {
    // Toast.makeText(requireContext(), "Essential permissions are required to start
    // recording", Toast.LENGTH_SHORT).show();
    // }
    // }
    // }

    // private void requestLocationPermission() {
    // if (ContextCompat.checkSelfPermission(getContext(),
    // Manifest.permission.ACCESS_FINE_LOCATION) !=
    // PackageManager.PERMISSION_GRANTED) {
    // ActivityCompat.requestPermissions(getActivity(), new
    // String[]{Manifest.permission.ACCESS_FINE_LOCATION},
    // LOCATION_PERMISSION_REQUEST_CODE);
    // } else {
    // locationHelper.startLocationUpdates();
    // }
    // }

    @Nullable
    @Override
    public View onCreateView(
        @NonNull LayoutInflater inflater,
        @Nullable ViewGroup container,
        @Nullable Bundle savedInstanceState
    ) {
        FLog.d(TAG, "[FragmentLifecycle] onCreateView: Inflating layout, container=" + (container == null ? "null" : "exists"));

        View view = inflater.inflate(R.layout.fragment_home, container, false);
        FLog.d(TAG, "[FragmentLifecycle] onCreateView: Layout inflated successfully");
        
        // Request focus on first focusable element for D-pad support (TV/Remote)
        view.post(() -> {
            View firstFocusable = view.findViewById(R.id.btnHamburgerMenu);
            if (firstFocusable != null && firstFocusable.isFocusable()) {
                firstFocusable.requestFocus();
                FLog.d(TAG, "D-pad support: Focus requested on hamburger menu button");
            }
        });

        // The fragment spans the full screen, so the home root must reserve the
        // dock's exact laid-out height as bottom padding: layoutControls then
        // seats just above the dock with its own 2dp margin on EVERY device.
        // Laid-out dock = home_dock_height + nav_container's own bottom padding
        // (home_dock_padding); any nav-bar inset the dock consumes internally
        // cancels against the same inset MainActivity pads the container by.
        // So the pad is a pure dimen constant — set BEFORE the first draw:
        // frame-1 correct, zero relayouts, zero flicker, identical gap on
        // every screen (verified: 4dp short when padding was omitted; over by
        // the inset when live-measured).
        // Landscape moves the dock to a left rail OUTSIDE the fragment container,
        // so there is no bottom clearance to reserve there.
        boolean landscapeDock = getResources().getConfiguration().orientation
                == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        view.setPadding(
            view.getPaddingLeft(),
            view.getPaddingTop(),
            view.getPaddingRight(),
            landscapeDock ? 0 : (int) (getResources().getDimension(R.dimen.home_dock_height)
                    + getResources().getDimension(R.dimen.home_dock_padding))
        );
        
        return view;
    }

    /**
     * Called by MainActivity when orientation changes to refresh the fragment's
     * layout
     */
    public void onOrientationChanged(int orientation) {
        FLog.d(
            TAG,
            "HomeFragment orientation changed to: " +
            (orientation ==
                    android.content.res.Configuration.ORIENTATION_LANDSCAPE
                    ? "landscape"
                    : "portrait")
        );

        // Simple approach: just log the change and let Android handle it naturally
        // The issue might be that we're over-engineering the solution
        FLog.d(
            TAG,
            "Orientation change detected, current resources configuration: " +
            getResources().getConfiguration().orientation
        );

        // For now, let's not force any view recreation and see if the natural Android
        // configuration change handling works better
        if (isAdded() && getView() != null) {
            // Just save and restore state without view manipulation
            saveCurrentState();

            // Post a runnable to restore state after the configuration settles
            getView().post(() -> {
                    if (isAdded()) {
                        restoreCurrentState();
                        FLog.d(TAG, "State restored after orientation change");
                    }
                });
        }
    }

    /**
     * Save current fragment state before orientation change
     */
    private void saveCurrentState() {
        // Save any important state that should persist across orientation changes
        // This could include recording state, preview state, etc.
        FLog.d(TAG, "Saving fragment state before orientation change");
    }

    /**
     * Restore fragment state after orientation change
     */
    private void restoreCurrentState() {
        // Restore any saved state after orientation change
        FLog.d(TAG, "Restoring fragment state after orientation change");
    }

    // Debug method kept for on-demand diagnosis of recording time issues
    private void debugRecordingTimeVariables() {
        FLog.d(TAG, "======== DEBUG RECORDING TIME ========");
        FLog.d(TAG, "recordingStartTime = " + recordingStartTime);
        FLog.d(TAG, "currentTimeMillis = " + System.currentTimeMillis());
        FLog.d(TAG, "elapsedRealtime = " + SystemClock.elapsedRealtime());
        FLog.d(TAG, "recordingState = " + recordingState);
        FLog.d(TAG, "isRecording() = " + isRecording());
        FLog.d(TAG, "isPaused() = " + isPaused());
        FLog.d(TAG, "======== END DEBUG INFO ========");
    }

    private void performHapticFeedback() {
        if (vibrator != null && vibrator.hasVibrator()
                && sharedPreferencesManager != null
                && sharedPreferencesManager.isHapticFeedbackEnabled()
                && sharedPreferencesManager.isHapticUiEnabled()) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(
                    VibrationEffect.createOneShot(
                        50,
                        VibrationEffect.DEFAULT_AMPLITUDE
                    )
                );
            } else {
                // VibrationEffect is API 26+. The whole point of this branch is to serve
                // older devices, so it must use the legacy vibrate(ms) overload.
                vibrator.vibrate(50);
            }
        }
    }

    private void savePreviewState() {
        // Use the SharedPreferencesManager's method which uses the correct constant
        sharedPreferencesManager.setPreviewEnabled(isPreviewEnabled);
        FLog.d(TAG, "Preview preference saved: enabled=" + isPreviewEnabled);
    }

    // function to use haptic feedbacks
    private void vibrateTouch() {
        if (sharedPreferencesManager != null
                && (!sharedPreferencesManager.isHapticFeedbackEnabled()
                    || !sharedPreferencesManager.isHapticUiEnabled())) {
            return;
        }
        // Haptic Feedback
        Vibrator vibrator = androidx.core.content.ContextCompat.getSystemService(requireContext(), Vibrator.class);
        if (vibrator != null && vibrator.hasVibrator()) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                VibrationEffect effect = null;
                if (
                    android.os.Build.VERSION.SDK_INT >=
                    android.os.Build.VERSION_CODES.Q
                ) {
                    effect = VibrationEffect.createPredefined(
                        VibrationEffect.EFFECT_CLICK
                    );
                } else {
                    effect = VibrationEffect.createOneShot(
                        50,
                        VibrationEffect.DEFAULT_AMPLITUDE
                    );
                }
                vibrator.vibrate(effect);
            } else {
                // VibrationEffect is API 26+. The whole point of this branch is to serve
                // older devices, so it must use the legacy vibrate(ms) overload.
                vibrator.vibrate(50);
            }
        }
    }

    @Override
    public void onViewCreated(
        @NonNull View view,
        @Nullable Bundle savedInstanceState
    ) {
        super.onViewCreated(view, savedInstanceState);
        FLog.i(TAG, "[FragmentLifecycle] onViewCreated: Starting view setup, view is attached: " + view.isAttachedToWindow());

        // Initialize SharedPreferencesManager
        sharedPreferencesManager = SharedPreferencesManager.getInstance(
            requireContext()
        );

        // Initialize views first
        initializeViews(view);

        // Trigger logo reveal animation on fresh start
        if (savedInstanceState == null) {
            startLogoRevealAnimation();
        }

        // Apply header logo style preference (default text vs animated avatar)
        applyHeaderLogoStyle();

        // Initialize camera control state from saved preferences
        currentEvIndex =
            sharedPreferencesManager.getSavedExposureCompensation();
        aeLocked = sharedPreferencesManager.isAeLockedSaved();
        afMode = sharedPreferencesManager.getSavedAfMode();
        FLog.d(
            TAG,
            "Initialized camera control state: EV=" +
            currentEvIndex +
            ", AE Lock=" +
            aeLocked +
            ", AF Mode=" +
            afMode
        );

        // Initialize isAmoledTheme at the top of the method for use throughout
        String currentTheme =
            sharedPreferencesManager.sharedPreferences.getString(
                com.fadcam.Constants.PREF_APP_THEME,
                Constants.DEFAULT_APP_THEME
            );
        boolean isAmoledTheme =
            currentTheme != null &&
            (currentTheme.equalsIgnoreCase("AMOLED") ||
                currentTheme.equalsIgnoreCase("Amoled") ||
                currentTheme.equalsIgnoreCase("Faded Night"));

        // default) -----
        String lastTheme = sharedPreferencesManager.sharedPreferences.getString(
            "last_theme_for_clock_color",
            null
        );

        FLog.i(
            TAG,
            "Theme check - Current theme: [" +
            currentTheme +
            "], Last theme: [" +
            lastTheme +
            "]"
        );

        // Simple theme change detection
        if (!Objects.equals(currentTheme, lastTheme)) {
            // Theme changed - get appropriate color from SharedPreferencesManager
            // (it handles AMOLED theme special case now)
            String clockColorPref =
                sharedPreferencesManager.getClockCardColor();

            // Apply the color to the clock card
            applyClockCardColor(clockColorPref);

            // Save current theme as last theme
            sharedPreferencesManager.sharedPreferences
                .edit()
                .putString("last_theme_for_clock_color", currentTheme)
                .apply();

            // Remove the toast that shows theme changed
            FLog.i(
                TAG,
                "Theme changed from [" +
                (lastTheme != null ? lastTheme : "null") +
                "] to [" +
                currentTheme +
                "]. Applied color: " +
                clockColorPref
            );
        } else {
            // No theme change - just apply the current color preference
            String clockColorPref =
                sharedPreferencesManager.getClockCardColor();
            applyClockCardColor(clockColorPref);
            FLog.i(
                TAG,
                "Applied saved clock card color: " +
                clockColorPref +
                " for theme: " +
                currentTheme
            );
        }
        // -----

        // Initialize ExecutorService
        if (executorService == null || executorService.isShutdown()) {
            executorService = Executors.newSingleThreadExecutor();
        }

        // Initialize UI components using helper
        fragmentHelper = new HomeFragmentHelper(this);
        fragmentHelper.initializeComponents(view);

        // Fragment result listeners for pickers
        FLog.d(
            TAG,
            "Registering fragment result listener for exposure compensation with key: " +
            Constants.RK_EXPOSURE_COMPENSATION
        );
        getParentFragmentManager().setFragmentResultListener(
                Constants.RK_EXPOSURE_COMPENSATION,
                this,
                (requestKey, bundle) -> {
                    FLog.d(
                        "HomeFragment",
                        "FRAGMENT RESULT RECEIVED: requestKey=" +
                        requestKey +
                        ", bundle=" +
                        bundle
                    );
                    FLog.d(
                        TAG,
                        "Fragment result listener triggered for exposure: requestKey=" +
                        requestKey +
                        ", bundle=" +
                        bundle
                    );
                    if (bundle == null) {
                        FLog.w(
                            TAG,
                            "Exposure listener received null bundle"
                        );
                        return;
                    }
                    // Slider returns an int under BUNDLE_SLIDER_VALUE; fall back to selected id
                    // string for backward compatibility
                    int sliderVal = bundle.getInt(
                        com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SLIDER_VALUE,
                        Integer.MIN_VALUE
                    );
                    FLog.d(
                        TAG,
                        "Exposure bundle contents: sliderVal=" +
                        sliderVal +
                        ", keys=" +
                        bundle.keySet()
                    );
                    if (sliderVal != Integer.MIN_VALUE) {
                        if (aeLocked) {
                            FLog.d(
                                TAG,
                                "Ignoring exposure slider update while AE lock is enabled"
                            );
                            return;
                        }
                        currentEvIndex = sliderVal;
                        // Debug: record that we received slider update (will only write to debug log
                        // when enabled)
                        FLog.d(
                            TAG,
                            "Received exposure slider value: index=" + sliderVal
                        );
                    } else {
                        String sel = bundle.getString(
                            com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SELECTED_ID,
                            null
                        );
                        FLog.d(
                            TAG,
                            "Slider value not found, checking selected ID: " +
                            sel
                        );
                        if (sel != null) {
                            try {
                                currentEvIndex = Integer.parseInt(sel);
                            } catch (Exception ignored) {}
                        }
                    }
                    SharedPreferencesManager sp =
                        SharedPreferencesManager.getInstance(requireContext());
                    sp.setSavedExposureCompensation(currentEvIndex);
                    if (
                        !isMyServiceRunning(
                            com.fadcam.services.RecordingService.class
                        )
                    ) {
                        FLog.d(
                            TAG,
                            "Exposure saved to prefs via picker"
                        );
                    } else {
                        Intent i =
                            com.fadcam.RecordingControlIntents.setExposureCompensation(
                                requireContext(),
                                currentEvIndex
                            );
                        requireActivity().startService(i);
                        FLog.d(
                            TAG,
                            "Exposure intent sent via picker"
                        );
                    }

                    // Update exposure tile tinting based on current exposure and AE lock state
                    try {
                        if (tileExp != null) {
                            // Show orange tint if AE locked or exposure compensation is not at 0
                            if (aeLocked || currentEvIndex != 0) {
                                int orange = getResources().getColor(
                                    R.color.orange_accent,
                                    requireContext().getTheme()
                                );
                                tileExp.setTextColor(orange);
                            } else {
                                // Reset to appropriate default color based on theme
                                boolean isSnowVeilTheme = "Snow Veil".equals(
                                    currentTheme
                                );

                                if (isSnowVeilTheme) {
                                    tileExp.setTextColor(
                                        Color.parseColor("#424242")
                                    ); // Dark gray for Snow Veil
                                } else {
                                    // Use theme's colorOnSurface for other themes
                                    android.util.TypedValue typedValue =
                                        new android.util.TypedValue();
                                    requireContext()
                                        .getTheme()
                                        .resolveAttribute(
                                            com.google.android.material.R.attr.colorOnSurface,
                                            typedValue,
                                            true
                                        );
                                    tileExp.setTextColor(typedValue.data);
                                }
                            }
                        }
                        updateExposureTileLabel(currentEvIndex);
                    } catch (Exception ignored) {}
                }
            );

        getParentFragmentManager().setFragmentResultListener(
                Constants.RK_AE_LOCK,
                this,
                (requestKey, bundle) -> {
                    if (bundle == null) return;
                    boolean state = bundle.getBoolean(
                        com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SWITCH_STATE,
                        aeLocked
                    );
                    aeLocked = state;

                    FLog.d(
                        TAG,
                        "AE Lock listener triggered: " +
                        state +
                        ", tileExp null? " +
                        (tileExp == null)
                    );

                    SharedPreferencesManager sp =
                        SharedPreferencesManager.getInstance(requireContext());
                    sp.setSavedAeLock(aeLocked);
                    if (
                        !isMyServiceRunning(
                            com.fadcam.services.RecordingService.class
                        )
                    ) {
                        FLog.d(
                            TAG,
                            "AE lock saved to prefs via picker"
                        );
                    } else {
                        Intent i =
                            com.fadcam.RecordingControlIntents.toggleAeLock(
                                requireContext(),
                                aeLocked
                            );
                        requireActivity().startService(i);
                        FLog.d(TAG, "AE lock intent sent via picker");
                    }
                    // Update exposure tile visual: tint orange when locked, reset when unlocked
                    try {
                        if (tileExp != null) {
                            // theme)-----------
                            // TextView Material Icons font handling with textColor
                            if (aeLocked || currentEvIndex != 0) {
                                int orange = getResources().getColor(
                                    R.color.orange_accent,
                                    requireContext().getTheme()
                                );
                                tileExp.setTextColor(orange);
                                FLog.d(
                                    TAG,
                                    "Applied orange tint to exposure tile"
                                );
                            } else {
                                // Reset to appropriate default color based on theme
                                boolean isSnowVeilTheme = "Snow Veil".equals(
                                    currentTheme
                                );

                                if (isSnowVeilTheme) {
                                    tileExp.setTextColor(
                                        Color.parseColor("#424242")
                                    ); // Dark gray for Snow Veil
                                } else {
                                    // Use theme's colorOnSurface for other themes
                                    android.util.TypedValue typedValue =
                                        new android.util.TypedValue();
                                    requireContext()
                                        .getTheme()
                                        .resolveAttribute(
                                            com.google.android.material.R.attr.colorOnSurface,
                                            typedValue,
                                            true
                                        );
                                    tileExp.setTextColor(typedValue.data);
                                }
                                FLog.d(
                                    TAG,
                                    "Cleared tint from exposure tile"
                                );
                            }
                            // theme)-----------
                            // subtle scale to indicate active
                            tileExp.setScaleX(aeLocked ? 1.05f : 1f);
                            tileExp.setScaleY(aeLocked ? 1.05f : 1f);
                        }
                        updateExposureTileLabel(currentEvIndex);
                    } catch (Exception e) {
                        FLog.e(
                            TAG,
                            "Error updating exposure tile tint: " +
                            e.getMessage()
                        );
                    }
                }
            );

        getParentFragmentManager().setFragmentResultListener(
                Constants.RK_AF_MODE,
                this,
                (requestKey, bundle) -> {
                    if (bundle == null) return;
                    String sel = bundle.getString(
                        com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SELECTED_ID,
                        null
                    );
                    if (sel == null) return;
                    try {
                        afMode = Integer.parseInt(sel);
                    } catch (Exception ignored) {}
                    SharedPreferencesManager sp =
                        SharedPreferencesManager.getInstance(requireContext());
                    if (
                        !isMyServiceRunning(
                            com.fadcam.services.RecordingService.class
                        )
                    ) {
                        sp.setSavedAfMode(afMode);
                        FLog.d(
                            TAG,
                            "AF mode saved to prefs via picker"
                        );
                    } else {
                        Intent i = com.fadcam.RecordingControlIntents.setAfMode(
                            requireContext(),
                            afMode
                        );
                        requireActivity().startService(i);
                        FLog.d(TAG, "AF mode intent sent via picker");
                    }
                    // Update AF tile icon when mode changes
                    try {
                        if (tileAfToggle != null) {
                            tileAfToggle.setText(
                                afMode ==
                                    android.hardware.camera2.CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO
                                    ? "center_focus_strong"
                                    : "center_focus_weak"
                            );
                        }
                        // Lock/unlock status icon in the corner (in place of a text label),
                        // with the same torch-style pop animation as the zoom/EV labels.
                        if (tileAfStatusIcon != null) {
                            boolean afOn =
                                afMode == android.hardware.camera2.CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO;
                            animateTileLabel(tileAfStatusIcon, afOn ? "lock_open" : "lock", !afOn);
                        }
                    } catch (Exception ignored) {}
                }
            );

        // Listen for Zoom Ratio picker result
        getParentFragmentManager().setFragmentResultListener(
                Constants.RK_ZOOM_RATIO,
                this,
                (requestKey, bundle) -> {
                    if (bundle == null) return;
                    int sliderIndex = bundle.getInt(
                        com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SLIDER_VALUE,
                        -1
                    );
                    if (sliderIndex == -1) return;

                    try {
                        SharedPreferencesManager sp =
                            SharedPreferencesManager.getInstance(
                                requireContext()
                            );
                        CameraType currentCamera = sp.getCameraSelection();

                        // Rebuild zoom ratios to map index back to actual value
                        List<Float> zoomRatios = buildZoomRatioOptions(
                            currentCamera
                        );
                        if (
                            sliderIndex >= 0 && sliderIndex < zoomRatios.size()
                        ) {
                            float zoomRatio = zoomRatios.get(sliderIndex);
                            FLog.d(
                                TAG,
                                "Zoom slider changed: " +
                                zoomRatio +
                                "x (index: " +
                                sliderIndex +
                                ")"
                            );

                            // Save zoom ratio to preferences
                            sp.setSpecificZoomRatio(currentCamera, zoomRatio);

                            // Update zoom tile tinting
                            try {
                                if (tileZoom != null) {
                                    boolean isSnowVeilTheme =
                                        "Snow Veil".equals(currentTheme);

                                    if (Math.abs(zoomRatio - 1.0f) > 0.01f) {
                                        // Not at 1.0x default
                                        tileZoom.setTextColor(
                                            ContextCompat.getColor(
                                                requireContext(),
                                                R.color.orange_accent
                                            )
                                        );
                                    } else {
                                        // Use appropriate default color based on theme
                                        if (isSnowVeilTheme) {
                                            tileZoom.setTextColor(
                                                Color.parseColor("#424242")
                                            ); // Dark gray for Snow Veil
                                        } else {
                                            tileZoom.setTextColor(
                                                ContextCompat.getColor(
                                                    requireContext(),
                                                    android.R.color.white
                                                )
                                            );
                                        }
                                    }
                                }
                            } catch (Exception ignored) {}

                            // If recording service is running, apply zoom immediately
                            if (
                                isMyServiceRunning(
                                    com.fadcam.services.RecordingService.class
                                )
                            ) {
                                Intent intent =
                                    com.fadcam.RecordingControlIntents.setZoomRatio(
                                        requireContext(),
                                        zoomRatio
                                    );
                                requireActivity().startService(intent);
                                FLog.d(
                                    TAG,
                                    "Zoom ratio " +
                                    zoomRatio +
                                    "x sent to recording service"
                                );
                            } else {
                                FLog.d(
                                    TAG,
                                    "Zoom ratio " +
                                    zoomRatio +
                                    "x saved to preferences"
                                );
                            }

                            // Sync UI scale and update map/HUD
                            previewPinchZoomRatio = zoomRatio;
                            previewUiScale = Math.max(1.0f, Math.min(4.0f, zoomRatio));
                            applyPreviewTransform();
                            updatePreviewZoomHudUi(zoomRatio);
                        } else {
                            FLog.w(
                                TAG,
                                "Invalid zoom slider index: " + sliderIndex
                            );
                        }
                    } catch (Exception e) {
                        FLog.w(
                            TAG,
                            "Failed to apply zoom ratio from slider index: " +
                            sliderIndex +
                            " - " +
                            e.getMessage()
                        );
                    }
                }
            );

        // Listen for preview toggles from HomeSidebarFragment (key: "home_sidebar_result")
        getParentFragmentManager().setFragmentResultListener(
                "home_sidebar_result",
                this,
                (requestKey, bundle) -> {
                    if (bundle == null) return;
                    if (bundle.containsKey("preview_quick_actions_always_visible")) {
                        updateFullscreenButtonVisibility();
                    }
                    if (bundle.containsKey("grid_lines_enabled")) {
                        updateGridOverlayVisibility();
                    }
                    if (!bundle.containsKey("preview_enabled")) return;
                    boolean enabled = bundle.getBoolean("preview_enabled", true);

                    // Remember previous state so we can perform any additional actions when enabling
                    boolean wasEnabled = isPreviewEnabled;

                    // Update local preview state, persist, and apply immediately
                    isPreviewEnabled = enabled;
                    try {
                        if (sharedPreferencesManager == null) {
                            sharedPreferencesManager =
                                SharedPreferencesManager.getInstance(
                                    requireContext()
                                );
                        }
                        sharedPreferencesManager.setPreviewEnabled(
                            isPreviewEnabled
                        );
                    } catch (Exception ignored) {}

                    // Update UI and service surface according to new state
                    updatePreviewVisibility();
                    // If we just enabled preview (was disabled before) ensure TextureView is reset
                    // to avoid showing stale frames or an invalid surface. This mirrors the same
                    // behavior used by the long-press handler which resets the TextureView when enabling.
                    if (!wasEnabled && isPreviewEnabled) {
                        try {
                            resetTextureView();
                        } catch (Exception ignored) {}
                    }

                    if (isRecordingOrPaused() || isPreviewOnlyActive) {
                        if (
                            isPreviewEnabled &&
                            textureViewSurface != null &&
                            textureViewSurface.isValid()
                        ) {
                            updateServiceWithCurrentSurface(textureViewSurface);
                        } else {
                            updateServiceWithCurrentSurface(null);
                        }
                    }
                }
            );

        setupTextureView(view);
        setupButtonListeners();
        setupLongPressListener(); // Re-enabled for preview toggle during recording
        setupClockClickListener(); // For display options on clock
        setupAppLogoLongPressListener(view); // <<< CALL NEW METHOD

        CardView cardPreview = view.findViewById(R.id.cardPreview);

        String themeName = sharedPreferencesManager.sharedPreferences.getString(
            com.fadcam.Constants.PREF_APP_THEME,
            Constants.DEFAULT_APP_THEME
        );

        if (cardPreview != null) {
            cardPreview.setCardBackgroundColor(Color.TRANSPARENT);
        }

        applyModeSwitcherTheming(themeName);

        if ("Snow Veil".equals(themeName)) {
            applySnowVeilThemeToUI(view);
        }

        setupStatsCardNavigation(view);

        // theme styling -----
        // This ensures the clock card maintains its own independent color regardless of
        // general card styling
        String currentClockColor = sharedPreferencesManager.getClockCardColor();

        // No need for special AMOLED handling here - SharedPreferencesManager handles
        // it

        // Final application of the determined color
        applyClockCardColor(currentClockColor);
        FLog.i(
            TAG,
            "Final clock card color applied: " +
            currentClockColor +
            " for theme: " +
            currentTheme
        );
        // styling -----

        vibrator = androidx.core.content.ContextCompat.getSystemService(requireActivity(), Vibrator.class);
        TorchService.setHomeFragment(this);

        // Add this debug code
        try {
            Drawable onIcon = AppCompatResources.getDrawable(
                requireContext(),
                R.drawable.ic_flashlight_on
            );
            Drawable offIcon = AppCompatResources.getDrawable(
                requireContext(),
                R.drawable.ic_flashlight_on
            );
            FLog.d(
                "TorchDebug",
                "Icon resources loaded - ON: " +
                (onIcon != null) +
                ", OFF: " +
                (offIcon != null)
            );
        } catch (Exception e) {
            FLog.e(
                "TorchDebug",
                "Error checking icon resources: " + e.getMessage()
            );
        }

        tips = requireActivity()
            .getResources()
            .getStringArray(R.array.tips_widget);
        FLog.d(TAG, "onViewCreated: Setting up UI components");

        // *** ADDED FIX: Load preview enabled state from SharedPreferences ***
        if (sharedPreferencesManager == null) {
            // Ensure manager is initialized
            sharedPreferencesManager = SharedPreferencesManager.getInstance(
                requireContext()
            );
        }
        isPreviewEnabled = sharedPreferencesManager.isPreviewEnabled(); // Initialize with saved state
        FLog.d(
            TAG,
            "onViewCreated: Loaded isPreviewEnabled state = " + isPreviewEnabled
        );
        // --- END FIX ---

        // If TextureView is already available, reset it to ensure clean state
        if (textureView != null && textureView.isAvailable()) {
            resetTextureView();
            FLog.d(
                TAG,
                "onViewCreated: Reset TextureView to ensure clean startup state"
            );
        }

        resetTimers();
        updateClock();
        // Defer non-essential I/O/DB work until after the first frame so the
        // cold-start frame is not blocked (cache-hit paths make these no-ops
        // on subsequent launches).
        view.post(() -> {
            if (!isAdded()) return;
            updateStorageInfo();
            // Initial stats update
            FLog.d(TAG, "onViewCreated: Triggering initial stats update.");
            updateStats();
        });
        // NOTE: Clock update is started in onStart(), not here, to avoid duplicate handlers
        // startUpdatingClock(); // Removed - handled in onStart()

        // updateTip(); // Duplicate call? Check if startTipsAnimation is sufficient
        setupButtonListeners();
        setupLongPressListener(); // Re-enabled for preview toggle during recording
        updatePreviewVisibility(); // CRUCIAL: Update visibility based on the loaded state

        buttonTorchSwitch = view.findViewById(R.id.buttonTorchSwitch);
        initializeTorch();
        setupTorchButton();

        // Setup the small recording tiles row and listeners
        setupRecordingTiles(view);

        // Setup lifecycle observer for background/foreground handling
        setupLifecycleObserver();
        // NOTE: torch flash detection is done once in initializeTorch() above —
        // the duplicate block that animated the wrapper here was removed (it
        // caused the control row to re-center with a slide on cold start).

        View btnGetPro = view.findViewById(R.id.btnGetPro);
        View proBadgeDot = view.findViewById(R.id.proBadgeDot);
        
        if (btnGetPro != null) {
            // The pill states what this APK IS: owners see their tier, everyone else is invited
            // to it. The screen behind it switches to the owner view on the same signal.
            String runningTier = com.fadcam.BuildConfig.TIER;
            boolean isProBuild = !"FREE".equals(runningTier);
            if (isProBuild && btnGetPro instanceof android.widget.TextView) {
                ((android.widget.TextView) btnGetPro).setText(
                        "PRO_PLUS".equals(runningTier)
                                ? R.string.pro_screen_tier_plus
                                : R.string.pro_screen_tier);
            }
            btnGetPro.setContentDescription(getString(isProBuild
                    ? R.string.pro_screen_navigation_owned : R.string.pro_screen_navigation));
            // Update badge visibility based on pro feature state
            if (proBadgeDot != null) {
                if (isProBuild) {
                    // Owners already have it — an upsell dot would be noise.
                    proBadgeDot.setVisibility(View.GONE);
                } else {
                    try {
                        MainActivity mainActivity = (MainActivity) getActivity();
                        if (mainActivity != null && mainActivity.shouldShowProBadge()) {
                            proBadgeDot.setVisibility(View.VISIBLE);
                        } else {
                            proBadgeDot.setVisibility(View.GONE);
                        }
                    } catch (Exception e) {
                        FLog.e(TAG, "Error checking pro badge state", e);
                    }
                }
            }
            
            btnGetPro.setOnClickListener(v -> {
                // Mark pro feature as seen when clicking Pro button
                try {
                    com.fadcam.ui.utils.NewFeatureManager.markFeatureAsSeen(requireContext(), "pro");
                    // Hide badge after clicking
                    if (proBadgeDot != null) {
                        proBadgeDot.setVisibility(View.GONE);
                    }
                } catch (Exception e) {
                    FLog.e(TAG, "Error marking pro as seen", e);
                }
                
                // Open FadCam Pro Activity; its own cinematic is the entrance.
                Intent intent = new Intent(getActivity(), FadCamProActivity.class);
                intent.addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION);
                startActivity(intent);
                if (getActivity() != null) {
                    getActivity().overridePendingTransition(0, 0);
                }
            });
        }

        // -----
        View headerBar = view.findViewById(R.id.header_bar);
        if (headerBar != null) {
            // Use drawable background for consistency with other tabs (portrait home, records, etc)
            int colorTopBar = resolveThemeColor(R.attr.colorTopBar);
            // Create drawable with correct color
            android.graphics.drawable.GradientDrawable drawable = new android.graphics.drawable.GradientDrawable();
            drawable.setColor(colorTopBar);
            drawable.setCornerRadii(new float[]{0, 0, 0, 0, 24*getResources().getDisplayMetrics().density, 24*getResources().getDisplayMetrics().density, 24*getResources().getDisplayMetrics().density, 24*getResources().getDisplayMetrics().density});
            headerBar.setBackground(drawable);
        }
        // If you have FABs or MaterialButtons, set their background tint to colorButton
        // here
    }

    private int resolveThemeColor(int attr) {
        android.util.TypedValue typedValue = new android.util.TypedValue();
        requireContext().getTheme().resolveAttribute(attr, typedValue, true);
        return typedValue.data;
    }

    /**
     * Show visual focus indicator at tap location
     */
    private void showFocusIndicator(float x, float y) {
        try {
            if (getView() == null) return;

            FLog.d(TAG, "Showing focus indicator at: " + x + ", " + y);

            // Create focus indicator (simple circle animation)
            View focusIndicator = new View(requireContext());
            int size = (int) getResources().getDimension(R.dimen.home_focus_indicator_size);
            android.widget.FrameLayout.LayoutParams params =
                new android.widget.FrameLayout.LayoutParams(size, size);
            params.leftMargin = (int) (x - size / 2f);
            params.topMargin = (int) (y - size / 2f);

            // Create circular background with more prominent styling
            android.graphics.drawable.GradientDrawable drawable =
                new android.graphics.drawable.GradientDrawable();
            drawable.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            drawable.setStroke(8, 0xFFFF0000); // Bright red thick ring
            drawable.setColor(0x44FF0000); // Semi-transparent red fill
            focusIndicator.setBackground(drawable);
            focusIndicator.setLayoutParams(params);
            focusIndicator.setAlpha(0f);
            focusIndicator.setElevation(20f); // High elevation to ensure visibility

            // Find the parent layout that contains the TextureView
            ViewGroup parentLayout = (ViewGroup) textureView.getParent();
            if (parentLayout != null) {
                parentLayout.addView(focusIndicator);
                FLog.d(TAG, "Added focus indicator to parent layout");
            } else {
                FLog.w(TAG, "Could not find parent layout for focus indicator");
                return;
            }

            // Animate: quick fade in, scale pulse, fade out
            ObjectAnimator fadeIn = ObjectAnimator.ofFloat(
                focusIndicator,
                "alpha",
                0f,
                1f
            );
            ObjectAnimator scaleXIn = ObjectAnimator.ofFloat(
                focusIndicator,
                "scaleX",
                1.5f,
                1f
            );
            ObjectAnimator scaleYIn = ObjectAnimator.ofFloat(
                focusIndicator,
                "scaleY",
                1.5f,
                1f
            );
            ObjectAnimator scaleXOut = ObjectAnimator.ofFloat(
                focusIndicator,
                "scaleX",
                1f,
                0.8f
            );
            ObjectAnimator scaleYOut = ObjectAnimator.ofFloat(
                focusIndicator,
                "scaleY",
                1f,
                0.8f
            );
            ObjectAnimator fadeOut = ObjectAnimator.ofFloat(
                focusIndicator,
                "alpha",
                1f,
                0f
            );

            AnimatorSet animSet = new AnimatorSet();
            animSet.play(fadeIn).with(scaleXIn).with(scaleYIn);
            animSet.play(scaleXOut).with(scaleYOut).after(fadeIn);
            animSet.play(fadeOut).after(scaleXOut);

            fadeIn.setDuration(100);
            scaleXIn.setDuration(200);
            scaleYIn.setDuration(200);
            scaleXOut.setDuration(400);
            scaleYOut.setDuration(400);
            fadeOut.setDuration(200);

            animSet.addListener(
                new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationEnd(Animator animation) {
                        try {
                            if (parentLayout != null) {
                                parentLayout.removeView(focusIndicator);
                                FLog.d(
                                    TAG,
                                    "Removed focus indicator from parent layout"
                                );
                            }
                        } catch (Exception e) {
                            FLog.w(
                                TAG,
                                "Error removing focus indicator: " +
                                e.getMessage()
                            );
                        }
                    }
                }
            );

            animSet.start();
            FLog.d(TAG, "Focus indicator animation started");
        } catch (Exception e) {
            FLog.e(TAG, "Error showing focus indicator: " + e.getMessage(), e);
        }
    }

    private void setupTextureView(@NonNull View view) {
        textureView = view.findViewById(R.id.textureView);
        pausedPreviewOverlay = view.findViewById(R.id.paused_preview_overlay);
        gridOverlay = view.findViewById(R.id.grid_overlay);
        updateGridOverlayVisibility();

        FLog.d(TAG, "setupTextureView: found=" + (textureView != null)
                + " dims=" + (textureView == null ? "-" : textureView.getWidth() + "x" + textureView.getHeight()));
        if (textureView != null) {
            FLog.d(TAG, "setupTextureView: vis=" + textureView.getVisibility()
                    + " clickable=" + textureView.isClickable()
                    + " enabled=" + textureView.isEnabled());
        }

        // Check if the placeholder TextView is interfering
        TextView tvPreviewPlaceholder = view.findViewById(
            R.id.tvPreviewPlaceholder
        );
        if (tvPreviewPlaceholder != null) {
            FLog.d(TAG, "Setup preview placeholder: vis="
                    + tvPreviewPlaceholder.getVisibility()
                    + " clickable=" + tvPreviewPlaceholder.isClickable());

            // Make sure placeholder doesn't intercept touches
            tvPreviewPlaceholder.setClickable(false);
            tvPreviewPlaceholder.setFocusable(false);
        }

        syncPreviewZoomStateFromPrefs(false);
        previewScaleGestureDetector = new android.view.ScaleGestureDetector(
            requireContext(),
            new android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override
                public boolean onScale(android.view.ScaleGestureDetector detector) {
                    applyPreviewPinchZoom(detector.getScaleFactor(), detector.getFocusX(), detector.getFocusY());
                    return true;
                }
            }
        );

        textureView.setOnTouchListener((v, event) -> {
            try {
                final int action = event.getActionMasked();
                final float touchSlop = android.view.ViewConfiguration.get(requireContext()).getScaledTouchSlop();
                final boolean zoomGestureLock = previewUiScale > 1.001f;
                updateMainSwipeGestureGate(zoomGestureLock || isPanningPreview);
                requestPreviewParentIntercept(v, zoomGestureLock || action == MotionEvent.ACTION_POINTER_DOWN);
                if (previewScaleGestureDetector != null) {
                    previewScaleGestureDetector.onTouchEvent(event);
                    if (previewScaleGestureDetector.isInProgress()) {
                        previewPinchGestureActive = true;
                        if (pendingPreviewLongPressRunnable != null) {
                            previewLongPressHandler.removeCallbacks(pendingPreviewLongPressRunnable);
                        }
                        updateMainSwipeGestureGate(zoomGestureLock);
                        isPanningPreview = false;
                        return true;
                    }
                }
                switch (action) {
                    case MotionEvent.ACTION_DOWN:
                        isPanningPreview = false;
                        previewPinchGestureActive = false;
                        previewLongPressTriggered = false;
                        updateMainSwipeGestureGate(zoomGestureLock);
                        previewLastTouchX = event.getX();
                        previewLastTouchY = event.getY();
                        pendingPreviewLongPressRunnable = () -> {
                            previewLongPressTriggered = true;
                            performHapticFeedback();
                            handlePreviewLongPress();
                        };
                        if (!zoomGestureLock) {
                            previewLongPressHandler.postDelayed(pendingPreviewLongPressRunnable, 420L);
                        }
                        break;
                    case MotionEvent.ACTION_MOVE:
                        float travelDx = event.getX() - previewLastTouchX;
                        float travelDy = event.getY() - previewLastTouchY;
                        if (Math.abs(travelDx) > touchSlop || Math.abs(travelDy) > touchSlop) {
                            if (pendingPreviewLongPressRunnable != null) {
                                previewLongPressHandler.removeCallbacks(pendingPreviewLongPressRunnable);
                            }
                        }
                        if (previewUiScale > 1.001f) {
                            float dx = travelDx;
                            float dy = travelDy;
                            if (Math.abs(dx) > 1f || Math.abs(dy) > 1f) {
                                isPanningPreview = true;
                                updateMainSwipeGestureGate(true);
                                previewUiPanX += dx;
                                previewUiPanY += dy;
                                clampPreviewPan();
                                applyPreviewTransform();
                                long panNow = System.currentTimeMillis();
                                if (panNow - previewZoomDispatchMs >= 16L) {
                                    previewZoomDispatchMs = panNow;
                                    dispatchZoomPanToCamera(previewPinchZoomRatio);
                                }
                                previewLastTouchX = event.getX();
                                previewLastTouchY = event.getY();
                                return true;
                            }
                        }
                        break;
                    case MotionEvent.ACTION_POINTER_UP:
                        // A pinch is ending. Re-anchor the single-finger pan origin to the
                        // remaining finger so the first move after the pinch doesn't compute a
                        // phantom delta from the stale pre-pinch anchor (which snapped the view).
                        if (event.getPointerCount() > 1) {
                            int remainingIndex = (event.getActionIndex() == 0) ? 1 : 0;
                            previewLastTouchX = event.getX(remainingIndex);
                            previewLastTouchY = event.getY(remainingIndex);
                        }
                        break;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        if (pendingPreviewLongPressRunnable != null) {
                            previewLongPressHandler.removeCallbacks(pendingPreviewLongPressRunnable);
                        }
                        updateMainSwipeGestureGate(false);
                        requestPreviewParentIntercept(v, false);
                        boolean wasPinchGesture = previewPinchGestureActive;
                        previewPinchGestureActive = false;
                        if (previewLongPressTriggered) {
                            previewLongPressTriggered = false;
                            isPanningPreview = false;
                            return true;
                        }
                        if (isPanningPreview) {
                            isPanningPreview = false;
                            dispatchCurrentPreviewZoomPan();
                            // Final pop of the zoom label with the settled value.
                            updatePreviewZoomHudUi(previewPinchZoomRatio, true);
                            return true;
                        }
                        if (wasPinchGesture) {
                            // The pinch released — this is not a tap, so don't trigger
                            // tap-to-focus (which would show the focus dot).
                            isPanningPreview = false;
                            // Final pop of the zoom label with the settled value.
                            updatePreviewZoomHudUi(previewPinchZoomRatio, true);
                            return true;
                        }
                        if ((isRecordingOrPaused() || isPreviewOnlyActive) && textureView != null) {
                            float x = event.getX();
                            float y = event.getY();
                            int width = textureView.getWidth();
                            int height = textureView.getHeight();
                            if (width > 0 && height > 0) {
                                com.fadcam.utils.camera.PreviewGeometry.Tap tap =
                                        com.fadcam.utils.camera.PreviewGeometry.mapTap(
                                                requireContext(), x, y, width, height);
                                if (tap == null) {
                                    // Tap landed on the letterbox/pillarbox bars, not on the
                                    // camera image; focusing there would be misleading.
                                    return true;
                                }
                                Intent tapToFocusIntent = RecordingControlIntents.tapToFocus(
                                    requireContext(),
                                    tap.nx,
                                    tap.ny
                                );
                                requireContext().startService(tapToFocusIntent);
                                showFocusIndicator(x, y);
                                return true;
                            }
                        }
                        break;
                    default:
                        break;
                }
                return true;
            } catch (Exception ex) {
                FLog.w(
                    TAG,
                    "Gesture handling failed: " +
                    (ex != null ? ex.getMessage() : "")
                );
                return false;
            }
        });

        // Also try setting clickable and focusable
        textureView.setClickable(true);
        textureView.setFocusable(true);
        textureView.setEnabled(true);

        // Add a simple click listener as a test
        textureView.setOnClickListener(v -> {
            FLog.d(TAG, "TextureView OnClickListener triggered!");
            if (isRecordingOrPaused()) {
                Toast.makeText(
                    requireContext(),
                    "TextureView clicked! (fallback)",
                    Toast.LENGTH_SHORT
                ).show();
            }
        });

        // Also set up touch listener on parent FrameLayout as backup
        View parentFrame = (View) textureView.getParent();
        if (parentFrame instanceof FrameLayout) {
            FLog.d(
                TAG,
                "Setting up touch listener on parent FrameLayout as backup"
            );
            parentFrame.setOnTouchListener((v, event) -> {
                FLog.d(
                    TAG,
                    "FrameLayout touch event: action=" + event.getAction()
                );
                if (
                    event.getAction() == MotionEvent.ACTION_UP &&
                    isRecordingOrPaused()
                ) {
                    // Forward to TextureView's touch listener
                    return textureView.dispatchTouchEvent(event);
                }
                return false;
            });
        }

        FLog.d(
            TAG,
            "TextureView touch listener and click listener set up successfully"
        );

        textureView.setSurfaceTextureListener(
            new TextureView.SurfaceTextureListener() {
                @Override
                public void onSurfaceTextureAvailable(
                    @NonNull SurfaceTexture surfaceTexture,
                    int width,
                    int height
                ) {
                    if (textureViewSurface != null) {
                        textureViewSurface.release();
                    }
                    textureViewSurface = new Surface(surfaceTexture);
                    // Clear the returning flag now that surface is ready
                    if (isReturningFromFullscreen) {
                        isReturningFromFullscreen = false;
                    }
                    if (isPreviewEnabled && (isRecordingOrPaused() || isPreviewOnlyActive || isPreviewOnlyStartPending) && !isLaunchingFullscreen) {
                        updateServiceWithCurrentSurface(
                            textureViewSurface,
                            width,
                            height
                        );
                    } else {
                        FLog.d(
                            TAG,
                            "onSurfaceTextureAvailable: Not recording or preview disabled, surface ready for later use"
                        );
                    }
                    onModeSpecificPreviewSurfaceChanged(textureViewSurface, width, height);
                }

                @Override
                public void onSurfaceTextureSizeChanged(
                    @NonNull SurfaceTexture surface,
                    int width,
                    int height
                ) {
                    FLog.d(
                        TAG,
                        "onSurfaceTextureSizeChanged: Size changed to " +
                        width +
                        "x" +
                        height
                    );
                    if (
                        isPreviewEnabled &&
                        (isRecordingOrPaused() || isPreviewOnlyActive || isPreviewOnlyStartPending) &&
                        textureViewSurface != null &&
                        textureViewSurface.isValid() &&
                        !isLaunchingFullscreen
                    ) {
                        FLog.d(
                            TAG,
                            "onSurfaceTextureSizeChanged: Updating surface dimensions"
                        );
                        updateServiceWithCurrentSurface(
                            textureViewSurface,
                            width,
                            height
                        );
                    }
                    onModeSpecificPreviewSurfaceChanged(textureViewSurface, width, height);
                }

                @Override
                public boolean onSurfaceTextureDestroyed(
                    @NonNull SurfaceTexture surface
                ) {
                    FLog.d(
                        TAG,
                        "onSurfaceTextureDestroyed: SurfaceTexture is being destroyed."
                    );
                    if (textureViewSurface != null) {
                        // Only send null if we're not returning from fullscreen.
                        // During fullscreen return, texture is destroyed/recreated rapidly, and
                        // sending null causes "Surface lost" dummy surface creation.
                        if ((isRecordingOrPaused() || isPreviewOnlyActive) && !isReturningFromFullscreen && !isLaunchingFullscreen) {
                            FLog.d(
                                TAG,
                                "onSurfaceTextureDestroyed: Recording active, sending null surface to service."
                            );
                            updateServiceWithCurrentSurface(null);
                        } else if (isLaunchingFullscreen) {
                            FLog.d(
                                TAG,
                                "onSurfaceTextureDestroyed: Skipping null surface — launching fullscreen"
                            );
                        } else if (isReturningFromFullscreen) {
                            FLog.d(
                                TAG,
                                "onSurfaceTextureDestroyed: Skipping null surface — returning from fullscreen"
                            );
                        }
                        textureViewSurface.release();
                        textureViewSurface = null;
                        FLog.d(
                            TAG,
                            "onSurfaceTextureDestroyed: Released local textureViewSurface."
                        );
                    }
                    onModeSpecificPreviewSurfaceChanged(null, -1, -1);
                    return true; // Surface is released by the listener
                }

                @Override
                public void onSurfaceTextureUpdated(
                    @NonNull SurfaceTexture surface
                ) {
                    // Trigger the deferred iris-open reveal on the first camera frame.
                    if (pendingIrisOpenReveal) {
                        pendingIrisOpenReveal = false; // atomic-enough: one thread reads, sets back
                        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                            if (isAdded()) performIrisOpenReveal();
                            else isPreviewOpenAnimating = false;
                        });
                    }
                }
            }
        );
    }

    private void setupButtonListeners() {
        // Pill-style tap animations for the main camera controls.
        Utils.attachPressScale(buttonStartStop);
        Utils.attachPressScale(buttonPauseResume);
        Utils.attachPressScale(buttonCamSwitch);
        // Mirror switch: its status label scales in sync with the button.
        Utils.attachPressScaleWithCompanions(buttonMirrorSwitch, 1.06f, mirrorStatusLabel);

        // Initialize debounced runnables for start/stop actions to prevent rapid clicking
        if (debouncedStartRecording == null) {
            debouncedStartRecording = new DebouncedRunnable(() -> {
                if (recordingState.equals(RecordingState.NONE)) {
                    startRecording();
                }
            }, 1000); // 1 second debounce
        }

        if (debouncedStopRecording == null) {
            debouncedStopRecording = new DebouncedRunnable(() -> {
                if (!recordingState.equals(RecordingState.NONE)) {
                    stopRecording();
                    updateStats();
                }
            }, 500); // 0.5 second debounce for stop (shorter for responsiveness)
        }

        buttonStartStop.setOnClickListener(v -> performStartStopToggle());

        buttonPauseResume.setOnClickListener(v -> {
            if (isPaused()) {
                vibrateTouch();
                resumeRecording();
            } else {
                vibrateTouch();
                pauseRecording();
            }
        });

        buttonCamSwitch.setOnClickListener(v -> {
            switchCamera();
        });

        if (buttonMirrorSwitch != null) {
            buttonMirrorSwitch.setOnClickListener(v -> {
                boolean enabled = !sharedPreferencesManager.isFrontVideoMirrorEnabled();
                sharedPreferencesManager.setFrontVideoMirrorEnabled(enabled);
                pushFrontMirrorToService(enabled);
                updateMirrorButtonVisibilityAndState();
            });
        }
    }

    /**
     * Start/Stop recording toggle — single source of truth used by both the
     * Start/Stop button and the volume shutter long-press.
     */
    private void performStartStopToggle() {
        FLog.d(
            TAG,
            "Start/Stop toggle. recordingState=" +
            recordingState +
            ", enabled=" +
            buttonStartStop.isEnabled()
        );

        // Prevent rapid toggling by temporarily disabling the button
        if (!buttonStartStop.isEnabled()) {
            FLog.d(TAG, "Toggle ignored - button disabled");
            return;
        }

        // If service is not running, force recordingState to NONE
        if (!isMyServiceRunning(RecordingService.class)
                && !isMyServiceRunning(DualCameraRecordingService.class)) {
            recordingState = RecordingState.NONE;
            isDualRecordingActive = false;
        }

        // Temporarily disable button to prevent rapid toggles
        buttonStartStop.setEnabled(false);

        // Re-enable after a short delay
        handlerClock.postDelayed(() -> {
            if (buttonStartStop != null && isAdded()) {
                buttonStartStop.setEnabled(true);
            }
        }, 1500); // 1.5 second cooldown

        if (recordingState.equals(RecordingState.NONE)) {
            if (isCardRailCurrentlyFolded()) {
                applyButtonTransition(buttonStartStop, getString(R.string.button_stop),
                        AppCompatResources.getDrawable(requireContext(), R.drawable.stop_rounded), () -> {
                    buttonStartStop.setBackgroundResource(R.drawable.control_button_bg_red);;
                    buttonStartStop.setAlpha(1.0f);
                });
            } else {
                animateButtonTransition(buttonStartStop, getString(R.string.button_stop),
                        AppCompatResources.getDrawable(requireContext(), R.drawable.stop_rounded), () -> {
                    buttonStartStop.setBackgroundResource(R.drawable.control_button_bg_red);;
                    buttonStartStop.setAlpha(1.0f);
                }, true);
            }
            debouncedStartRecording.run();
        } else {
            if (isCardRailCurrentlyFolded()) {
                applyButtonTransition(buttonStartStop, getString(R.string.button_start),
                        AppCompatResources.getDrawable(requireContext(), R.drawable.play_button_rounded), () -> {
                    buttonStartStop.setBackgroundResource(R.drawable.control_button_bg_green);;
                    buttonStartStop.setAlpha(1.0f);
                });
            } else {
                animateButtonTransition(buttonStartStop, getString(R.string.button_start),
                        AppCompatResources.getDrawable(requireContext(), R.drawable.play_button_rounded), () -> {
                    buttonStartStop.setBackgroundResource(R.drawable.control_button_bg_green);;
                    buttonStartStop.setAlpha(1.0f);
                }, false);
            }
            debouncedStopRecording.run();
        }
    }

    /**
     * Volume shutter long press: start/stop recording.
     * Called by MainActivity when the user long-presses a volume key while the
     * home tab is visible. Mirrors the Start/Stop button behavior exactly.
     */
    public void handleVolumeShutterLongPress() {
        if (!isAdded() || getView() == null) return;
        performStartStopToggle();
    }

    /**
     * Volume shutter single click: capture a FadShot photo.
     * Called by MainActivity when the user taps a volume key while the home tab
     * is visible. Mirrors the capture-shot button behavior exactly.
     */
    public void handleVolumeShutterClick() {
        if (!isAdded() || getView() == null) return;
        captureShotFromCurrentPreview();
    }

    /**
     * Volume shutter double click: switch between front/back camera.
     * Called by MainActivity when the user double-taps a volume key while the
     * home tab is visible. Mirrors the camera-switch button behavior exactly.
     */
    public void handleVolumeShutterCameraSwitch() {
        if (!isAdded() || getView() == null) return;
        switchCamera();
    }

    private void pushFrontMirrorToService(boolean enabled) {
        if (!isAdded() || getContext() == null) return;
        if (!isRecordingOrPaused() && !isMyServiceRunning(RecordingService.class)
                && !isMyServiceRunning(DualCameraRecordingService.class)) {
            return;
        }
        // Route to correct service
        Class<?> targetService = isDualRecordingActive
                ? DualCameraRecordingService.class
                : RecordingService.class;
        Intent intent = new Intent(getContext(), targetService);
        intent.setAction(Constants.INTENT_ACTION_SET_FRONT_VIDEO_MIRROR);
        intent.putExtra(Constants.EXTRA_FRONT_VIDEO_MIRROR_ENABLED, enabled);
        try {
            ServiceStartPolicy.startRecordingAction(requireContext(), intent);
        } catch (Exception e) {
            FLog.w(TAG, "Failed to push mirror preference to service: " + e.getMessage());
        }
    }


    /**
     * Animated appearance for bottom control buttons: slide/bounce in on show,
     * shrink/fade out on hide (same motion family as the flip button).
     * When an inner button is provided, its visibility follows the wrapper.
     */
    private void animateControlButton(final View view, boolean show, final View inner) {
        if (view == null) return;
        view.animate().cancel();
        float density = getResources().getDisplayMetrics().density;
        float slide = 16f * density;
        // Consistent 240ms motion both ways (Material standard):
        // enter decelerates, exit accelerates — same duration, minimal slide + fade.
        if (show) {
            if (inner != null) inner.setVisibility(View.VISIBLE);
            if (view.getVisibility() != View.VISIBLE) {
                // Slide in from the RIGHT so it never collides with the neighbor.
                view.setAlpha(0f);
                view.setTranslationX(slide);
                view.setVisibility(View.VISIBLE);
            }
            view.animate()
                    .alpha(1f).translationX(0f)
                    .setDuration(240)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator(1.5f))
                    .start();
        } else {
            // Slide out to the RIGHT, mirroring the enter motion.
            view.animate()
                    .alpha(0f).translationX(slide)
                    .setDuration(240)
                    .setInterpolator(new android.view.animation.AccelerateInterpolator(1.5f))
                    .withEndAction(() -> {
                        view.setVisibility(View.GONE);
                        view.setAlpha(1f);
                        view.setTranslationX(0f);
                        if (inner != null) inner.setVisibility(View.GONE);
                    })
                    .start();
        }
    }

    /**
     * Scale-based show/hide for control buttons (used by the camera switch):
     * grows in from 0.6 + fade on show, shrinks to 0.6 + fades on hide.
     */
    protected void animateControlButtonScale(final View view, boolean show, final View inner) {
        if (view == null) return;
        view.animate().cancel();
        // Never inherit a stale horizontal offset (leftover from a cancelled slide).
        view.setTranslationX(0f);
        if (show) {
            if (inner != null) inner.setVisibility(View.VISIBLE);
            if (view.getVisibility() != View.VISIBLE) {
                view.setAlpha(0f);
                view.setScaleX(0.6f);
                view.setScaleY(0.6f);
                view.setVisibility(View.VISIBLE);
            }
            view.animate()
                    .alpha(1f).scaleX(1f).scaleY(1f)
                    .setDuration(240)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator(1.5f))
                    .start();
        } else {
            view.animate()
                    .alpha(0f).scaleX(0.6f).scaleY(0.6f)
                    .setDuration(240)
                    .setInterpolator(new android.view.animation.AccelerateInterpolator(1.5f))
                    .withEndAction(() -> {
                        view.setVisibility(View.GONE);
                        view.setAlpha(1f);
                        view.setScaleX(1f);
                        view.setScaleY(1f);
                        if (inner != null) inner.setVisibility(View.GONE);
                    })
                    .start();
        }
    }

    protected void updateMirrorButtonVisibilityAndState() {
        updateMirrorButtonVisibilityAndState(true);
    }

    protected void updateMirrorButtonVisibilityAndState(boolean animate) {
        if (buttonMirrorSwitch == null || sharedPreferencesManager == null) return;
        CameraType selectedCamera = sharedPreferencesManager.getCameraSelection();
        boolean shouldShow =
            (selectedCamera == CameraType.FRONT || selectedCamera.isDual()) &&
            !getClass().getName().contains("FadRecHomeFragment");

        View mirrorWrapper = getView() != null ? getView().findViewById(R.id.mirror_btn_wrapper) : null;
        if (mirrorWrapper == null) return;
        if (animate) {
            // Scale in/out (grow/shrink + fade) — NO slide, consistent with the
            // camera switch button.
            animateControlButtonScale(mirrorWrapper, shouldShow, buttonMirrorSwitch);
        } else {
            // INSTANT at init/resume — no slide, no row re-centering on cold start.
            if (shouldShow) {
                mirrorWrapper.setVisibility(View.VISIBLE);
                mirrorWrapper.setAlpha(1f);
                mirrorWrapper.setTranslationX(0f);
                buttonMirrorSwitch.setVisibility(View.VISIBLE);
            } else {
                mirrorWrapper.setVisibility(View.GONE);
                mirrorWrapper.setAlpha(1f);
                mirrorWrapper.setTranslationX(0f);
                buttonMirrorSwitch.setVisibility(View.GONE);
            }
        }
        if (!shouldShow) {
            return;
        }

        boolean enabled = sharedPreferencesManager.isFrontVideoMirrorEnabled();
        buttonMirrorSwitch.setEnabled(true);
        buttonMirrorSwitch.setAlpha(1.0f);
        buttonMirrorSwitch.setContentDescription(
            getString(enabled ? R.string.front_video_mirror_disable : R.string.front_video_mirror_enable)
        );
        // Mirror ON uses an outlined plate rather than a solid red fill: the gold
        // artwork sits directly on this button and a saturated fill muddied it. Red
        // still marks the active state, via the edge.
        buttonMirrorSwitch.setBackgroundResource(enabled
                ? R.drawable.control_button_bg_outline_red
                : R.drawable.control_button_bg);
        // ic_mirror is full-colour artwork, not a monochrome glyph. Tinting it white
        // (the old value) flattened it to a silhouette; clearing the tint list lets the
        // PNG keep its gold and charcoal. Must be cleared here, not only in XML, because
        // this method runs on every state change and would re-apply the tint.
        buttonMirrorSwitch.setIconTint(null);

        // ON/OFF status label (tiny, bottom-right — avatar-toggle style).
        // White "ON" reads cleanly against the dark glass now that the active state is
        // carried by the red edge instead of a red fill. "OFF" stays the quiet neutral grey.
        if (mirrorStatusLabel != null) {
            String label = enabled ? "ON" : "OFF";
            int color = enabled ? 0xFFFFFFFF : 0xFFB0BEC5;
            if (!label.equals(mirrorStatusLabel.getText().toString())) {
                mirrorStatusLabel.setText(label);
                mirrorStatusLabel.setTextColor(color);
                mirrorStatusLabel.animate().cancel();
                mirrorStatusLabel.setAlpha(0f);
                mirrorStatusLabel.setScaleX(0.4f);
                mirrorStatusLabel.setScaleY(0.4f);
                mirrorStatusLabel.animate()
                        .alpha(1f).scaleX(1f).scaleY(1f)
                        .setDuration(220)
                        .setInterpolator(new android.view.animation.OvershootInterpolator(1.2f))
                        .start();
            }
        }
    }

    // --- Start Recording ---
    // Inside HomeFragment.java
    private void updateGpsWarningBanner() {
        View view = getView();
        if (view == null) return;
        View banner = view.findViewById(R.id.banner_gps_warning);
        if (banner == null) return;

        boolean needsLocation = sharedPreferencesManager.isSpeedEnabled()
                || sharedPreferencesManager.isAltitudeEnabled()
                || sharedPreferencesManager.isAccuracyEnabled()
                || sharedPreferencesManager.isWeatherEnabled()
                || sharedPreferencesManager.isLocalisationEnabled()
                || sharedPreferencesManager.isLocationEmbeddingEnabled()
                || sharedPreferencesManager.isUtmEnabled();
        if (!needsLocation) {
            banner.setVisibility(View.GONE);
            return;
        }

        android.location.LocationManager lm = (android.location.LocationManager)
                requireContext().getSystemService(Context.LOCATION_SERVICE);
        boolean gpsOn = lm != null && lm.isProviderEnabled(android.location.LocationManager.GPS_PROVIDER);
        banner.setVisibility(gpsOn ? View.GONE : View.VISIBLE);
    }

    private class GpsProviderReceiver extends BroadcastReceiver {
        @Override
        public void onReceive(Context context, Intent intent) {
            updateGpsWarningBanner();
        }
    }

    private void startRecording() {
        if (getContext() == null) {
            FLog.e(TAG, "Context is null, cannot start recording.");
            return;
        }
        if (!ensureRecordingHardwareSupported()) {
            FLog.w(TAG, "startRecording blocked: required recording hardware missing");
            return;
        }
        // Start vibration is fired by the recording service / start receivers —
        // not here, to avoid a double vibration.
        // Permission checks removed; handled by onboarding

        // ── Dual Camera path ──────────────────────────────────────────
        CameraType selectedCam = sharedPreferencesManager.getCameraSelection();
        if (selectedCam == CameraType.DUAL_PIP) {
            startDualRecording();
            return;
        }

        // Check if codec is HEVC - browsers don't support HEVC for HLS live streaming
        // Only validate if streaming is actually enabled (server running)
        if (com.fadcam.FeatureRegistry.streaming().isStreamingEnabled()) {
            VideoCodec selectedCodec = sharedPreferencesManager.getVideoCodec();
            if (selectedCodec == VideoCodec.HEVC) {
                // HEVC is not browser-compatible for HLS streaming
                // Show Material Dialog with option to auto-switch to AVC
                showCodecIncompatibilityDialog();
                return; // Block recording start
            }
        }

        // Force reset recording state if service is not running
        if (!isMyServiceRunning(RecordingService.class)) {
            recordingState = RecordingState.NONE;
        }

        boolean serviceRunning = isMyServiceRunning(RecordingService.class);
        boolean allowStartFromPreviewOnly =
            serviceRunning && isPreviewOnlyActive;
        // When recordingState is NONE the service is idle (or cleaning up) —
        // allow start regardless of isMyServiceRunning.
        if (serviceRunning && !allowStartFromPreviewOnly && recordingState != RecordingState.NONE) {
            FLog.w(
                TAG,
                "Start requested, but service appears to be already running or starting. Current state: " +
                recordingState
            );
            // Query the service for its actual state if unsure
            Intent queryIntent = new Intent(
                getContext(),
                RecordingService.class
            );
            queryIntent.setAction(
                Constants.BROADCAST_ON_RECORDING_STATE_REQUEST
            );
            ServiceStartPolicy.startRecordingAction(requireContext(), queryIntent);
            // UI should update based on the broadcast from the service
            return; // Don't try to start again if it might be running
        }

        // Show GPS warning banner if location-dependent watermark features are enabled but GPS is off
        updateGpsWarningBanner();

        Intent serviceIntent = new Intent(getContext(), RecordingService.class);
        serviceIntent.setAction(Constants.INTENT_ACTION_START_RECORDING);

        // Pass current torch state (from HomeFragment's perspective) to the service
        // The service will use this to set the initial FLASH_MODE in its CaptureRequest
        // if it starts successfully.
        serviceIntent.putExtra(
            Constants.INTENT_EXTRA_INITIAL_TORCH_STATE,
            isTorchOn
        );

        // Pass the surface if preview is enabled and surface is valid
        if (
            isPreviewEnabled &&
            textureViewSurface != null &&
            textureViewSurface.isValid()
        ) {
            serviceIntent.putExtra("SURFACE", textureViewSurface);
        } else {
            FLog.w(
                TAG,
                "Preview disabled or surface invalid. Service will start without preview surface."
            );
            serviceIntent.putExtra("SURFACE", (Surface) null); // Explicitly pass null
        }

        ServiceStartPolicy.startRecordingAction(requireContext(), serviceIntent);
        // UI state changes will be handled by broadcast receivers
        // setUIForRecordingActive(); // Move UI update to onRecordingStarted broadcast
        // receiver
    }

    // ── Dual Camera Recording ─────────────────────────────────────────

    /**
     * Starts the {@link DualCameraRecordingService} for simultaneous
     * front + back PiP recording.
     */
    private void startDualRecording() {
        if (getContext() == null) {
            FLog.e(TAG, "startDualRecording: Context null");
            return;
        }
        if (!ensureRecordingHardwareSupported()) {
            FLog.w(TAG, "startDualRecording blocked: required recording hardware missing");
            return;
        }

        // Prevent starting if a recording is already active
        if (sharedPreferencesManager.isRecordingInProgress()) {
            FLog.w(TAG, "A recording is already in progress — cannot start dual recording");
            return;
        }

        isDualRecordingActive = true;

        Intent intent = new Intent(getContext(), DualCameraRecordingService.class);
        intent.setAction(Constants.INTENT_ACTION_START_DUAL_RECORDING);
        ServiceStartPolicy.startRecordingAction(requireContext(), intent);
    }

    /**
     * Stops the running dual-camera recording service.
     */
    private void stopDualRecording() {
        if (getContext() == null) {
            FLog.w(TAG, "stopDualRecording: Context null");
            return;
        }
        FLog.i(TAG, ">> stopDualRecording user action");
        disableInteractionButtons();

        Intent intent = new Intent(getContext(), DualCameraRecordingService.class);
        intent.setAction(Constants.INTENT_ACTION_STOP_DUAL_RECORDING);
        try {
            getContext().startService(intent);
            FLog.i(TAG, "Sent STOP_DUAL intent.");
        } catch (Exception e) {
            FLog.e(TAG, "Error sending STOP_DUAL intent: ", e);
            resetUIButtonsToIdleState();
        }
        // Stop vibration is fired by DualCameraRecordingService.
    }

    /**
     * Pauses the running dual-camera recording.
     */
    private void pauseDualRecording() {
        FLog.d(TAG, "pauseDualRecording: Pausing dual video recording");
        buttonPauseResume.setIcon(
                AppCompatResources.getDrawable(requireContext(), R.drawable.play_button_rounded));
        buttonPauseResume.setEnabled(false);

        Intent intent = new Intent(getContext(), DualCameraRecordingService.class);
        intent.setAction(Constants.INTENT_ACTION_PAUSE_DUAL_RECORDING);
        requireActivity().startService(intent);
    }

    /**
     * Resumes a paused dual-camera recording.
     */
    private void resumeDualRecording() {
        FLog.d(TAG, "resumeDualRecording: Resuming dual video recording");
        buttonPauseResume.setIcon(
                AppCompatResources.getDrawable(requireContext(), R.drawable.pause_rounded));
        buttonPauseResume.setEnabled(false);

        Intent intent = new Intent(getContext(), DualCameraRecordingService.class);
        intent.setAction(Constants.INTENT_ACTION_RESUME_DUAL_RECORDING);
        requireActivity().startService(intent);
    }

    /**
     * Swaps primary/secondary cameras in dual-camera mode (while recording).
     */
    private void swapDualCameras() {
        FLog.d(TAG, "swapDualCameras: Swapping cameras in dual mode");
        Intent intent = new Intent(getContext(), DualCameraRecordingService.class);
        intent.setAction(Constants.INTENT_ACTION_SWAP_DUAL_CAMERAS);
        requireActivity().startService(intent);
        vibrateTouch();
    }

    /**
     * Shows a Material Dialog when HEVC codec is selected but live streaming requires AVC.
     * Offers user to automatically switch to AVC codec and start recording.
     */
    private void showCodecIncompatibilityDialog() {
        if (getContext() == null) return;

        AlertDialog codecDialog = new MaterialAlertDialogBuilder(getContext())
                .setTitle(getString(R.string.codec_hevc_incompatible_title))
                .setMessage(getString(R.string.codec_hevc_incompatible_message))
                .setPositiveButton(getString(R.string.codec_switch_and_record), (dialog, which) -> {
                    // Auto-switch codec to AVC
                    FLog.d(TAG, "User requested auto-switch from HEVC to AVC codec");
                    sharedPreferencesManager.sharedPreferences.edit()
                        .putString(Constants.PREF_VIDEO_CODEC, VideoCodec.AVC.toString())
                        .apply();
                    
                    // Show confirmation toast
                    Toast.makeText(
                        getContext(),
                        getString(R.string.codec_switched_to_h264),
                        Toast.LENGTH_SHORT
                    ).show();
                    
                    // Proceed with recording start
                    proceedWithRecordingStart();
                })
                .setNegativeButton(android.R.string.cancel, (dialog, which) -> {
                    FLog.d(TAG, "User cancelled recording due to codec incompatibility");
                    dialog.dismiss();
                })
                .setCancelable(true)
                .create();
        showTrackedDialog(codecDialog);
    }

    /**
     * Continue with recording start after codec validation passes.
     * Contains the actual recording initialization logic.
     */
    private void proceedWithRecordingStart() {
        if (!ensureRecordingHardwareSupported()) {
            FLog.w(TAG, "proceedWithRecordingStart blocked: required recording hardware missing");
            return;
        }
        // Force reset recording state if service is not running
        if (!isMyServiceRunning(RecordingService.class)) {
            recordingState = RecordingState.NONE;
        }

        boolean serviceRunning = isMyServiceRunning(RecordingService.class);
        boolean allowStartFromPreviewOnly =
            serviceRunning && isPreviewOnlyActive;
        // When recordingState is NONE the service is idle (or cleaning up) —
        // allow start regardless of isMyServiceRunning.
        if (serviceRunning && !allowStartFromPreviewOnly && recordingState != RecordingState.NONE) {
            FLog.w(
                TAG,
                "Start requested, but service appears to be already running or starting. Current state: " +
                recordingState
            );
            // Query the service for its actual state if unsure
            Intent queryIntent = new Intent(
                getContext(),
                RecordingService.class
            );
            queryIntent.setAction(
                Constants.BROADCAST_ON_RECORDING_STATE_REQUEST
            );
            ServiceStartPolicy.startRecordingAction(requireContext(), queryIntent);
            // UI should update based on the broadcast from the service
            return; // Don't try to start again if it might be running
        }

        // Show GPS warning banner if location-dependent watermark features are enabled but GPS is off
        updateGpsWarningBanner();

        Intent serviceIntent = new Intent(getContext(), RecordingService.class);
        serviceIntent.setAction(Constants.INTENT_ACTION_START_RECORDING);

        // Pass current torch state (from HomeFragment's perspective) to the service
        // The service will use this to set the initial FLASH_MODE in its CaptureRequest
        // if it starts successfully.
        serviceIntent.putExtra(
            Constants.INTENT_EXTRA_INITIAL_TORCH_STATE,
            isTorchOn
        );

        // Pass the surface if preview is enabled and surface is valid
        if (
            isPreviewEnabled &&
            textureViewSurface != null &&
            textureViewSurface.isValid()
        ) {
            serviceIntent.putExtra("SURFACE", textureViewSurface);
        } else {
            FLog.w(
                TAG,
                "Preview disabled or surface invalid. Service will start without preview surface."
            );
            serviceIntent.putExtra("SURFACE", (Surface) null); // Explicitly pass null
        }

        ServiceStartPolicy.startRecordingAction(requireContext(), serviceIntent);
        // UI state changes will be handled by broadcast receivers
        // setUIForRecordingActive(); // Move UI update to onRecordingStarted broadcast
        // receiver
    }

    // Inside HomeFragment.java

    /**
     * Helper method to disable buttons typically unavailable during
     * recording initiation, stopping transitions, or active recording/pausing.
     * Checks if views exist before modifying them.
     */
    private void disableInteractionButtons() {
        // log removed
        if (!isAdded() || getView() == null) {
            // Extra check for view availability
            FLog.w(
                TAG,
                "disableInteractionButtons: View not available, cannot disable buttons."
            );
            return;
        }
        try {
            // Null checks are crucial inside helper methods
            if (buttonStartStop != null) {
                buttonStartStop.setEnabled(false);
                // log removed
            } else FLog.w(
                TAG,
                "buttonStartStop is null in disableInteractionButtons"
            );

            if (buttonPauseResume != null) {
                buttonPauseResume.setEnabled(false);
                // log removed
            } else FLog.w(
                TAG,
                "buttonPauseResume is null in disableInteractionButtons"
            );

            if (buttonCamSwitch != null) {
                // Keep camera switch button ENABLED during recording for live switching
                buttonCamSwitch.setEnabled(true);
                // log removed
            } else FLog.w(
                TAG,
                "buttonCamSwitch is null in disableInteractionButtons"
            );

            // if (buttonTorchSwitch != null) {
            // buttonTorchSwitch.setEnabled(false); // Also disable torch during these
            // states
            // // log removed
            // } else FLog.w(TAG,"buttonTorchSwitch is null in disableInteractionButtons");

            // log removed
        } catch (Exception e) {
            // Catch potential NPE or other issues if views are somehow null unexpectedly
            FLog.e(TAG, "Error occurred while disabling interaction buttons", e);
        }
    }

    private void updateRecordingSurface() {
        SurfaceTexture surfaceTexture = textureView.getSurfaceTexture();

        Intent startIntent = new Intent(getActivity(), RecordingService.class);
        startIntent.setAction(Constants.INTENT_ACTION_CHANGE_SURFACE);

        if (surfaceTexture != null) {
            startIntent.putExtra("SURFACE", new Surface(surfaceTexture));
        }

        requireActivity().startService(startIntent);
    }

    private void startUpdatingClock() {
        if (clockUpdatesRunning) {
            return;
        }
        updateClockRunnable = new Runnable() {
            @Override
            public void run() {
                if (isAdded()) {
                    updateClock();
                    handlerClock.postDelayed(this, 1000);
                }
            }
        };
        clockUpdatesRunning = true;
        handlerClock.post(updateClockRunnable);
    }

    // Method to stop updating the clock
    private void stopUpdatingClock() {
        if (updateClockRunnable != null) {
            handlerClock.removeCallbacks(updateClockRunnable);
        }
        updateClockRunnable = null;
        clockUpdatesRunning = false;
    }

    private void setupClockClickListener() {
        if (cardClock != null) {
            cardClock.setClickable(true);
            cardClock.setFocusable(true);
            cardClock.setOnLongClickListener(null);
            cardClock.setOnClickListener(v -> {
                performHapticFeedback();
                showClockAppearanceDialog();
            });
        }
    }

    private void animatePressBounce(@NonNull View target, @Nullable Runnable endAction) {
        target.animate().cancel();
        AnimatorSet bounce = new AnimatorSet();
        ObjectAnimator scaleDownX = ObjectAnimator.ofFloat(target, "scaleX", 0.97f);
        ObjectAnimator scaleDownY = ObjectAnimator.ofFloat(target, "scaleY", 0.97f);
        scaleDownX.setDuration(50);
        scaleDownY.setDuration(50);
        ObjectAnimator scaleUpX = ObjectAnimator.ofFloat(target, "scaleX", 1.0f);
        ObjectAnimator scaleUpY = ObjectAnimator.ofFloat(target, "scaleY", 1.0f);
        scaleUpX.setDuration(70);
        scaleUpY.setDuration(70);
        bounce.play(scaleDownX).with(scaleDownY);
        bounce.play(scaleUpX).with(scaleUpY).after(scaleDownX);
        bounce.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                target.setScaleX(1f);
                target.setScaleY(1f);
                if (endAction != null) endAction.run();
            }
        });
        bounce.start();
    }

    private void addWobbleAnimation() {
        // Define the scale down and scale up values
        float scaleDown = 0.9f;
        float scaleUp = 1.0f;

        // Create animations for scaling down and scaling up
        AnimatorSet scaleDownSet = new AnimatorSet();
        scaleDownSet.playTogether(
            ObjectAnimator.ofFloat(cardClock, "scaleX", scaleDown),
            ObjectAnimator.ofFloat(cardClock, "scaleY", scaleDown)
        );
        scaleDownSet.setDuration(50); // Duration for scale down

        AnimatorSet scaleUpSet = new AnimatorSet();
        scaleUpSet.playTogether(
            ObjectAnimator.ofFloat(cardClock, "scaleX", scaleUp),
            ObjectAnimator.ofFloat(cardClock, "scaleY", scaleUp)
        );
        scaleUpSet.setDuration(70); // Duration for scale up

        AnimatorSet scaleBackSet = new AnimatorSet();
        scaleBackSet.playTogether(
            ObjectAnimator.ofFloat(cardClock, "scaleX", 1.0f),
            ObjectAnimator.ofFloat(cardClock, "scaleY", 1.0f)
        );
        scaleBackSet.setDuration(70); // Duration to snap back to original size

        // Start the animation sequence
        scaleDownSet.addListener(
            new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    // Start scaling up animation after scaling down
                    scaleUpSet.start();
                    performHapticFeedback();
                }
            }
        );

        scaleUpSet.addListener(
            new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    // Start scaling back to original size after scaling up
                    scaleBackSet.start();
                }
            }
        );

        // Start the sequence with scaling down
        scaleDownSet.start();
    }

    /** Arabic date style: the same three options, ids and strings as the clock widget setting. */
    private void showArabicDateFormatSheet() {
        final String resultKey = "home_clock_arabic_format";
        getParentFragmentManager().setFragmentResultListener(
                resultKey,
                getViewLifecycleOwner(),
                (key, bundle) -> {
                    if (bundle == null) return;
                    String selected = bundle.getString(
                            com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SELECTED_ID, null);
                    if (selected == null) return;
                    new com.fadcam.widgets.WidgetPreferences(requireContext())
                            .setArabicDateFormat(selected);
                    // The card re-renders on its next tick; the widget needs a nudge.
                    com.fadcam.widgets.ClockWidgetProvider.requestUpdate(requireContext());
                    handlerClock.postDelayed(this::showClockAppearanceDialog, 200);
                });

        String[] formats = {"FULL_ARABIC", "MONTH_ARABIC_NUMBERS_ENGLISH", "FULL_ENGLISH"};
        int[] titles = {
                R.string.arabic_date_full_arabic,
                R.string.arabic_date_month_arabic_numbers_english,
                R.string.arabic_date_full_english};
        int[] samples = {
                R.string.arabic_date_sample_full_arabic,
                R.string.arabic_date_sample_mixed,
                R.string.arabic_date_sample_english};
        ArrayList<com.fadcam.ui.picker.OptionItem> items = new ArrayList<>();
        for (int i = 0; i < formats.length; i++) {
            items.add(new com.fadcam.ui.picker.OptionItem(
                    formats[i], getString(titles[i]), getString(samples[i]),
                    null, R.drawable.ic_language, null));
        }
        com.fadcam.ui.picker.PickerBottomSheetFragment sheet =
                com.fadcam.ui.picker.PickerBottomSheetFragment.newInstance(
                        getString(R.string.arabic_date_format_title),
                        items,
                        new com.fadcam.widgets.WidgetPreferences(requireContext()).getArabicDateFormat(),
                        resultKey,
                        getString(R.string.arabic_date_format_description));
        sheet.show(getParentFragmentManager(), "home_arabic_date_format");
    }

    private void showClockAppearanceDialog() {
        if (!isAdded()) return;

        ArrayList<com.fadcam.ui.picker.OptionItem> items = new ArrayList<>();
        items.add(new com.fadcam.ui.picker.OptionItem(
                "clock_display",
                getString(R.string.home_clock_display_option),
                getString(R.string.home_clock_display_option_desc),
                null, null, R.drawable.ic_arrow_right, null, null, "schedule"));
        items.add(new com.fadcam.ui.picker.OptionItem(
                "clock_color",
                getString(R.string.home_clock_color_option),
                getString(R.string.home_clock_color_option_desc),
                null, null, R.drawable.ic_arrow_right, null, null, "palette"));
        items.add(new com.fadcam.ui.picker.OptionItem(
                "clock_hour_format",
                getString(R.string.home_clock_hour_format_option),
                getString(R.string.home_clock_hour_format_option_desc),
                null, null, R.drawable.ic_arrow_right, null, null, "schedule"));
        // Same stored preference the clock widget uses: one setting, two places it shows up.
        String arabicFormat = new com.fadcam.widgets.WidgetPreferences(requireContext())
                .getArabicDateFormat();
        items.add(new com.fadcam.ui.picker.OptionItem(
                "clock_arabic_format",
                getString(R.string.arabic_date_format_title),
                getString(com.fadcam.widgets.ArabicDateUtils.descriptionRes(arabicFormat)),
                null, R.drawable.ic_language, R.drawable.ic_arrow_right));

        getParentFragmentManager().setFragmentResultListener(
                CLOCK_CUSTOMIZE_RESULT_KEY,
                getViewLifecycleOwner(),
                (key, bundle) -> {
                    if (bundle == null) return;
                    String selected = bundle.getString(
                            com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SELECTED_ID,
                            "");
                    if ("clock_display".equals(selected)) {
                        showDisplayOptionsDialog();
                    } else if ("clock_color".equals(selected)) {
                        showClockColorChooserDialog();
                    } else if ("clock_hour_format".equals(selected)) {
                        showClockHourFormatSheet();
                    } else if ("clock_arabic_format".equals(selected)) {
                        showArabicDateFormatSheet();
                    }
                });

        com.fadcam.ui.picker.PickerBottomSheetFragment sheet =
                com.fadcam.ui.picker.PickerBottomSheetFragment.newInstanceGradient(
                        getString(R.string.home_clock_customize_title),
                        items,
                        null,
                        CLOCK_CUSTOMIZE_RESULT_KEY,
                        getString(R.string.home_clock_customize_helper),
                        true);
        Bundle args = sheet.getArguments();
        if (args != null) {
            args.putBoolean(com.fadcam.ui.picker.PickerBottomSheetFragment.ARG_HIDE_CHECK, true);
        }
        sheet.show(getParentFragmentManager(), "home_clock_customize_sheet");
    }

    private void showDisplayOptionsDialog() {
        if (!isAdded()) return;

        final String[] labels = {
            getString(R.string.dialog_clock_timeonly),
            getString(R.string.dialog_clock_englishtime),
            getString(R.string.dialog_clock_Islamic_calendar),
        };
        final String[] ids = {"clock_time_only", "clock_english", "clock_islamic"};
        int currentOption = getCurrentDisplayOption();
        String selectedId = ids[Math.max(0, Math.min(currentOption, ids.length - 1))];

        ArrayList<com.fadcam.ui.picker.OptionItem> items = new ArrayList<>();
        items.add(new com.fadcam.ui.picker.OptionItem(ids[0], labels[0], getString(R.string.home_clock_display_timeonly_desc), null, null, null, null, null, "schedule"));
        items.add(new com.fadcam.ui.picker.OptionItem(ids[1], labels[1], getString(R.string.home_clock_display_english_desc), null, null, null, null, null, "calendar_month"));
        items.add(new com.fadcam.ui.picker.OptionItem(ids[2], labels[2], getString(R.string.home_clock_display_islamic_desc), null, null, null, null, null, "event"));

        getParentFragmentManager().setFragmentResultListener(
                CLOCK_DISPLAY_RESULT_KEY,
                getViewLifecycleOwner(),
                (key, bundle) -> {
                    if (bundle == null) return;
                    String selected = bundle.getString(
                            com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SELECTED_ID,
                            ids[0]);
                    int which = Arrays.asList(ids).indexOf(selected);
                    if (which < 0) which = 0;
                    saveDisplayOption(which);
                    updateClock();
                });

        com.fadcam.ui.picker.PickerBottomSheetFragment sheet =
                com.fadcam.ui.picker.PickerBottomSheetFragment.newInstanceGradient(
                        getString(R.string.home_clock_display_option),
                        items,
                        selectedId,
                        CLOCK_DISPLAY_RESULT_KEY,
                        getString(R.string.home_clock_display_helper),
                        true);
        Bundle args = sheet.getArguments();
        if (args != null) {
            args.putBoolean(com.fadcam.ui.picker.PickerBottomSheetFragment.ARG_HIDE_CHECK, true);
        }
        sheet.show(getParentFragmentManager(), "home_clock_display_sheet");
    }

    private void showClockColorChooserDialog() {
        if (!isAdded()) return;

        String currentSelectedColorHex = sharedPreferencesManager.getClockCardColor();
        ArrayList<com.fadcam.ui.picker.OptionItem> items = new ArrayList<>();
        for (int i = 0; i < CLOCK_COLOR_HEX_VALUES.length; i++) {
            items.add(new com.fadcam.ui.picker.OptionItem(
                    CLOCK_COLOR_HEX_VALUES[i],
                    CLOCK_COLOR_NAMES[i],
                    getString(R.string.home_clock_color_choice_desc, CLOCK_COLOR_HEX_VALUES[i]),
                    Color.parseColor(CLOCK_COLOR_HEX_VALUES[i]),
                    null, null, null, null, null));
        }

        getParentFragmentManager().setFragmentResultListener(
                CLOCK_COLOR_RESULT_KEY,
                getViewLifecycleOwner(),
                (key, bundle) -> {
                    if (bundle == null) return;
                    String selectedColorHex = bundle.getString(
                            com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SELECTED_ID,
                            currentSelectedColorHex);
                    sharedPreferencesManager.setClockCardColor(selectedColorHex);
                    applyClockCardColor(selectedColorHex);

                    int selectedColor = Color.parseColor(selectedColorHex);
                    boolean isLightColor = isLightColor(selectedColor);
                    if (isLightColor) {
                        tvClock.setTextColor(Color.BLACK);
                        tvDateEnglish.setTextColor(Color.BLACK);
                        tvDateArabic.setTextColor(Color.BLACK);
                    } else {
                        tvClock.setTextColor(Color.WHITE);
                        tvDateEnglish.setTextColor(Color.WHITE);
                        tvDateArabic.setTextColor(Color.WHITE);
                    }
                    updateClock();
                });

        com.fadcam.ui.picker.PickerBottomSheetFragment sheet =
                com.fadcam.ui.picker.PickerBottomSheetFragment.newInstanceGradient(
                        getString(R.string.home_clock_color_option),
                        items,
                        currentSelectedColorHex,
                        CLOCK_COLOR_RESULT_KEY,
                        getString(R.string.home_clock_color_helper),
                        true);
        Bundle args = sheet.getArguments();
        if (args != null) {
            args.putBoolean(com.fadcam.ui.picker.PickerBottomSheetFragment.ARG_HIDE_CHECK, true);
        }
        sheet.show(getParentFragmentManager(), "home_clock_color_sheet");
    }

    private void showClockHourFormatSheet() {
        if (!isAdded()) return;

        ArrayList<com.fadcam.ui.picker.OptionItem> items = new ArrayList<>();
        items.add(new com.fadcam.ui.picker.OptionItem(
                CLOCK_HOUR_FORMAT_12,
                getString(R.string.home_clock_hour_format_12),
                getString(R.string.home_clock_hour_format_12_desc),
                null, null, null, null, null, "schedule"));
        items.add(new com.fadcam.ui.picker.OptionItem(
                CLOCK_HOUR_FORMAT_24,
                getString(R.string.home_clock_hour_format_24),
                getString(R.string.home_clock_hour_format_24_desc),
                null, null, null, null, null, "schedule"));

        String selectedId = getCurrentClockHourFormat();

        getParentFragmentManager().setFragmentResultListener(
                CLOCK_HOUR_FORMAT_RESULT_KEY,
                getViewLifecycleOwner(),
                (key, bundle) -> {
                    if (bundle == null) return;
                    String selected = bundle.getString(
                            com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SELECTED_ID,
                            CLOCK_HOUR_FORMAT_12);
                    saveClockHourFormat(selected);
                    updateClock();
                });

        com.fadcam.ui.picker.PickerBottomSheetFragment sheet =
                com.fadcam.ui.picker.PickerBottomSheetFragment.newInstanceGradient(
                        getString(R.string.home_clock_hour_format_option),
                        items,
                        selectedId,
                        CLOCK_HOUR_FORMAT_RESULT_KEY,
                        getString(R.string.home_clock_hour_format_helper),
                        true);
        Bundle args = sheet.getArguments();
        if (args != null) {
            args.putBoolean(com.fadcam.ui.picker.PickerBottomSheetFragment.ARG_HIDE_CHECK, true);
        }
        sheet.show(getParentFragmentManager(), "home_clock_hour_format_sheet");
    }

    /**
     * Determines if a color is light or dark.
     *
     * @param color The color to check
     * @return true if the color is light, false if dark
     */
    private boolean isLightColor(int color) {
        // Calculate the perceived brightness using the formula
        // (0.299*R + 0.587*G + 0.114*B)
        double brightness =
            (Color.red(color) * 0.299) +
            (Color.green(color) * 0.587) +
            (Color.blue(color) * 0.114);
        // If the brightness is greater than 160, consider it a light color
        return brightness > 160;
    }

    private int dpToPxInt(int dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }

    private boolean isLandscapeMode() {
        return getResources().getConfiguration().orientation
                == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
    }

    private int getCurrentDisplayOption() {
        return requireActivity()
            .getSharedPreferences("AppPreferences", Context.MODE_PRIVATE)
            .getInt("display_option", 2); // Default to "Everything"
    }

    private String getCurrentClockHourFormat() {
        return requireActivity()
            .getSharedPreferences("AppPreferences", Context.MODE_PRIVATE)
            .getString(Constants.PREF_HOME_CLOCK_HOUR_FORMAT, CLOCK_HOUR_FORMAT_12);
    }

    private void saveDisplayOption(int option) {
        SharedPreferences.Editor editor = requireActivity()
            .getSharedPreferences("AppPreferences", Context.MODE_PRIVATE)
            .edit();
        editor.putInt("display_option", option);
        editor.apply();
    }

    private void saveClockHourFormat(@NonNull String format) {
        SharedPreferences.Editor editor = requireActivity()
            .getSharedPreferences("AppPreferences", Context.MODE_PRIVATE)
            .edit();
        editor.putString(Constants.PREF_HOME_CLOCK_HOUR_FORMAT, format);
        editor.apply();
    }

    private void showOptionsAndAnimate() {
        addWobbleAnimation();
        showDisplayOptionsDialog();
    }

    // Method to update the clock and dates
    private void updateClock() {
        if (!isAdded()) return; // Prevent crash if fragment is not attached
        SharedPreferences prefs = requireActivity().getSharedPreferences(
            "AppPreferences",
            Context.MODE_PRIVATE
        );
        int displayOption = prefs.getInt("display_option", 2); // Default to "Everything"
        String hourFormatPref = prefs.getString(
            Constants.PREF_HOME_CLOCK_HOUR_FORMAT,
            CLOCK_HOUR_FORMAT_12
        );

        // Update the time
        SimpleDateFormat timeFormat = new SimpleDateFormat(
            CLOCK_HOUR_FORMAT_24.equals(hourFormatPref) ? "HH:mm" : "hh:mm a",
            DisplayLocale.get(getContext())
        );
        String currentTime = timeFormat.format(new Date());
        if (tvClock instanceof com.fadcam.ui.utils.AnimatedTextView) {
            ((com.fadcam.ui.utils.AnimatedTextView) tvClock).animateSlot(currentTime, 400);
        } else {
            tvClock.setText(currentTime);
        }

        // OPTIMIZATION: Cache color calculation (only recalculate every 1 second)
        // This reduces expensive isLightColor() calls from 1/sec to 0.001/sec
        long currentTime_ms = System.currentTimeMillis();
        int textColor = cachedClockTextColor;
        
        if (cardClock != null && (currentTime_ms - lastClockColorCalcTime) >= CLOCK_COLOR_CACHE_MS) {
            int backgroundColor = ((ColorStateList) cardClock.getCardBackgroundColor()).getDefaultColor();
            
            // Only recalculate if background color changed
            if (backgroundColor != lastClockBackgroundColor) {
                lastClockBackgroundColor = backgroundColor;
                boolean isLightBackground = isLightColor(backgroundColor);
                textColor = isLightBackground ? Color.BLACK : Color.WHITE;
                cachedClockTextColor = textColor;
                lastClockColorCalcTime = currentTime_ms;
            }
        } else if (cardClock == null) {
            // Fallback to theme-based coloring if card is null
            String currentTheme = sharedPreferencesManager.sharedPreferences.getString(
                com.fadcam.Constants.PREF_APP_THEME,
                Constants.DEFAULT_APP_THEME
            );
            if ("Crimson Bloom".equals(currentTheme)) {
                textColor = Color.WHITE;
            } else if ("Premium Gold".equals(currentTheme)) {
                textColor = Color.BLACK;
            } else {
                textColor = Color.WHITE;
            }
            cachedClockTextColor = textColor;
        }
        
        tvClock.setTextColor(textColor);
        tvDateEnglish.setTextColor(textColor);
        tvDateArabic.setTextColor(textColor);

        // Update the date in English
        // Use the locale's own field order (Arabic puts the day before the month) rather than
        // the English-shaped "EEE, MMM d" pattern, and let it pick native digits.
        SimpleDateFormat dateFormatEnglish = new SimpleDateFormat(
            android.text.format.DateFormat.getBestDateTimePattern(DisplayLocale.get(getContext()), "EdMMM"),
            DisplayLocale.get(getContext())
        );
        String currentDateEnglish = dateFormatEnglish.format(new Date());

        // Arabic (Hijri) date. Formatted from ArabicDateUtils' own Arabic month names and
        // numerals rather than a java.time formatter: the desugared java.time ships English-only
        // locale data, so a formatter built with Locale "ar" silently fell back to English month
        // names and Latin digits on the beta builds. The widget has always used this helper.
        String currentDateArabic = com.fadcam.widgets.ArabicDateUtils.getArabicDate(
                new com.fadcam.widgets.WidgetPreferences(requireContext()).getArabicDateFormat());

        // Set text visibility based on user choice
        String displayDateEnglish = displayOption == 1 || displayOption == 2 ? currentDateEnglish : "";
        String displayDateArabic = displayOption == 2 ? currentDateArabic : "";

        boolean showEnglish = displayOption == 1 || displayOption == 2;
        boolean showArabic = displayOption == 2;
        tvDateEnglish.setVisibility(showEnglish ? View.VISIBLE : View.GONE);
        tvDateArabic.setVisibility(showArabic ? View.VISIBLE : View.GONE);

        if (displayOption == 0) {
            tvClock.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, isLandscapeMode() ? 18f : 16f);
            tvClock.setPadding(0, 0, 0, 0);
        } else if (displayOption == 1) {
            tvClock.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, isLandscapeMode() ? 16f : 14f);
            tvClock.setPadding(0, 0, 0, 0);
        } else {
            tvClock.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, isLandscapeMode() ? 15f : 13f);
            tvClock.setPadding(0, 0, 0, 0);
        }

        if (layoutClockInner != null) {
            int horizontalPadding = dpToPxInt(4);
            int verticalPadding = displayOption == 0 ? dpToPxInt(4) : dpToPxInt(3);
            layoutClockInner.setPadding(
                    horizontalPadding,
                    verticalPadding,
                    horizontalPadding,
                    verticalPadding);
            layoutClockInner.setGravity(Gravity.CENTER_VERTICAL);
        }
        if (layoutClockContent != null) {
            layoutClockContent.setGravity(Gravity.CENTER_VERTICAL);
            int contentVerticalPadding = displayOption == 0 ? dpToPxInt(1) : 0;
            layoutClockContent.setPadding(0, contentVerticalPadding, 0, contentVerticalPadding);
            layoutClockContent.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        }

        if (tvDateEnglish instanceof com.fadcam.ui.utils.AnimatedTextView) {
            ((com.fadcam.ui.utils.AnimatedTextView) tvDateEnglish).animateSlot(displayDateEnglish, 400);
        } else {
            tvDateEnglish.setText(displayDateEnglish);
        }
        tvDateEnglish.setPadding(0, 0, 0, 0);
        tvDateEnglish.setSingleLine(true);
        tvDateEnglish.setEllipsize(null);
        tvDateEnglish.setHorizontallyScrolling(false);
        tvDateEnglish.setGravity(Gravity.START);

        if (tvDateArabic instanceof com.fadcam.ui.utils.AnimatedTextView) {
            ((com.fadcam.ui.utils.AnimatedTextView) tvDateArabic).animateSlot(displayDateArabic, 400);
        } else {
            tvDateArabic.setText(displayDateArabic);
        }
        tvDateArabic.setPadding(0, 0, 0, 0);
        tvDateArabic.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        tvDateArabic.setTextAlignment(View.TEXT_ALIGNMENT_TEXT_END);
        tvDateArabic.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        tvDateArabic.setTextDirection(View.TEXT_DIRECTION_RTL);
        ViewGroup.LayoutParams arabicParams = tvDateArabic.getLayoutParams();
        if (arabicParams instanceof LinearLayout.LayoutParams) {
            ((LinearLayout.LayoutParams) arabicParams).gravity = Gravity.END;
            tvDateArabic.setLayoutParams(arabicParams);
        }

        // Live max-duration countdown badge (runs on the same 1s tick).
        updateQuickTimerCountdown();
    }

    /**
     * Updates the timer quick-action value in real time:
     * - Idle (no active session): shows the configured limit (e.g. "5m", "1h 30m", "No limit").
     * - Recording: shows remaining time (e.g. "4:32") counting down, using the
     *   same paused-time-excluded elapsed calculation as the stats card.
     * - Paused: shows the FROZEN remaining time (dimmed) — never flashes back to
     *   the configured value during the pause/resume state transitions.
     * - Limit reached: shows "0:00" and keeps it until a new recording starts.
     */
    private void updateQuickTimerCountdown() {
        if (btnQuickTimer == null || btnQuickTimer.getVisibility() != View.VISIBLE) {
            return;
        }
        try {
            if (sharedPreferencesManager == null) {
                sharedPreferencesManager = SharedPreferencesManager.getInstance(requireContext());
            }
            long limitMs = sharedPreferencesManager.getMaximumRecordingDurationMs();
            // NOTE: the latch must NOT keep itself alive. Including quickCountdownSessionActive
            // here made the release branch unreachable once the latch was set, so the badge
            // counted down forever after a recording ended.
            boolean sessionActive = isRecording() || isPaused();
            if (!sessionActive || limitMs <= 0L) {
                boolean wasActive = quickCountdownSessionActive;
                quickCountdownSessionActive = false;
                // Repaint the static label only when LEAVING a countdown session.
                // Idle ticks skip it entirely — the label is refreshed by the
                // picker result listeners and the prefs change listener, so a
                // per-second repaint here would be pure wasted work.
                if (wasActive) {
                    refreshQuickTimerValue();
                }
                return;
            }

            // First tick of a fresh session (idle → countdown): render directly
            // so the static label (e.g. "1m") doesn't roll into "1:00" oddly;
            // subsequent ticks use the slot animation.
            boolean wasQuickCountdownActive = quickCountdownSessionActive;

            // Freeze the countdown across pause/resume transitions: once a session
            // is seen, stay in countdown mode until the recording fully stops.
            quickCountdownSessionActive = true;

            // Same elapsed-recording-time math as the stats card (excludes paused time).
            long elapsedMs = 0L;
            if (recordingStartTime > 0L) {
                long anchorTime = (isPaused() && recordingPauseStartedAt > 0L)
                        ? recordingPauseStartedAt
                        : SystemClock.elapsedRealtime();
                elapsedMs = Math.max(0L,
                        anchorTime - recordingStartTime - recordingAccumulatedPausedDurationMs);
            }
            long remainingMs = Math.max(0L, limitMs - elapsedMs);
            long remainingSec = (remainingMs + 999L) / 1000L;
            String text = formatCountdown(remainingSec);
            if (tvQuickTimerValue != null) {
                // Active recording: accent color; last 10s: red pulse; paused: dimmed.
                int color;
                if (isPaused()) {
                    color = 0xFF9E9E9E;
                } else if (remainingSec <= 10L) {
                    color = 0xFFFF5252;
                } else {
                    color = 0xFFFFD54F;
                }
                tvQuickTimerValue.setTextColor(color);
                // Slot-machine roll, same as the elapsed display: only the
                // changed digit animates (slides down as the countdown shrinks).
                if (tvQuickTimerValue instanceof com.fadcam.ui.utils.AnimatedTextView) {
                    com.fadcam.ui.utils.AnimatedTextView animated =
                            (com.fadcam.ui.utils.AnimatedTextView) tvQuickTimerValue;
                    if (wasQuickCountdownActive) {
                        animated.animateSlotDown(text, 350);
                    } else {
                        // Fresh session: jump to the value (no odd roll from the
                        // static configured label).
                        animated.cancelAnimation();
                        animated.setText(text);
                    }
                } else {
                    tvQuickTimerValue.setText(text);
                }
                boolean pulse = !isPaused() && remainingSec <= 10L && remainingSec > 0L;
                float targetScale = pulse && (System.currentTimeMillis() / 500L) % 2L == 0L
                        ? 1.25f : 1.0f;
                if (tvQuickTimerValue.getScaleX() != targetScale) {
                    tvQuickTimerValue.animate().scaleX(targetScale).scaleY(targetScale)
                            .setDuration(180L).start();
                }
            }
        } catch (Exception e) {
            FLog.w(TAG, "Failed to update quick timer countdown", e);
        }
    }

    /** True while a recording session with an active max-duration countdown is running. */
    private boolean quickCountdownSessionActive = false;

    /** Formats remaining seconds as m:ss (or h:mm:ss above one hour). */
    private String formatCountdown(long totalSeconds) {
        long h = totalSeconds / 3600;
        long m = (totalSeconds % 3600) / 60;
        long s = totalSeconds % 60;
        if (h > 0) {
            return h + ":" + (m < 10 ? "0" : "") + m + ":" + (s < 10 ? "0" : "") + s;
        }
        return m + ":" + (s < 10 ? "0" : "") + s;
    }

    /**
     * Update storage info and timer displays.
     * Changed from private to protected to allow FadRecHomeFragment to override with screen recording logic.
     */
    protected void updateStorageInfo() {
        // NOTE: Logging here is minimized to reduce spam during 1s update loop in startUpdatingInfo()

        // -----------

        // Step 1: Try to use cached storage info for instant display
        StorageInfoCache.StorageInfo cachedInfo =
            StorageInfoCache.getCachedStorageInfo();
        if (cachedInfo != null) {
            // Silent - called every 1 second during recording; no frequent logging
            updateStorageUiWithCachedInfo(cachedInfo);
            return;
        }

        // Step 2: Calculate fresh storage info in background to avoid blocking UI
        if (executorService == null || executorService.isShutdown()) {
            executorService = Executors.newSingleThreadExecutor();
        }

        executorService.submit(() -> {
            try {
                // Calculate fresh storage information
                StorageInfoCache.StorageInfo storageInfo =
                    StorageInfoCache.calculateAndCacheStorageInfo(
                        requireContext(),
                        sharedPreferencesManager
                    );

                // Update UI on main thread
                if (getActivity() != null) {
                    getActivity().runOnUiThread(() ->
                        updateStorageUiWithCachedInfo(storageInfo)
                    );
                }
            } catch (Exception e) {
                FLog.e(TAG, "Error calculating storage info", e);
            }
        });

    }

    protected boolean suppressDefaultCameraRowUpdates() {
        return false;
    }

    protected boolean suppressDefaultTimeLeftRowUpdates() {
        return false;
    }

    protected boolean suppressDefaultElapsedRowUpdates() {
        return false;
    }

    protected boolean usesModeSpecificPreviewBehavior() {
        return false;
    }

    @StringRes
    protected int getPreviewEnableHintResId() {
        return R.string.preview_enable_hint;
    }

    /**
     * Allows mode-specific fragments to intercept preview long-press without
     * forking the entire HomeFragment preview interaction flow.
     */
    protected boolean handleModeSpecificPreviewLongPress() {
        return false;
    }

    protected void updateModeSpecificPreviewVisibility() {
    }

    protected void onModeSpecificPreviewSurfaceChanged(@Nullable Surface surface, int width, int height) {
    }

    protected boolean isModePausedForElapsedAppearance() {
        return isPaused();
    }

    protected boolean isModeRecordingForElapsedAppearance() {
        return isRecording();
    }

    protected void refreshElapsedHeroAppearance() {
        updateElapsedHeroAppearance();
    }

    protected void requestAnimateNextPreviewTransition() {
        animateNextPreviewTransition = true;
    }

    protected boolean consumeAnimateNextPreviewTransition() {
        boolean shouldAnimate = animateNextPreviewTransition;
        animateNextPreviewTransition = false;
        return shouldAnimate;
    }

    protected void setPreviewOpenAnimating(boolean animating) {
        isPreviewOpenAnimating = animating;
    }

    protected void setPreviewCloseAnimating(boolean animating) {
        isPreviewCloseAnimating = animating;
    }

    protected void setPendingPreviewReveal(boolean pending) {
        pendingIrisOpenReveal = pending;
    }

    protected void runHomeAvatarState(boolean enabled, boolean animate) {
        applyHomeAvatarState(enabled, animate);
    }

    protected void runHintVisibilityAnimated(boolean show) {
        setHintVisibilityAnimated(show);
    }

    protected void runIrisOpenReveal() {
        performIrisOpenReveal();
    }

    /**
     * Updates storage UI with cached storage information for instant display
     */
    private void updateStorageUiWithCachedInfo(
        StorageInfoCache.StorageInfo storageInfo
    ) {
        // Check if fragment is still attached to context
        if (!isAdded()) {
            return;
        }

        // Calculate elapsed time and estimates
        long elapsedTime = 0;
        long estimatedBytesUsed = 0;

        if (isRecording() || isPaused()) {
            if (recordingStartTime > 0L) {
                long anchorTime = (isPaused() && recordingPauseStartedAt > 0L)
                    ? recordingPauseStartedAt
                    : SystemClock.elapsedRealtime();
                elapsedTime = Math.max(
                    0,
                    anchorTime - recordingStartTime - recordingAccumulatedPausedDurationMs
                );
                // Verbose timer logging removed - called too frequently (every 1s during recording)
            } else {
                elapsedTime = 0;
            }

            // Calculate estimated bytes used during recording
            long effectiveBitrate = 0;
            try {
                long videoComponent =
                    sharedPreferencesManager.getCurrentBitrate();
                long audioComponent =
                    sharedPreferencesManager.getAudioBitrate();
                effectiveBitrate = videoComponent + audioComponent;
            } catch (Exception ex) {
                try {
                    long videoComponent = videoBitrate > 0
                        ? videoBitrate
                        : Utils.estimateBitrate(
                            sharedPreferencesManager.getCameraResolution(),
                            sharedPreferencesManager.getVideoFrameRate()
                        );
                    long audioComponent =
                        sharedPreferencesManager.getAudioBitrate();
                    effectiveBitrate = videoComponent + audioComponent;
                } catch (Exception ignore) {
                    effectiveBitrate = 0;
                }
            }

            if (elapsedTime > 0 && effectiveBitrate > 0) {
                estimatedBytesUsed = (elapsedTime * effectiveBitrate) / 8000;
                estimatedBytesUsed = Math.min(
                    estimatedBytesUsed,
                    storageInfo.availableBytes
                );
            }

            videoBitrate = Math.max(
                0,
                effectiveBitrate - sharedPreferencesManager.getAudioBitrate()
            );
        }
        // Note: Do NOT reset recordingStartTime here!
        // Only service broadcasts should set this value.
        // Resetting here causes race condition during orientation changes.

        // Adjust available bytes for recording
        long adjustedAvailable;
        if (isRecording() || isPaused()) {
            // Check if streaming is active in STREAM_ONLY mode - if so, don't deduct estimated bytes
            boolean isStreamOnlyMode = false;
            try {
                boolean serverActive = com.fadcam.FeatureRegistry.streaming().isStreamingEnabled();
                com.fadcam.StreamingMode mode =
                    sharedPreferencesManager.getStreamingMode();
                isStreamOnlyMode = serverActive &&
                    (mode == com.fadcam.StreamingMode.STREAM_ONLY);
            } catch (Exception e) {
                FLog.e(TAG, "Error checking streaming mode for storage calculation", e);
            }
            adjustedAvailable = isStreamOnlyMode
                ? storageInfo.availableBytes
                : storageInfo.availableBytes - estimatedBytesUsed;
        } else {
            adjustedAvailable = storageInfo.availableBytes;
        }

        // Skip subtracting if using custom removable storage that can't be probed
        if (
            storageInfo.usingCustomStorage &&
            !storageInfo.customIsOnPrimary &&
            adjustedAvailable < 0
        ) {
            adjustedAvailable = storageInfo.availableBytes;
            FLog.d(
                TAG,
                "updateStorageInfo: Skipping estimated bytes subtraction for removable custom storage"
            );
        }

        adjustedAvailable = Math.max(0, adjustedAvailable);
        double gbAvailable = Math.max(
            0,
            adjustedAvailable / (1024.0 * 1024.0 * 1024.0)
        );
        double gbTotal = storageInfo.getTotalGB();

        // calculation)-----------
        // Calculate remaining recording time - only when recording is active
        long remainingTime = 0;
        long days = 0,
            hours = 0,
            minutes = 0,
            seconds = 0;

        if (isRecording() || isPaused()) {
            // Only calculate remaining time when recording is active
            long audioBps = 0;
            try {
                audioBps = sharedPreferencesManager.getAudioBitrate();
            } catch (Exception ignore) {}
            long effectiveForRemaining =
                Math.max(0L, videoBitrate) + Math.max(0L, audioBps);
            if (effectiveForRemaining > 0) {
                remainingTime = (adjustedAvailable * 8) / effectiveForRemaining;
            }
            remainingTime = Math.max(0, remainingTime);

            // Calculate time components
            days = remainingTime / (24 * 3600);
            hours = (remainingTime % (24 * 3600)) / 3600;
            minutes = (remainingTime % 3600) / 60;
            seconds = remainingTime % 60;
        }
        // When not recording, all time components remain 0 (showing 00:00)
        // calculation)-----------

        long elapsedSecondsTotal = elapsedTime / 1000;
        long elapsedDays = elapsedSecondsTotal / (24 * 3600);
        long elapsedHours = (elapsedSecondsTotal % (24 * 3600)) / 3600;
        long elapsedMinutes = (elapsedSecondsTotal % 3600) / 60;
        long elapsedSeconds = elapsedSecondsTotal % 60;

        // Prepare UI data
        android.util.Size selectedRes =
            sharedPreferencesManager.getCameraResolution();
        int selectedFps = sharedPreferencesManager.getVideoFrameRate();
        long selectedBitrate;
        try {
            boolean customMode =
                sharedPreferencesManager.sharedPreferences.getBoolean(
                    "bitrate_mode_custom",
                    false
                );
            if (customMode) {
                int customKbps =
                    sharedPreferencesManager.sharedPreferences.getInt(
                        "bitrate_custom_value",
                        16000
                    );
                selectedBitrate = (long) customKbps * 1000L;
            } else {
                selectedBitrate = Utils.estimateBitrate(
                    selectedRes,
                    selectedFps
                );
            }
        } catch (Exception e) {
            selectedBitrate = Utils.estimateBitrate(selectedRes, selectedFps);
        }
        String selectedEstimate = getRecordingTimeEstimate(
            adjustedAvailable,
            selectedBitrate
        );

        String cameraLabel = "";
        try {
            com.fadcam.CameraType camType =
                sharedPreferencesManager.getCameraSelection();
            if (camType == com.fadcam.CameraType.FRONT) {
                cameraLabel = getString(R.string.mainpage_camera_front);
            } else if (camType.isDual()) {
                cameraLabel = getString(R.string.button_settings_cam_dual);
            } else {
                cameraLabel = getString(R.string.mainpage_camera_back);
            }
        } catch (Exception ignored) {
            cameraLabel = "";
        }

        final String finalCameraLabel = cameraLabel;
        final String qualityText = getResolutionDisplayName(selectedRes);
        final String fpsText = String.format(
            DisplayLocale.get(getContext()),
            getString(R.string.home_fps_format),
            selectedFps
        );

        // Get orientation setting
        String orientationText = "";
        try {
            String stored = sharedPreferencesManager.getVideoOrientation();
            String orientation = SharedPreferencesManager.resolveShape(stored, requireContext());
            String resolvedLabel;
            if (SharedPreferencesManager.isInvertedOrientation(stored)) {
                resolvedLabel = getString(
                        SharedPreferencesManager.isLandscapeOrientation(orientation)
                                ? R.string.home_orientation_landscape_inverted
                                : R.string.home_orientation_portrait_inverted);
            } else if (SharedPreferencesManager.isLandscapeOrientation(orientation)) {
                resolvedLabel = getString(R.string.home_orientation_landscape);
            } else {
                resolvedLabel = getString(R.string.home_orientation_portrait);
            }
            if (SharedPreferencesManager.ORIENTATION_AUTO.equals(stored)) {
                // Show what Auto resolves to right now, so the row is never ambiguous.
                orientationText = getString(R.string.home_orientation_auto_value, resolvedLabel);
            } else {
                orientationText = resolvedLabel;
            }
        } catch (Exception ignored) {
            orientationText = getString(R.string.home_orientation_portrait); // Default fallback
        }

        final String cameraSubtitle =
            qualityText + " • " + fpsText + " • " + orientationText;

        Locale displayLocale = DisplayLocale.get(getContext());
        Locale numberFormatLocale = (displayLocale != null &&
                "fr".equalsIgnoreCase(displayLocale.getLanguage()))
            ? Locale.US
            : displayLocale;
        // The unit appears once, after the total ("1.13 / 229.08 GB"). When the total is
        // hidden there is nothing else to carry it, so the available value keeps its own.
        String storageUnit = String.format(numberFormatLocale,
                getString(R.string.home_storage_format), gbTotal > 0d ? 1.0 : 0.0);
        // Everything after the number, e.g. " GB" / " غيغابايت" / " ГБ".
        unitSuffix = storageUnit.replaceAll("^[0-9.,]+", "");
        final String unitSuffixForRow = unitSuffix;
        final String availableSpace = String.format(numberFormatLocale, "%.2f", gbAvailable);
        final String availableSpaceWithUnit = String.format(
            numberFormatLocale,
            getString(R.string.home_storage_format),
            gbAvailable
        );
        final float availableFraction = gbTotal > 0d
            ? (float) Math.max(0d, Math.min(1d, gbAvailable / gbTotal))
            : 0f;
        final boolean showLiveRemaining = isRecording() || isPaused();
        final String finalTimeLeftText;
        if (showLiveRemaining) {
            // Check if streaming is active in STREAM_ONLY mode - if so, show "Unlimited"
            boolean isStreamOnlyMode = false;
            try {
                boolean serverActive = com.fadcam.FeatureRegistry.streaming().isStreamingEnabled();
                com.fadcam.StreamingMode mode =
                    sharedPreferencesManager.getStreamingMode();
                isStreamOnlyMode = serverActive &&
                    (mode == com.fadcam.StreamingMode.STREAM_ONLY);
            } catch (Exception e) {
                FLog.e(TAG, "Error checking streaming mode in camera recording UI", e);
            }
            finalTimeLeftText = isStreamOnlyMode ? "Unlimited" : formatRemainingTime(days, hours, minutes, seconds);
        } else {
            finalTimeLeftText = selectedEstimate;
        }
        final String elapsedTimeText = buildElapsedDisplayText(elapsedTime);
        latestElapsedDisplay = elapsedTimeText;

        // Capture final value for lambda (lambda variables must be final or effectively final)
        final long elapsedTimeMillis = elapsedTime;

        // Update UI on main thread
        if (getActivity() != null) {
            getActivity().runOnUiThread(() -> {
                    boolean animateCameraRow = cameraRowUiInitialized;
                    if (!suppressDefaultCameraRowUpdates()) {
                        // Camera row
                        if (tvCameraTitle != null) {
                            String oldCamTitle = tvCameraTitle.getText() != null ? tvCameraTitle.getText().toString() : "";
                            if (!oldCamTitle.equals(finalCameraLabel)) {
                                if (animateCameraRow && tvCameraTitle instanceof com.fadcam.ui.utils.AnimatedTextView) {
                                    ((com.fadcam.ui.utils.AnimatedTextView) tvCameraTitle).animateSlotFull(finalCameraLabel, 400);
                                } else {
                                    tvCameraTitle.setText(finalCameraLabel);
                                }
                            }
                        }
                        if (tvCameraSubtitle != null) {
                            String oldCamSub = tvCameraSubtitle.getText() != null ? tvCameraSubtitle.getText().toString() : "";
                            if (!oldCamSub.equals(cameraSubtitle)) {
                                if (animateCameraRow && tvCameraSubtitle instanceof com.fadcam.ui.utils.AnimatedTextView) {
                                    ((com.fadcam.ui.utils.AnimatedTextView) tvCameraSubtitle).animateSlotFull(cameraSubtitle, 400);
                                } else {
                                    tvCameraSubtitle.setText(cameraSubtitle);
                                }
                            }
                        }
    
                        // Update camera icon
                        try {
                            com.fadcam.CameraType camType =
                                sharedPreferencesManager.getCameraSelection();
                            if (ivCameraIcon != null) {
                                // Front and back each have their own mark; a dual-camera
                                // session shows the back one, since that is the primary
                                // lens. The drawable is swapped, never tinted, because the
                                // artwork is full colour.
                                int newIconRes = camType == com.fadcam.CameraType.FRONT
                                        ? R.drawable.ic_camera_front
                                        : R.drawable.ic_camera_back;
                                if (ivCameraIcon.getTag(R.id.ivCameraIcon) == null
                                        || (int) ivCameraIcon.getTag(R.id.ivCameraIcon) != newIconRes) {
                                    ivCameraIcon.setImageResource(newIconRes);
                                    ivCameraIcon.setTag(R.id.ivCameraIcon, newIconRes);
                                }
                            }
                        } catch (Exception ignored) {}
                    }
                    cameraRowUiInitialized = true;


                    // Time-left row
                    if (!suppressDefaultTimeLeftRowUpdates()) {
                        if (tvEstimateTitle != null) {
                            String oldEstimate = tvEstimateTitle.getText() != null ? tvEstimateTitle.getText().toString() : "";
                            if (!oldEstimate.equals(finalTimeLeftText)) {
                                if (tvEstimateTitle instanceof com.fadcam.ui.utils.AnimatedTextView) {
                                    // Check if the format (units) changed (e.g., "59m 59s" -> "1h 0m 0s")
                                    // If format changed, use full animation; otherwise use differential
                                    boolean formatChanged = hasTimeUnitFormatChanged(oldEstimate, finalTimeLeftText);
                                    if (formatChanged) {
                                        ((com.fadcam.ui.utils.AnimatedTextView) tvEstimateTitle).animateSlotFullDown(finalTimeLeftText, 400);
                                    } else {
                                        ((com.fadcam.ui.utils.AnimatedTextView) tvEstimateTitle).animateSlotDown(finalTimeLeftText, 400);
                                    }
                                } else {
                                    tvEstimateTitle.setText(finalTimeLeftText);
                                }
                            }
                        }
                        if (tvEstimateSubtitle != null) tvEstimateSubtitle.setText(
                            getString(R.string.recording_time_left)
                        );
                        applyTimeLeftAccentPreference();
                    }

                    // Space row — value only on tvSpaceTitle, static total on tvSpaceTotal.
                    // Available space decreases during recording, so we animate DOWN.
                    // The unit lives on the total ("1.13 / 229.08 GB"); if the total is hidden
                    // it moves back onto the available value so the row never loses its unit.
                    boolean totalVisible = sharedPreferencesManager == null
                            || sharedPreferencesManager.sharedPreferences.getBoolean(
                                    Constants.PREF_HOME_STORAGE_SHOW_TOTAL, true);
                    final String spaceValue = totalVisible ? availableSpace : availableSpaceWithUnit;
                    if (tvSpaceTitle != null) {
                        String oldSpaceValue = tvSpaceTitle.getText() != null ? tvSpaceTitle.getText().toString() : "";
                        if (!oldSpaceValue.equals(spaceValue)) {
                            if (tvSpaceTitle instanceof com.fadcam.ui.utils.AnimatedTextView) {
                                ((com.fadcam.ui.utils.AnimatedTextView) tvSpaceTitle).animateSlotDown(spaceValue, 400);
                            } else {
                                tvSpaceTitle.setText(spaceValue);
                            }
                        }
                    }
                    if (tvSpaceTotal != null) {
                        // Show static "/ XX.X GB" — set once, never animate. The localized unit
                        // is appended rather than hardcoded, so FR/RU/AR do not read "GB".
                        String totalStr = String.format(numberFormatLocale, "/ %.2f", gbTotal)
                                + unitSuffixForRow;
                        tvSpaceTotal.setText(totalStr);
                    }
                    applyStorageTotalVisibilityPreference();
                    if (tvSpaceSubtitle != null) {
                        String newSubtitle = getString(R.string.storage_available_space);
                        if (tvSpaceSubtitle instanceof com.fadcam.ui.utils.AnimatedTextView) {
                            ((com.fadcam.ui.utils.AnimatedTextView) tvSpaceSubtitle).animateSlot(newSubtitle, 400);
                        } else {
                            tvSpaceSubtitle.setText(newSubtitle);
                        }
                    }
                    if (storageProgressRing != null) {
                        storageProgressRing.setProgress(availableFraction);
                    }
                    applyStorageIndicatorStylePreference();

                    if (!suppressDefaultElapsedRowUpdates()) {
                        renderElapsedDisplay(elapsedTimeText, true);
                    }
                    if (!suppressDefaultElapsedRowUpdates()) {
                        updateStartStopButtonForFoldedState();
                    }

                });
        }
    }

    /**
     * Transitions the Start/Stop button between states.
     *
     * <p>The button icon and background tint are applied immediately via {@code applyChanges}.
     * If the button is an {@link com.fadcam.ui.utils.AnimatedMaterialButton}, the text label
     * animates with a slot-machine slide.  Otherwise {@link MaterialButton#setText} is called
     * directly.
     *
     * @param button       The target button.
     * @param newText      New label text.
     * @param applyChanges Runnable that sets icon, backgroundTint, enabled state, etc.
     * @param slideUp      {@code true} → label slides UP (Start → Stop); {@code false} → DOWN.
     */
    protected void applyButtonTransition(
            @NonNull MaterialButton button,
            @NonNull CharSequence newText,
            @Nullable android.graphics.drawable.Drawable newIcon,
            @NonNull Runnable applyOtherChanges) {
        // State-sync paths should be deterministic and non-animated. These methods run during
        // lifecycle restores, service callbacks, and tab switches; animating here causes the
        // play/stop icon to blink when returning to Home even though the user did not click.
        applyOtherChanges.run();
        if (button instanceof com.fadcam.ui.utils.AnimatedMaterialButton) {
            ((com.fadcam.ui.utils.AnimatedMaterialButton) button).cancelAnimation();
        }
        if (newIcon != null || button.getIcon() != null) {
            button.setIcon(newIcon);
        }
        button.setText(newText);
    }

    protected void animateButtonTransition(
            @NonNull MaterialButton button,
            @NonNull CharSequence newText,
            @Nullable android.graphics.drawable.Drawable newIcon,
            @NonNull Runnable applyOtherChanges,
            boolean slideUp) {
        applyOtherChanges.run();

        Drawable currentIcon = button.getIcon();
        boolean iconChanged = !areEquivalentDrawables(currentIcon, newIcon);

        if (button instanceof com.fadcam.ui.utils.AnimatedMaterialButton) {
            com.fadcam.ui.utils.AnimatedMaterialButton animated =
                    (com.fadcam.ui.utils.AnimatedMaterialButton) button;
            if (iconChanged) {
                animated.animateIcon(newIcon, 300);
            }
            CharSequence current = animated.getText();
            if (current == null || !current.toString().equals(newText.toString())) {
                if (slideUp) {
                    animated.animateSlotFull(newText, 300);
                } else {
                    animated.animateSlotFullDown(newText, 300);
                }
            }
        } else {
            if (iconChanged) {
                button.setIcon(newIcon);
            }
            button.setText(newText);
        }
    }

    private boolean areEquivalentDrawables(@Nullable Drawable current, @Nullable Drawable next) {
        if (current == next) {
            return true;
        }
        if (current == null || next == null) {
            return false;
        }

        Drawable.ConstantState currentState = current.getConstantState();
        Drawable.ConstantState nextState = next.getConstantState();
        if (currentState != null && nextState != null) {
            return currentState.equals(nextState);
        }

        return current.getClass().equals(next.getClass())
                && current.getIntrinsicWidth() == next.getIntrinsicWidth()
                && current.getIntrinsicHeight() == next.getIntrinsicHeight();
    }

    private String formatRemainingTime(
        long days,
        long hours,
        long minutes,
        long seconds
    ) {
        // Durations read left-to-right even in RTL layouts, but the digits follow the UI
        // language, so "13m 12s" becomes "١٣m ١٢s" in Arabic.
        // Durations read left-to-right in every language, but both the digits and the
        // unit letters follow the UI language: Arabic shows "١س ٩د" rather than "1h 9m".
        StringBuilder remainingTime = new StringBuilder();
        if (days > 0) {
            remainingTime.append(durationPart(days, R.string.duration_unit_days)).append(' ');
        }
        if (hours > 0) {
            remainingTime.append(durationPart(hours, R.string.duration_unit_hours)).append(' ');
        }
        if (minutes > 0) {
            remainingTime.append(durationPart(minutes, R.string.duration_unit_minutes)).append(' ');
        }
        if (seconds > 0 || remainingTime.length() == 0) {
            remainingTime.append(durationPart(seconds, R.string.duration_unit_seconds));
        }
        return remainingTime.toString().trim();
    }

    /** One duration component: localized digits plus the localized unit letter. */
    private String durationPart(long value, int unitRes) {
        return DisplayLocale.digits(String.valueOf(value), getContext()) + getString(unitRes);
    }

    protected String buildElapsedDisplayText(long elapsedTimeMs) {
        if (sharedPreferencesManager != null && isElapsedDigitalDisplayMode()) {
            return formatElapsedDigitalTime(elapsedTimeMs);
        }

        long totalSeconds = Math.max(0L, elapsedTimeMs) / 1000L;
        long days = totalSeconds / (24 * 3600);
        long hours = (totalSeconds % (24 * 3600)) / 3600;
        long minutes = (totalSeconds % 3600) / 60;
        long seconds = totalSeconds % 60;
        return formatRemainingTime(days, hours, minutes, seconds);
    }

    /**
     * Detects if the time format (unit set) has changed between two time strings.
     * Examples: "59m 59s" -> "1h 0m 0s" has format change (units went from m,s to h,m,s).
     * "30m 15s" -> "25m 10s" does NOT have format change (units stay m,s).
     */
    protected boolean hasTimeUnitFormatChanged(String oldText, String newText) {
        java.util.regex.Pattern unitPattern = java.util.regex.Pattern.compile("\\p{L}+");
        java.util.regex.Matcher oldMatcher = unitPattern.matcher(oldText);
        java.util.regex.Matcher newMatcher = unitPattern.matcher(newText);
        
        StringBuilder oldUnits = new StringBuilder();
        while (oldMatcher.find()) {
            oldUnits.append(oldMatcher.group());
        }
        
        StringBuilder newUnits = new StringBuilder();
        while (newMatcher.find()) {
            newUnits.append(newMatcher.group());
        }
        
        return !oldUnits.toString().equals(newUnits.toString());
    }

    private String formatElapsedDigitalTime(long elapsedTimeMs) {
        long totalSeconds = Math.max(0L, elapsedTimeMs) / 1000L;
        long totalHours = totalSeconds / 3600L;
        long minutes = (totalSeconds % 3600L) / 60L;
        long seconds = totalSeconds % 60L;
        if (totalHours > 0) {
            return String.format(DisplayLocale.get(getContext()), "%02d:%02d:%02d", totalHours, minutes, seconds);
        }
        return String.format(DisplayLocale.get(getContext()), "%02d:%02d", minutes, seconds);
    }

    protected boolean isElapsedCompactDisplayMode() {
        if (sharedPreferencesManager == null) {
            return true;
        }
        String mode = sharedPreferencesManager.sharedPreferences.getString(
                Constants.PREF_HOME_ELAPSED_DISPLAY_MODE,
                ELAPSED_DISPLAY_COMPACT_INLINE);
        return !ELAPSED_DISPLAY_DIGITAL.equals(mode);
    }

    protected boolean isElapsedDigitalDisplayMode() {
        if (sharedPreferencesManager == null) {
            return false;
        }
        return ELAPSED_DISPLAY_DIGITAL.equals(
                sharedPreferencesManager.sharedPreferences.getString(
                        Constants.PREF_HOME_ELAPSED_DISPLAY_MODE,
                        ELAPSED_DISPLAY_COMPACT_INLINE));
    }

    protected boolean isElapsedTimerDisplayText(@Nullable CharSequence text) {
        if (text == null) {
            return false;
        }
        String value = text.toString().trim();
        // \p{Nd} because Arabic-Indic digits are decimal digits too; \d alone would stop
        // recognising the timer once the UI is in Arabic.
        return value.matches("\\p{Nd}+(?::\\p{Nd}{2}){1,2}")
                || value.matches("\\p{Nd}+\\p{L}+(?:\\s+\\p{Nd}+\\p{L}+)*$");
    }

    private boolean shouldAnimateElapsedTransition(String previous, String next) {
        if (previous.equals(next)) {
            return false;
        }
        if (previous.trim().isEmpty() || next.trim().isEmpty()) {
            return false;
        }
        return true;
    }

    protected void renderElapsedDisplay(String elapsedTimeText, boolean allowAnimation) {
        syncElapsedDisplayModeViews();

        if (!isElapsedDigitalDisplayMode() && viewElapsedCompact != null) {
            String oldElapsed = viewElapsedCompact.getDisplayText() != null
                    ? viewElapsedCompact.getDisplayText().toString()
                    : "";
            boolean animate = allowAnimation && shouldAnimateElapsedTransition(oldElapsed, elapsedTimeText);
            viewElapsedCompact.setElapsedText(elapsedTimeText, animate);
        } else if (tvElapsedTitle != null) {
            String oldElapsed = tvElapsedTitle.getText() != null
                    ? tvElapsedTitle.getText().toString()
                    : "";
            boolean animate = allowAnimation && shouldAnimateElapsedTransition(oldElapsed, elapsedTimeText);
            if (tvElapsedTitle instanceof com.fadcam.ui.utils.AnimatedTextView) {
                com.fadcam.ui.utils.AnimatedTextView animated =
                        (com.fadcam.ui.utils.AnimatedTextView) tvElapsedTitle;
                if (animate) {
                    // Use differential animation so only the changed digit animates
                    animated.animateSlot(elapsedTimeText, 400);
                } else {
                    animated.cancelAnimation();
                    animated.setText(elapsedTimeText);
                }
            } else {
                tvElapsedTitle.setText(elapsedTimeText);
            }
        }

        if (tvElapsedSubtitle != null) {
            tvElapsedSubtitle.setText(getString(R.string.recording_elapsed_time));
        }
        if (tvElapsedReadable != null) {
            tvElapsedReadable.setVisibility(View.GONE);
            tvElapsedReadable.setText("");
        }
    }

    private void syncElapsedDisplayModeViews() {
        boolean digitalMode = isElapsedDigitalDisplayMode();
        if (tvElapsedTitle != null) {
            tvElapsedTitle.setVisibility(digitalMode ? View.VISIBLE : View.GONE);
        }
        if (viewElapsedCompact != null) {
            viewElapsedCompact.setVisibility(digitalMode ? View.GONE : View.VISIBLE);
        }
    }

    /**
     * Converts a resolution Size to a friendly display name (e.g., "FHD", "4K",
     * "HD")
     */
    private String getResolutionDisplayName(Size resolution) {
        if (resolution == null) {
            return "Unknown";
        }

        String resKey = resolution.getWidth() + "x" + resolution.getHeight();
        String[] resolutionKeys = getResources().getStringArray(
            R.array.video_resolutions_keys
        );
        String[] resolutionValues = getResources().getStringArray(
            R.array.video_resolutions_values
        );

        // Look for exact match in our resolution mapping
        for (
            int i = 0;
            i < resolutionKeys.length && i < resolutionValues.length;
            i++
        ) {
            if (resolutionKeys[i].equals(resKey)) {
                return resolutionValues[i];
            }
        }

        // If no exact match found, return a friendly approximation
        int width = resolution.getWidth();
        int height = resolution.getHeight();

        if (width >= 7680 && height >= 4320) return "8K";
        else if (width >= 3840 && height >= 2160) return "4K";
        else if (width >= 2560 && height >= 1440) return "2K";
        else if (width >= 1920 && height >= 1080) return "FHD";
        else if (width >= 1280 && height >= 720) return "HD";
        else return "SD";
    }

    private String getRecordingTimeEstimate(long availableBytes, long bitrate) {
        // Prevent division by zero
        if (bitrate <= 0) {
            return "\u221e";
        }

        // Calculate seconds, handling potential overflow
        long recordingSeconds;
        try {
            recordingSeconds = (availableBytes * 8) / bitrate;
        } catch (Exception e) {
            FLog.e(TAG, "Error calculating recording time estimate", e);
            recordingSeconds = 0;
        }

        // Ensure non-negative values
        recordingSeconds = Math.max(0, recordingSeconds);

        long recordingDays = recordingSeconds / (24 * 3600);
        long recordingHours = (recordingSeconds % (24 * 3600)) / 3600;
        long recordingMinutes = (recordingSeconds % 3600) / 60;
        long remainingSeconds = recordingSeconds % 60;
        return formatRemainingTime(
            recordingDays,
            recordingHours,
            recordingMinutes,
            remainingSeconds
        );
    }

    /**
     * Re-read relevant shared preferences and refresh the storage widget and
     * related UI.
     * Called from the SharedPreferences listener to ensure changes
     * (camera/resolution/fps)
     * are reflected immediately on the Home screen.
     */
    private void refreshPrefsAndUpdateStorage() {
        FLog.d(
            TAG,
            "refreshPrefsAndUpdateStorage: preference change detected, refreshing UI"
        );

        // Ensure fragment is attached before attempting UI updates
        if (!isAdded() || getActivity() == null) {
            FLog.w(
                TAG,
                "refreshPrefsAndUpdateStorage: fragment not added or activity null, skipping refresh"
            );
            return;
        }

        // Ensure SharedPreferencesManager is available
        try {
            if (sharedPreferencesManager == null) {
                sharedPreferencesManager = SharedPreferencesManager.getInstance(
                    requireContext()
                );
            }
        } catch (Exception e) {
            FLog.e(
                TAG,
                "refreshPrefsAndUpdateStorage: failed to obtain SharedPreferencesManager",
                e
            );
        }

        // Update UI on the main thread
        getActivity().runOnUiThread(() -> {
                try {
                    // Re-evaluate storage widget values and update UI
                    updateStorageInfo();

                    // Update camera indicator & preview visibility which may depend on camera
                    // selection
                    try {
                        showCurrentCameraSelection();
                    } catch (Exception ignored) {}
                    try {
                        updatePreviewVisibility();
                    } catch (Exception ignored) {}

                    // Also trigger stats recalculation in background (file counts / sizes)
                    try {
                        updateStats();
                    } catch (Exception ignored) {}
                } catch (Exception e) {
                    FLog.e(
                        TAG,
                        "refreshPrefsAndUpdateStorage: error updating UI",
                        e
                    );
                }
            });
    }

    // update storage and stats in real time while recording is started
    private void startUpdatingInfo() {
        // IMPORTANT: Check if already running to prevent duplicate handlers
        // Similar fix to clock update - prevent calling startUpdatingInfo twice in lifecycle
        if (infoUpdatesRunning && updateInfoRunnable != null) {
            // Already running - don't create a second handler
            return;
        }

        if (updateInfoRunnable == null) {
            updateInfoRunnable = new Runnable() {
                private int updateCounter = 0; // Counter for less frequent stats updates

                @Override
                public void run() {
                    boolean isFragmentAdded = isAdded();
                    boolean isRecordingActive = isRecording();
                    boolean isPausedActive = isPaused();
                    boolean shouldUpdate = (isRecordingActive || isPausedActive) && isFragmentAdded;
                    
                    if (shouldUpdate) {
                        // Always update storage info (lightweight)
                        // Timer calculation now reads directly from SharedPreferences in updateStorageUiWithCachedInfo
                        updateStorageInfo();

                        // Update stats every 3 seconds during recording for live feedback
                        updateCounter++;
                        if (updateCounter >= 3) {
                            updateStats();
                            updateCounter = 0;
                        }

                        handlerClock.postDelayed(this, 1000); // Update storage every second
                    } else {
                        FLog.d(
                            TAG,
                            "⛔ Update Loop Stopped: isAdded=" + isFragmentAdded + 
                            ", isRecording=" + isRecordingActive + 
                            ", isPaused=" + isPausedActive
                        );
                        stopUpdatingInfo(); // Clean up if recording state changed
                    }
                }
            };
        }

        infoUpdatesRunning = true;

        // Post immediately to start updates
        handlerClock.post(updateInfoRunnable);
    }

    private void stopUpdatingInfo() {
        if (updateInfoRunnable != null) {
            handlerClock.removeCallbacks(updateInfoRunnable);
            // Only log when we actually stop (not at every opportunity)
            // log removed
        }
        updateInfoRunnable = null;
        infoUpdatesRunning = false;
    }

    // ────────────────────────────────────────────────────────────────────────────────
    // Lifecycle Management - Pause/Resume handlers when app backgrounded
    // ────────────────────────────────────────────────────────────────────────────────
    
    /**
     * Setup lifecycle observer to pause/resume update handlers.
     * Prevents battery drain when app is backgrounded.
     */
    private void setupLifecycleObserver() {
        getLifecycle().addObserver(new androidx.lifecycle.LifecycleEventObserver() {
            @Override
            public void onStateChanged(@NonNull androidx.lifecycle.LifecycleOwner source, 
                                       @NonNull androidx.lifecycle.Lifecycle.Event event) {
                if (event == androidx.lifecycle.Lifecycle.Event.ON_DESTROY) {
                    FLog.d(TAG, "[LifecycleObserver] Fragment destroyed - cleaning up handlers");
                    cleanupUpdateHandlers();
                }
            }
        });
    }
    
    /**
     * Pause all update handlers (clock, storage, stats) when fragment is backgrounded.
     * This prevents unnecessary CPU/battery drain while app is not visible.
     */
    private void pauseUpdateHandlers() {
        // Stop clock updates
        if (updateClockRunnable != null) {
            handlerClock.removeCallbacks(updateClockRunnable);
        }
        clockUpdatesRunning = false;
        
        // Stop storage + stats updates
        if (updateInfoRunnable != null) {
            handlerClock.removeCallbacks(updateInfoRunnable);
        }
        infoUpdatesRunning = false;
        
        // Pause background executor for file scanning
        if (executorService != null && !executorService.isShutdown()) {
            executorService.shutdown();
            try {
                if (!executorService.awaitTermination(2, java.util.concurrent.TimeUnit.SECONDS)) {
                    executorService.shutdownNow();
                    FLog.w(TAG, "pauseUpdateHandlers: Executor service shutdown timeout");
                }
            } catch (InterruptedException e) {
                executorService.shutdownNow();
                Thread.currentThread().interrupt();
            }
            executorService = null;
        }
    }
    
    /**
     * Resume all update handlers when fragment is foreground again.
     * Only resumes if recording or paused.
     */
    private void resumeUpdateHandlers() {
        FLog.d(TAG, "resumeUpdateHandlers: Attempting to resume handlers");
        
        if (!isAdded()) {
            FLog.w(TAG, "resumeUpdateHandlers: Fragment not attached, skipping");
            return;
        }
        
        // Resume clock updates
        if (isRecording() || isPaused()) {
            if (!clockUpdatesRunning) {
                if (updateClockRunnable == null) {
                    startUpdatingClock();
                } else {
                    clockUpdatesRunning = true;
                    handlerClock.post(updateClockRunnable);
                }
                FLog.d(TAG, "resumeUpdateHandlers: Clock handler resumed");
            }

            // Resume storage + stats updates
            if (!infoUpdatesRunning) {
                if (updateInfoRunnable == null) {
        startUpdatingInfo();
        
        // Hide paused overlay with fade-out
        hidePausedOverlay();
                } else {
                    infoUpdatesRunning = true;
                    handlerClock.post(updateInfoRunnable);
                }
                FLog.d(TAG, "resumeUpdateHandlers: Info handler (storage + stats) resumed");
            }
        } else {
            // log removed
        }
        
        // Re-create executor service if needed
        if (executorService == null || executorService.isShutdown()) {
            executorService = java.util.concurrent.Executors.newSingleThreadExecutor();
        }
    }
    
    /**
     * Cleanup all handlers before fragment is destroyed.
     * Ensures no handler leaks or dangling background tasks.
     */
    private void cleanupUpdateHandlers() {
        FLog.d(TAG, "cleanupUpdateHandlers: Cleaning up all handlers");
        
        // Remove all pending clock callbacks
        if (updateClockRunnable != null) {
            handlerClock.removeCallbacks(updateClockRunnable);
            updateClockRunnable = null;
            FLog.d(TAG, "cleanupUpdateHandlers: Clock handler cleaned");
        }
        clockUpdatesRunning = false;
        
        // Remove all pending info callbacks
        if (updateInfoRunnable != null) {
            handlerClock.removeCallbacks(updateInfoRunnable);
            updateInfoRunnable = null;
            FLog.d(TAG, "cleanupUpdateHandlers: Info handler cleaned");
        }
        infoUpdatesRunning = false;
        
        // Shutdown executor service completely
        if (executorService != null && !executorService.isShutdown()) {
            FLog.d(TAG, "cleanupUpdateHandlers: Shutting down executor service");
            try {
                executorService.shutdown();
                if (!executorService.awaitTermination(5, java.util.concurrent.TimeUnit.SECONDS)) {
                    List<java.lang.Runnable> remaining = executorService.shutdownNow();
                    FLog.w(TAG, "cleanupUpdateHandlers: Force shutdown, " + remaining.size() + 
                           " tasks not executed");
                }
            } catch (InterruptedException e) {
                executorService.shutdownNow();
                Thread.currentThread().interrupt();
            }
            executorService = null;
        }
    }

    // --- Public method to refresh stats (can be called from other fragments) ---

    /**
     * Public method to refresh the stats widget
     * Can be called from other fragments when they need to update the home stats
     */
    public void refreshStats() {
        if (isAdded()) {
            // Clear stats cache to ensure fresh data
            VideoStatsCache.invalidateStats(sharedPreferencesManager);
            FLog.i(
                TAG,
                "refreshStats: Clearing stats cache and updating stats."
            );
            updateStats();
        }
    }

    // --- Updated updateStats Method ---

    private void updateStats() {

        // -----------

        // Check if recording is in progress - if so, force fresh calculation for live
        // updates
        boolean isRecording = sharedPreferencesManager.isRecordingInProgress();

        // A pending index invalidation means the cache is known to be out of date: a file was
        // just written. Reading the cache first would repaint the stale count and return, which
        // is why a new FadShot only showed up after the tab was re-entered.
        boolean indexStale = false;
        try {
            indexStale = com.fadcam.data.VideoIndexRepository
                    .getInstance(requireContext()).isIndexInvalidated();
        } catch (Exception e) {
            FLog.w(TAG, "updateStats: isIndexInvalidated failed", e);
        }

        // Step 1: Try to display cached stats instantly (only if not recording and fresh)
        if (!isRecording && !indexStale) {
            VideoStatsCache.VideoStats cachedStats =
                VideoStatsCache.getCachedStats(sharedPreferencesManager);
            if (cachedStats != null && cachedStats.isValid()) {
                updateStatsUI(cachedStats.videoCount, cachedStats.totalSizeMB);
                return; // Show cached data instantly, no need to recalculate unless invalidated
            }
        } else if (isRecording) {
            // recording in progress, skip cache
        }

        // Step 2: Calculate fresh stats in background
        if (executorService == null || executorService.isShutdown()) {
            FLog.w(TAG, "ExecutorService not available for updateStats");
            executorService = Executors.newSingleThreadExecutor();
        }

        executorService.submit(() -> {
            // --- Primary source: Room DB (always, regardless of recording state) ---
            try {
                com.fadcam.data.VideoIndexRepository repo =
                    com.fadcam.data.VideoIndexRepository.getInstance(requireContext());

                // Sync the index BEFORE reading stats. This used to run after the values were
                // already written to the cache and pushed to the UI, which produced two bugs:
                //   1. the widget showed the pre-capture count until something else
                //      invalidated the cache, and
                //   2. the stale figure was what got cached, so the next updateStats() call
                //      returned early from cache and never corrected itself.
                if (!isRecording && repo.isIndexInvalidated()) {
                    repo.getVideos(sharedPreferencesManager); // consumes the flag + delta scans
                }

                long[] quickStats = repo.getQuickStats();
                int count = (int) quickStats[0];
                long totalBytes = quickStats[1];

                if (isRecording) {
                    // Add the live size of the in-progress segment so "Used" grows in real time.
                    // ActiveRecordingStats.getActiveFileSizeBytes() is cheap (File.length() or a
                    // SAF ContentResolver query — both well under 1 ms on the background thread).
                    long activeBytes = com.fadcam.ActiveRecordingStats.getActiveFileSizeBytes(requireContext());
                    long totalWithActiveBytes = totalBytes + activeBytes;
                    VideoStatsCache.updateStats(sharedPreferencesManager, count,
                            bytesToDisplayMB(totalWithActiveBytes));
                    updateStatsBytes(count, totalWithActiveBytes);
                    return;
                }

                VideoStatsCache.updateStats(sharedPreferencesManager, count,
                        bytesToDisplayMB(totalBytes));
                updateStatsBytes(count, totalBytes);
                return; // DB is the source of truth — done
            } catch (Exception e) {
            }

            // --- Fallback: Full scan (only if Room DB failed) ---
            String storageMode = sharedPreferencesManager.getStorageMode();
            String customUriString =
                sharedPreferencesManager.getCustomStorageUri();
            List<VideoItem> primaryItems;

            // --- Try to use shared session cache first (from VideoSessionCache) ---
            // IMPORTANT: Skip cache during active recording to ensure fresh file scans
            // for live size updates. Only use cache when not recording.
            if (com.fadcam.utils.VideoSessionCache.isSessionCacheValid() && !isRecording) {
                FLog.d(
                    TAG,
                    "updateStats BG: Using shared session cache (" +
                    com.fadcam.utils.VideoSessionCache.getSessionCachedVideos().size() +
                    " items) - eliminating duplicate scanning"
                );
                primaryItems = new ArrayList<>(
                    com.fadcam.utils.VideoSessionCache.getSessionCachedVideos()
                );

                // CRITICAL FIX: Since we're using shared cache, populate it for future
                // cross-fragment use
                com.fadcam.utils.VideoSessionCache.updateSessionCache(
                    primaryItems
                );
            } else {
                if (isRecording) {
                }
                // --- Load File Lists (Same logic as RecordsFragment) ---
                FLog.d(
                    TAG,
                    "updateStats BG: Loading file lists. Mode: " + storageMode
                );
                if (
                    SharedPreferencesManager.STORAGE_MODE_CUSTOM.equals(
                        storageMode
                    ) &&
                    customUriString != null
                ) {
                    Uri treeUri = null;
                    try {
                        treeUri = Uri.parse(customUriString);
                    } catch (Exception e) {
                        FLog.e(
                            TAG,
                            "BG updateStats: Error parsing custom URI",
                            e
                        );
                    }
                    if (treeUri != null && hasSafPermission(treeUri)) {
                        primaryItems = getSafRecordsListProgressive(
                            treeUri,
                            null
                        ); // No UI callback for stats
                    } else {
                        FLog.e(
                            TAG,
                            "BG updateStats: Permission error or invalid URI for custom location: " +
                            customUriString
                        );
                        primaryItems = new ArrayList<>();
                    }
                } else {
                    primaryItems = getInternalRecordsList();
                }

                // Update shared session cache for other fragments
                com.fadcam.utils.VideoSessionCache.updateSessionCache(
                    primaryItems
                );
            }

            // Use only primary items (temp files are deprecated - OpenGL pipeline no longer uses temp_ prefix)
            List<VideoItem> combinedItems = primaryItems;

            // --- Calculate Stats (Count and Size) ---
            int numVideos = combinedItems.size();
            long totalSizeBytes = 0;
            for (VideoItem item : combinedItems) {
                if (item != null) {
                    // Basic null check
                    totalSizeBytes += item.size;
                }
            }

            // Convert to MB for caching
            long totalSizeMB = totalSizeBytes / (1024 * 1024);

            // Format size for display
            String totalSizeFormatted = (getContext() != null)
                ? Formatter.formatFileSize(getContext(), totalSizeBytes)
                : String.format(
                    Locale.US,
                    "%.2f GB",
                    totalSizeBytes / (1024.0 * 1024.0 * 1024.0)
                ); // Fallback
            // format

            FLog.d(
                TAG,
                "updateStats BG: Calculation complete. Count=" +
                numVideos +
                ", Size=" +
                totalSizeFormatted
            );

            // --- Cache the fresh stats and video list for cross-fragment synchronization
            // ---
            VideoStatsCache.updateStats(
                sharedPreferencesManager,
                numVideos,
                totalSizeMB
            );

            // CRITICAL FIX: Update shared session cache to prevent RecordsFragment from
            // rescanning
            if (!com.fadcam.utils.VideoSessionCache.isSessionCacheValid()) {
                com.fadcam.utils.VideoSessionCache.updateSessionCache(
                    primaryItems
                );
                com.fadcam.utils.VideoSessionCache.setCachedVideoCount(
                    numVideos
                );
                FLog.d(
                    TAG,
                    "Updated session cache from HomeFragment to prevent duplicate scanning in RecordsFragment"
                );
            }

            FLog.d(
                TAG,
                "Updated stats cache with fresh data - cross-fragment synchronization complete"
            );

            // --- Update UI on Main Thread ---
            updateStatsUI(numVideos, totalSizeMB);
        });

    }

    /**
     * Updates the stats UI with video count and size information
     *
     * @param numVideos   Total number of videos
     * @param totalSizeMB Total size in MB
     */
    /**
     * Number of whole MB to cache alongside a byte count. Kept separate from display because
     * the cache is an int/long pair in SharedPreferences; the UI itself formats from bytes.
     */
    private static long bytesToDisplayMB(long bytes) {
        return bytes <= 0 ? 0 : bytes / (1024L * 1024L);
    }

    /**
     * Byte-accurate variant. The previous path divided by 1 MB before formatting, so any
     * recording smaller than a megabyte rendered as "0 B" even though the file existed.
     */
    private void updateStatsBytes(int numVideos, long totalSizeBytes) {
        if (getActivity() == null) return;
        final int count = numVideos;
        final long bytes = totalSizeBytes;
        getActivity().runOnUiThread(() -> {
            if (!isAdded() || getContext() == null) return;
            String countText = DisplayLocale.digits(String.valueOf(count));
            String sizeText = DisplayLocale.digits(
                    Formatter.formatFileSize(requireContext(), Math.max(bytes, 0L)));

            if (count > 0) {
                lastKnownVideoCount = count;
                if (BuildConfig.ENABLE_PRO_REMINDER) {
                    ProReminderManager.markSuccessfulRecording(requireContext());
                }
            }
            if (bytes > 0) lastKnownSizeMB = bytes / (1024L * 1024L);

            lastAnimatedVideoCount = count;
            lastAnimatedSizeMB = bytes / (1024L * 1024L);

            if (tvVideoCount instanceof com.fadcam.ui.utils.AnimatedTextView) {
                ((com.fadcam.ui.utils.AnimatedTextView) tvVideoCount).animateSlot(countText, 400);
            } else if (tvVideoCount != null) {
                tvVideoCount.setText(countText);
            }
            if (tvVideoSize instanceof com.fadcam.ui.utils.AnimatedTextView) {
                ((com.fadcam.ui.utils.AnimatedTextView) tvVideoSize).animateSlot(sizeText, 400);
            } else if (tvVideoSize != null) {
                tvVideoSize.setText(sizeText);
            }
        });
    }

    private void updateStatsUI(int numVideos, long totalSizeMB) {
        if (getActivity() != null) {
            final int[] videoCount = {numVideos};
            final long[] sizeInMB = {totalSizeMB};

            getActivity().runOnUiThread(() -> {
                if (tvVideoCount == null && tvVideoSize == null) {
                    FLog.w(TAG, "updateStatsUI: stat views are null, skipping.");
                    return;
                }

                // Defensive 0-value check: never show 0 if previous was >0
                if (videoCount[0] == 0 && lastKnownVideoCount > 0) {
                    FLog.w(TAG, "updateStatsUI: Detected 0 videos but previous was " +
                           lastKnownVideoCount + " - suppressing possible race condition");
                    videoCount[0] = (int) lastKnownVideoCount;
                }
                if (sizeInMB[0] == 0 && lastKnownSizeMB > 0) {
                    FLog.w(TAG, "updateStatsUI: Detected 0 MB but previous was " +
                           lastKnownSizeMB + " - suppressing possible race condition");
                    sizeInMB[0] = lastKnownSizeMB;
                }

                if (videoCount[0] > 0) {
                    lastKnownVideoCount = videoCount[0];
                    if (BuildConfig.ENABLE_PRO_REMINDER && getContext() != null) {
                        ProReminderManager.markSuccessfulRecording(getContext());
                    }
                }
                if (sizeInMB[0] > 0) lastKnownSizeMB = sizeInMB[0];

                long totalSizeBytes = sizeInMB[0] * 1024L * 1024L;
                String totalSizeFormatted = (getContext() != null)
                    ? DisplayLocale.digits(Formatter.formatFileSize(getContext(), totalSizeBytes))
                    : String.format(DisplayLocale.get(getContext()), "%.2f GB", totalSizeBytes / (1024.0 * 1024.0 * 1024.0));

                lastAnimatedVideoCount = videoCount[0];
                lastAnimatedSizeMB = sizeInMB[0];

                // Video count — increases, animate UP.
                String countText = DisplayLocale.digits(String.valueOf(videoCount[0]));
                if (tvVideoCount instanceof com.fadcam.ui.utils.AnimatedTextView) {
                    ((com.fadcam.ui.utils.AnimatedTextView) tvVideoCount).animateSlot(countText, 400);
                } else if (tvVideoCount != null) {
                    tvVideoCount.setText(countText);
                }

                // Used size — increases, animate UP.
                if (tvVideoSize instanceof com.fadcam.ui.utils.AnimatedTextView) {
                    ((com.fadcam.ui.utils.AnimatedTextView) tvVideoSize).animateSlot(totalSizeFormatted, 400);
                } else if (tvVideoSize != null) {
                    tvVideoSize.setText(totalSizeFormatted);
                }

            });
        }
    }

    // --- COPIED Helper Methods (from RecordsFragment or move to shared Utils
    // class) ---
    // You NEED these methods here or accessible via Utils

    private boolean hasSafPermission(Uri treeUri) {
        Context context = getContext();
        if (context == null || treeUri == null) return false;
        try {
            List<UriPermission> persistedUris = context
                .getContentResolver()
                .getPersistedUriPermissions();
            boolean permissionFound = false;
            for (UriPermission uriPermission : persistedUris) {
                if (
                    uriPermission.getUri().equals(treeUri) &&
                    uriPermission.isReadPermission() &&
                    uriPermission.isWritePermission()
                ) {
                    permissionFound = true;
                    break;
                }
            }
            if (!permissionFound) return false;
            DocumentFile docDir = DocumentFile.fromTreeUri(context, treeUri);
            return docDir != null && docDir.canRead();
        } catch (Exception e) {
            FLog.e(TAG, "Error checking SAF permission", e);
            return false;
        }
    }

    private List<VideoItem> getInternalRecordsList() {
        List<VideoItem> items = new ArrayList<>();
        File recordsDir = getContext() != null
            ? getContext().getExternalFilesDir(null)
            : null;
        if (recordsDir == null) {
            FLog.e(
                TAG,
                "Context or ExternalFilesDir null in getInternalRecordsList"
            );
            return items;
        }
        File fadCamDir = new File(recordsDir, Constants.RECORDING_DIRECTORY);
        if (fadCamDir.exists() && fadCamDir.isDirectory()) {
            File[] files = fadCamDir.listFiles();
            if (files != null) {
                for (File file : files) {
                    if (
                        file.isFile() &&
                        file
                            .getName()
                            .endsWith(
                                "." + Constants.RECORDING_FILE_EXTENSION
                            ) &&
                        !file.getName().startsWith("temp_")
                    ) {
                        items.add(
                            new VideoItem(
                                Uri.fromFile(file),
                                file.getName(),
                                file.length(),
                                file.lastModified()
                            )
                        );
                    }
                }
            }
        }
        return items;
    }

    /**
     * Progressive SAF directory scanning with chunked processing to avoid blocking
     * main thread.
     * Processes files in small batches with delays between chunks for better
     * performance.
     *
     * @param treeUri  The SAF directory URI to scan
     * @param callback Optional callback for UI updates (can be null for background
     *                 operations)
     * @return List of VideoItem objects found in the directory
     */
    private List<VideoItem> getSafRecordsListProgressive(
        Uri treeUri,
        ProgressCallback callback
    ) {
        List<VideoItem> items = new ArrayList<>();
        Context context = getContext();
        if (context == null || treeUri == null) {
            FLog.e(
                TAG,
                "Context or treeUri null in getSafRecordsListProgressive"
            );
            return items;
        }

        FLog.d(TAG, "SAF scan: Starting scan for URI: " + treeUri);

        DocumentFile dir = DocumentFile.fromTreeUri(context, treeUri);
        if (dir == null || !dir.isDirectory() || !dir.canRead()) {
            FLog.e(
                TAG,
                "Cannot read/access SAF dir in getSafRecordsListProgressive: " +
                treeUri
            );
            return items;
        }

        try {
            DocumentFile[] allFiles = dir.listFiles();
            if (allFiles == null) {
                FLog.w(TAG, "No files found in SAF directory: " + treeUri);
                return items;
            }

            FLog.d(
                TAG,
                "Progressive SAF scan starting: " +
                allFiles.length +
                " files to process in " + dir.getName()
            );

            // Process files in chunks to avoid blocking
            final int CHUNK_SIZE = 10;
            final int CHUNK_DELAY_MS = 10;

            for (int i = 0; i < allFiles.length; i += CHUNK_SIZE) {
                int endIndex = Math.min(i + CHUNK_SIZE, allFiles.length);

                // Process chunk
                for (int j = i; j < endIndex; j++) {
                    DocumentFile file = allFiles[j];
                    if (file != null && file.isFile()) {
                        String fileName = file.getName();
                        String mimeType = file.getType();
                        boolean isValidExtension = fileName != null && (
                            fileName.endsWith("." + Constants.RECORDING_FILE_EXTENSION) ||
                            "video/mp4".equals(mimeType)
                        );
                        
                        // Debug logging: show why each file was accepted or rejected
                        if (!isValidExtension) {
                            FLog.d(TAG, "SAF scan: Skipped '" + fileName + "' - extension=" + isValidExtension + ", mime=" + mimeType);
                        }
                        
                        if (isValidExtension) {
                            items.add(
                                new VideoItem(
                                    file.getUri(),
                                    fileName,
                                    file.length(),
                                    file.lastModified()
                                )
                            );
                            FLog.d(TAG, "SAF scan: Added '" + fileName + "' (" + file.length() + " bytes)");
                        }
                    }
                }

                // Notify progress if callback provided
                if (callback != null) {
                    final int currentProgress = endIndex;
                    final int totalFiles = allFiles.length;
                    callback.onProgress(currentProgress, totalFiles);
                }

                // Small delay between chunks to prevent blocking
                if (endIndex < allFiles.length) {
                    try {
                        Thread.sleep(CHUNK_DELAY_MS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        FLog.w(TAG, "Progressive SAF scan interrupted");
                        break;
                    }
                }
            }

            FLog.d(
                TAG,
                "Progressive SAF scan completed: " +
                items.size() +
                " video items found (out of " +
                allFiles.length +
                " total files)"
            );
        } catch (Exception e) {
            FLog.e(TAG, "Error in progressive SAF scan for " + treeUri, e);
        }
        return items;
    }

    // Keep old method for backward compatibility but mark as deprecated
    @Deprecated
    private List<VideoItem> getSafRecordsList(Uri treeUri) {
        // Redirect to progressive version without callback
        return getSafRecordsListProgressive(treeUri, null);
    }

    private void pauseRecording() {
        FLog.d(TAG, "pauseRecording: Pausing video recording");

        // ── Dual Camera path ──────────────────────────────────────────
        if (isDualRecordingActive) {
            pauseDualRecording();
            return;
        }

        buttonPauseResume.setIcon(
            AppCompatResources.getDrawable(requireContext(), R.drawable.play_button_rounded)
        );
        buttonPauseResume.setEnabled(false);

        // Keep camera switch button ENABLED for live switching during pause
        // Don't disable it here

        Intent stopIntent = new Intent(getActivity(), RecordingService.class);
        stopIntent.setAction(Constants.INTENT_ACTION_PAUSE_RECORDING);
        requireActivity().startService(stopIntent);
        // Do NOT show the paused overlay optimistically. The service decides whether
        // the live preview keeps running (server on -> hide) or the frame freezes
        // (server off -> show), and reports that in the pause broadcast. Painting it
        // here first is what made the two cases inconsistent.
    }

    private void resumeRecording() {
        FLog.d(TAG, "resumeRecording: Resuming video recording");

        // ── Dual Camera path ──────────────────────────────────────────
        if (isDualRecordingActive) {
            resumeDualRecording();
            return;
        }

        buttonPauseResume.setIcon(
            AppCompatResources.getDrawable(
                requireContext(),
                R.drawable.pause_rounded
            )
        );
        buttonPauseResume.setEnabled(false);

        // Keep camera switch button ENABLED for live switching during resume
        // Don't disable it here

        hidePausedOverlay();

        SurfaceTexture surfaceTexture = textureView.getSurfaceTexture();

        Intent recordingServiceIntent = new Intent(
            getActivity(),
            RecordingService.class
        );
        recordingServiceIntent.setAction(
            Constants.INTENT_ACTION_RESUME_RECORDING
        );
        if (surfaceTexture != null) {
            recordingServiceIntent.putExtra(
                "SURFACE",
                new Surface(surfaceTexture)
            );
        }
        requireActivity().startService(recordingServiceIntent);
    }

    private void setupRecordingTiles(View root) {
        try {
            tileAfToggle = root.findViewById(R.id.tile_af_toggle);
            tileExp = root.findViewById(R.id.tile_exp);
            tileZoom = root.findViewById(R.id.tile_zoom);
            tileExpLabel = root.findViewById(R.id.tile_exp_label);
            tileZoomLabel = root.findViewById(R.id.tile_zoom_label);
            tileAfStatusIcon = root.findViewById(R.id.tile_af_status_icon);
            // Initial label values (no animation on first render).
            if (tileZoomLabel != null) {
                tileZoomLabel.setText(String.format(
                        java.util.Locale.US, "%.1fx",
                        sharedPreferencesManager.getSpecificZoomRatio(
                                sharedPreferencesManager.getCameraSelection())));
            }
            if (tileExpLabel != null) {
                float step = sharedPreferencesManager.getExposureCompensationStep();
                tileExpLabel.setText(String.format(
                        java.util.Locale.US, "%+.1f",
                        sharedPreferencesManager.getSavedExposureCompensation() * step));
            }

            // Pill-style tap animations for the AF/exposure/zoom tiles — the
            // value label overlays scale in sync with their button so the
            // whole control moves as one unit.
            Utils.attachPressScaleWithCompanions(tileAfToggle, 1.06f, tileAfStatusIcon);
            Utils.attachPressScaleWithCompanions(tileExp, 1.06f, tileExpLabel);
            Utils.attachPressScaleWithCompanions(tileZoom, 1.06f, tileZoomLabel);

            // Initialize AF tile icon from saved afMode and apply Material Icons typeface
            try {
                if (tileAfToggle != null) {
                    // Load Material Icons typeface for ligatures
                    android.graphics.Typeface materialIconsTypeface = null;
                    try {
                        materialIconsTypeface =
                            androidx.core.content.res.ResourcesCompat.getFont(
                                requireContext(),
                                R.font.materialicons
                            );
                    } catch (Exception e) {
                        materialIconsTypeface =
                            android.graphics.Typeface.DEFAULT;
                    }
                    tileAfToggle.setTypeface(materialIconsTypeface);
                    tileAfToggle.setTextSize(
                        android.util.TypedValue.COMPLEX_UNIT_PX,
                        getResources().getDimension(R.dimen.home_tile_icon_size)
                    );
                    tileAfToggle.setText(
                        afMode ==
                            android.hardware.camera2.CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO
                            ? "center_focus_strong"
                            : "center_focus_weak"
                    );
                    // Lock/unlock status icon in the corner (in place of a text label).
                    if (tileAfStatusIcon != null) {
                        tileAfStatusIcon.setText(
                            afMode ==
                                android.hardware.camera2.CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO
                                ? "lock_open"
                                : "lock"
                        );
                        tileAfStatusIcon.setTextColor(
                            afMode ==
                                android.hardware.camera2.CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO
                                ? android.graphics.Color.WHITE
                                : ContextCompat.getColor(requireContext(), R.color.orange_accent)
                        );
                    }

                    // theme)-----------
                    // Set appropriate color based on theme
                    String currentTheme =
                        sharedPreferencesManager.sharedPreferences.getString(
                            Constants.PREF_APP_THEME,
                            Constants.DEFAULT_APP_THEME
                        );
                    boolean isSnowVeilTheme = "Snow Veil".equals(currentTheme);

                    if (isSnowVeilTheme) {
                        tileAfToggle.setTextColor(Color.parseColor("#424242")); // Dark gray for Snow Veil
                    } else {
                        // Use theme's colorOnSurface for other themes
                        android.util.TypedValue typedValue =
                            new android.util.TypedValue();
                        requireContext()
                            .getTheme()
                            .resolveAttribute(
                                com.google.android.material.R.attr.colorOnSurface,
                                typedValue,
                                true
                            );
                        tileAfToggle.setTextColor(typedValue.data);
                    }
                    // theme)-----------
                }
            } catch (Exception ignored) {}
            // Apply initial exposure tile adjustments - now it's a TextView with compound
            // drawable
            try {
                if (tileExp != null) {
                    // Set drawable size to match other icons
                    android.graphics.drawable.Drawable[] drawables =
                        tileExp.getCompoundDrawables();
                    if (drawables[1] != null) {
                        // drawableTop
                        drawables[1].setBounds(0, 0, 48, 48); // 24dp * 2 for density
                        tileExp.setCompoundDrawables(
                            null,
                            drawables[1],
                            null,
                            null
                        );
                    }

                    // CRITICAL: Apply initial exposure tint based on saved preferences
                    SharedPreferencesManager sp =
                        SharedPreferencesManager.getInstance(requireContext());
                    int savedEvIndex = sp.getSavedExposureCompensation();
                    boolean savedAeLock = sp.isAeLockedSaved();

                    // theme)-----------
                    // Apply orange tint if AE locked or exposure compensation is not at 0
                    if (savedAeLock || savedEvIndex != 0) {
                        int orange = getResources().getColor(
                            R.color.orange_accent,
                            requireContext().getTheme()
                        );
                        tileExp.setTextColor(orange);
                        // subtle scale to indicate active
                        tileExp.setScaleX(savedAeLock ? 1.05f : 1f);
                        tileExp.setScaleY(savedAeLock ? 1.05f : 1f);
                        FLog.d(
                            TAG,
                            "Applied initial orange tint to exposure tile (EV=" +
                            savedEvIndex +
                            ", AeLock=" +
                            savedAeLock +
                            ")"
                        );
                    } else {
                        // Reset to appropriate default color based on theme
                        String currentTheme =
                            sharedPreferencesManager.sharedPreferences.getString(
                                Constants.PREF_APP_THEME,
                                Constants.DEFAULT_APP_THEME
                            );
                        boolean isSnowVeilTheme = "Snow Veil".equals(
                            currentTheme
                        );

                        if (isSnowVeilTheme) {
                            tileExp.setTextColor(Color.parseColor("#424242")); // Dark gray for Snow Veil
                        } else {
                            // Use theme's colorOnSurface for other themes
                            android.util.TypedValue typedValue =
                                new android.util.TypedValue();
                            requireContext()
                                .getTheme()
                                .resolveAttribute(
                                    com.google.android.material.R.attr.colorOnSurface,
                                    typedValue,
                                    true
                                );
                            tileExp.setTextColor(typedValue.data);
                        }
                        tileExp.setScaleX(1f);
                        tileExp.setScaleY(1f);
                        FLog.d(
                            TAG,
                            "Applied initial default tint to exposure tile"
                        );
                    }
                    // theme)-----------
                }
            } catch (Exception ignored) {}

            // Initialize zoom tile with proper tinting
            try {
                if (tileZoom != null) {
                    android.graphics.Typeface materialIconsTypeface = null;
                    try {
                        materialIconsTypeface =
                            androidx.core.content.res.ResourcesCompat.getFont(
                                requireContext(),
                                R.font.materialicons
                            );
                    } catch (Exception e) {
                        materialIconsTypeface =
                            android.graphics.Typeface.DEFAULT;
                    }
                    tileZoom.setTypeface(materialIconsTypeface);
                    tileZoom.setText(getString(R.string.icon_zoom_in_ligature));
                    tileZoom.setTextSize(
                        android.util.TypedValue.COMPLEX_UNIT_PX,
                        getResources().getDimension(R.dimen.home_tile_icon_size)
                    );

                    // theme)-----------
                    // Apply orange tint if zoom is not at default (1.0x)
                    SharedPreferencesManager sp =
                        SharedPreferencesManager.getInstance(requireContext());
                    CameraType currentCamera = sp.getCameraSelection();
                    float currentZoom = sp.getSpecificZoomRatio(currentCamera);
                    String currentTheme =
                        sharedPreferencesManager.sharedPreferences.getString(
                            Constants.PREF_APP_THEME,
                            Constants.DEFAULT_APP_THEME
                        );
                    boolean isSnowVeilTheme = "Snow Veil".equals(currentTheme);

                    if (Math.abs(currentZoom - 1.0f) > 0.01f) {
                        // Not at 1.0x default
                        tileZoom.setTextColor(
                            ContextCompat.getColor(
                                requireContext(),
                                R.color.orange_accent
                            )
                        );
                    } else {
                        // Use appropriate default color based on theme
                        if (isSnowVeilTheme) {
                            tileZoom.setTextColor(Color.parseColor("#424242")); // Dark gray for Snow Veil
                        } else {
                            tileZoom.setTextColor(
                                ContextCompat.getColor(
                                    requireContext(),
                                    android.R.color.white
                                )
                            );
                        }
                    }
                    // theme)-----------
                }
            } catch (Exception ignored) {}

            tileAfToggle.setOnClickListener(v -> {
                // show overlay to pick AF mode
                FLog.d(
                    TAG,
                    "AF tile clicked. Opening AF mode picker"
                );
                ArrayList<com.fadcam.ui.picker.OptionItem> afItems =
                    new ArrayList<>();
                // Keep only Continuous (enabled) and Manual (locked) to match common camera app
                // UX.
                afItems.add(
                    new com.fadcam.ui.picker.OptionItem(
                        String.valueOf(
                            android.hardware.camera2.CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO
                        ),
                        getString(R.string.af_continuous_title),
                        getString(R.string.af_continuous_description),
                        null, // colorInt
                        null, // iconResId (we use ligature instead)
                        null, // trailingIconResId
                        null, // hasSwitch
                        null, // switchState
                        "center_focus_strong" // Material icon ligature for focus
                    )
                );

                afItems.add(
                    new com.fadcam.ui.picker.OptionItem(
                        String.valueOf(
                            android.hardware.camera2.CaptureRequest.CONTROL_AF_MODE_OFF
                        ),
                        getString(R.string.af_manual_title),
                        getString(R.string.af_manual_description),
                        null,
                        null,
                        null,
                        null,
                        null,
                        "lock" // Material icon ligature for locked focus
                    )
                );
                com.fadcam.ui.picker.PickerBottomSheetFragment afSheet =
                    com.fadcam.ui.picker.PickerBottomSheetFragment.newInstance(
                        getString(R.string.af_mode_title),
                        afItems,
                        String.valueOf(afMode),
                        Constants.RK_AF_MODE,
                        getString(R.string.af_picker_helper)
                    );
                afSheet.show(getParentFragmentManager(), "af_mode_sheet");
            });

            // AE lock control moved into Exposure slider sheet (handled below)

            tileExp.setOnClickListener(v -> {
                // Reload exposure value from SharedPreferences before showing picker
                // This ensures UI reflects any changes made by web/RecordingService
                currentEvIndex =
                    sharedPreferencesManager.getSavedExposureCompensation();
                FLog.d(
                    TAG,
                    "Exposure tile clicked. Opening slider exposure picker"
                );
                FLog.d(
                    "HomeFragment",
                    "EXPOSURE TILE CLICKED - creating picker"
                );
                int min = -4,
                    max = 4,
                    step = 1;
                float stepFloat = 1f;
                try {
                    if (cameraManager != null && cameraId != null) {
                        CameraCharacteristics chars =
                            cameraManager.getCameraCharacteristics(cameraId);
                        android.util.Range<Integer> range = chars.get(
                            CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE
                        );
                        if (range != null) {
                            min = range.getLower();
                            max = range.getUpper();
                        }
                        // CONTROL_AE_COMPENSATION_STEP is provided as a Rational in
                        // CameraCharacteristics
                        android.util.Rational stepRat = chars.get(
                            CameraCharacteristics.CONTROL_AE_COMPENSATION_STEP
                        );
                        if (stepRat != null) {
                            stepFloat = stepRat.floatValue();
                        }
                        sharedPreferencesManager.setExposureCompensationRange(
                            min,
                            max
                        );
                        sharedPreferencesManager.setExposureCompensationStep(
                            stepFloat
                        );
                    }
                } catch (Exception ignored) {}
                com.fadcam.ui.picker.PickerBottomSheetFragment evSlider =
                    com.fadcam.ui.picker.PickerBottomSheetFragment.newInstanceSliderWithSwitch(
                        getString(R.string.exposure_title),
                        min,
                        max,
                        step,
                        stepFloat,
                        currentEvIndex,
                        Constants.RK_EXPOSURE_COMPENSATION,
                        getString(R.string.ae_lock_helper),
                        getString(R.string.ae_lock_switch_label),
                        aeLocked
                    );
                FLog.d(
                    "HomeFragment",
                    "EXPOSURE PICKER CREATED - showing dialog"
                );
                evSlider.show(getParentFragmentManager(), "ev_slider_sheet");
            });

            tileZoom.setOnClickListener(v -> {
                FLog.d(
                    TAG,
                    "Zoom tile clicked. Opening zoom slider picker"
                );

                SharedPreferencesManager sp =
                    SharedPreferencesManager.getInstance(requireContext());
                CameraType currentCamera = sp.getCameraSelection();

                com.fadcam.utils.camera.ZoomCapabilities.logCameraReportOnce(requireContext());

                // Build zoom options using the same logic as VideoSettingsFragment
                List<Float> zoomRatios = buildZoomRatioOptions(currentCamera);
                if (zoomRatios.isEmpty()) {
                    Toast.makeText(
                        requireContext(),
                        getString(R.string.zoom_not_available_toast),
                        Toast.LENGTH_SHORT
                    ).show();
                    return;
                }

                float currentZoom = sp.getSpecificZoomRatio(currentCamera);
                boolean showZoomOutBanner =
                    com.fadcam.utils.camera.ZoomCapabilities.shouldShowZoomOutBanner(
                        requireContext(), currentCamera);
                com.fadcam.utils.camera.ZoomCapabilities.logZoomDecision(
                    requireContext(), currentCamera, showZoomOutBanner);

                com.fadcam.ui.picker.PickerBottomSheetFragment zoomSlider =
                    com.fadcam.ui.picker.PickerBottomSheetFragment.newInstanceSliderZoom(
                        getString(R.string.zoom_slider_title),
                        zoomRatios,
                        currentZoom,
                        Constants.RK_ZOOM_RATIO,
                        getString(R.string.zoom_slider_helper)
                    );
                if (showZoomOutBanner) {
                    zoomSlider.getArguments().putString(
                        com.fadcam.ui.picker.PickerBottomSheetFragment.ARG_BANNER_TEXT,
                        getString(R.string.zoom_lens_unavailable_banner));
                }
                zoomSlider.show(
                    getParentFragmentManager(),
                    "zoom_slider_sheet"
                );
            });
        } catch (Exception e) {
            FLog.w(
                TAG,
                "setupRecordingTiles: UI not available or error: " +
                e.getMessage()
            );
        }
    }

    /**
     * Build zoom ratio options for the given camera type.
     * Uses the same logic as VideoSettingsFragment to ensure consistency.
     */
    private List<Float> buildZoomRatioOptions(CameraType cam) {
        return com.fadcam.utils.camera.ZoomCapabilities.buildZoomRatioOptions(
                getHardwareSupportedMaxZoomRatio(cam));
    }

    private void applyPreviewPinchZoom(float scaleFactor, float focusX, float focusY) {
        if (!isAdded() || getContext() == null) return;
        CameraType cam = sharedPreferencesManager.getCameraSelection();
        if (cam == null || cam.isDual()) return;

        float minZoom = 0.5f;
        float maxZoom = getHardwareSupportedMaxZoomRatio(cam);
        float base = previewPinchZoomRatio > 0f
            ? previewPinchZoomRatio
            : sharedPreferencesManager.getSpecificZoomRatio(cam);
        float next = Math.max(minZoom, Math.min(maxZoom, base * scaleFactor));
        previewPinchZoomRatio = next;

        // The camera crop (SCALER_CROP_REGION) is the real zoom — previewUiScale is a
        // mirror used only for pan math and the zoom map. Anchor the zoom at the pinch
        // focal point (industry standard) so the content under the fingers stays put:
        //   panNew = (F − C) + (s2/s1) * (panOld − (F − C))
        float oldScale = previewUiScale;
        float newScale = Math.max(1.0f, Math.min(4.0f, next));
        if (textureView != null) {
            float w = textureView.getWidth();
            float h = textureView.getHeight();
            if (w > 0f && h > 0f) {
                float cx = w / 2f;
                float cy = h / 2f;
                float fx = focusX - cx;
                float fy = focusY - cy;
                float scaleRatio = (oldScale > 1.001f) ? (newScale / oldScale) : newScale;
                previewUiPanX = fx + scaleRatio * (previewUiPanX - fx);
                previewUiPanY = fy + scaleRatio * (previewUiPanY - fy);
            }
        }
        previewUiScale = newScale;
        clampPreviewPan();
        applyPreviewTransform();
        sharedPreferencesManager.setSpecificZoomRatio(cam, next);
        updatePreviewZoomHudUi(next);

        long now = System.currentTimeMillis();
        if (now - previewZoomDispatchMs < 16L) return;
        previewZoomDispatchMs = now;

        dispatchZoomPanToCamera(next);
    }

    private void applyPreviewTransform() {
        if (textureView == null) return;
        float w = textureView.getWidth();
        float h = textureView.getHeight();
        if (w <= 0f || h <= 0f) return;

        // The camera crop (SCALER_CROP_REGION) is the single source of zoom: the preview
        // surface is a direct camera-session output, so it already shows the zoomed feed.
        // Applying a second scale here double-zoomed and broke focal-point anchoring — keep
        // the texture matrix identity. previewUiScale/pan remain as a mirror for the zoom
        // map and the normalized-pan dispatch below.
        textureView.setTransform(null);
        updatePreviewZoomMapUi();
    }

    private void clampPreviewPan() {
        if (textureView == null) return;
        float w = textureView.getWidth();
        float h = textureView.getHeight();
        if (w <= 0f || h <= 0f) return;
        float maxPanX = (w * (previewUiScale - 1f)) / 2f;
        float maxPanY = (h * (previewUiScale - 1f)) / 2f;
        previewUiPanX = Math.max(-maxPanX, Math.min(maxPanX, previewUiPanX));
        previewUiPanY = Math.max(-maxPanY, Math.min(maxPanY, previewUiPanY));
    }

    private void dispatchZoomPanToCamera(float zoomRatio) {
        try {
            Intent zoomIntent = RecordingControlIntents.setZoomRatio(
                requireContext(),
                zoomRatio,
                getCurrentNormalizedPreviewPanX(),
                getCurrentNormalizedPreviewPanY()
            );
            zoomIntent.setClass(requireContext(), RecordingService.class);
            requireContext().startService(zoomIntent);
        } catch (Exception e) {
            FLog.w(TAG, "Failed to dispatch pinch zoom update: " + e.getMessage());
        }
    }

    private void applyNormalizedPreviewPan(float normalizedPanX, float normalizedPanY) {
        float clampedPanX = Math.max(-1.0f, Math.min(1.0f, normalizedPanX));
        float clampedPanY = Math.max(-1.0f, Math.min(1.0f, normalizedPanY));
        if (textureView == null || previewUiScale <= 1.001f) {
            previewUiPanX = 0f;
            previewUiPanY = 0f;
            return;
        }

        float width = textureView.getWidth();
        float height = textureView.getHeight();
        float maxPanX = (width * (previewUiScale - 1f)) / 2f;
        float maxPanY = (height * (previewUiScale - 1f)) / 2f;
        previewUiPanX = -clampedPanX * maxPanX;
        previewUiPanY = -clampedPanY * maxPanY;
    }

    private float getCurrentNormalizedPreviewPanX() {
        if (textureView == null || previewUiScale <= 1.001f) {
            return 0f;
        }
        float maxPanX = (textureView.getWidth() * (previewUiScale - 1f)) / 2f;
        if (maxPanX <= 0f) {
            return 0f;
        }
        return Math.max(-1.0f, Math.min(1.0f, -previewUiPanX / maxPanX));
    }

    private float getCurrentNormalizedPreviewPanY() {
        if (textureView == null || previewUiScale <= 1.001f) {
            return 0f;
        }
        float maxPanY = (textureView.getHeight() * (previewUiScale - 1f)) / 2f;
        if (maxPanY <= 0f) {
            return 0f;
        }
        return Math.max(-1.0f, Math.min(1.0f, -previewUiPanY / maxPanY));
    }

    private void dispatchCurrentPreviewZoomPan() {
        if (sharedPreferencesManager == null) {
            return;
        }

        CameraType cam = sharedPreferencesManager.getCameraSelection();
        float normalizedPanX = getCurrentNormalizedPreviewPanX();
        float normalizedPanY = getCurrentNormalizedPreviewPanY();
        sharedPreferencesManager.setSpecificZoomRatio(cam, previewPinchZoomRatio);
        sharedPreferencesManager.setSpecificPan(cam, normalizedPanX, normalizedPanY);
        refreshZoomTileTintFromState();

        if (!isMyServiceRunning(com.fadcam.services.RecordingService.class)) {
            return;
        }

        try {
            Intent zoomIntent = com.fadcam.RecordingControlIntents.setZoomRatio(
                requireContext(),
                previewPinchZoomRatio,
                normalizedPanX,
                normalizedPanY
            );
            requireActivity().startService(zoomIntent);
        } catch (Exception e) {
            FLog.w(TAG, "Failed to dispatch preview pan update: " + e.getMessage());
        }
    }

    private void resetPreviewTransform() {
        previewUiScale = 1.0f;
        previewUiPanX = 0f;
        previewUiPanY = 0f;
        if (textureView != null) {
            textureView.setTransform(null);
        }
        // Keep the zoom HUD/label HONEST: the UI mirror resets to 1.0 but the real
        // camera zoom is untouched — show the actual zoom, never a forced "1.0x".
        updatePreviewZoomHudUi(previewPinchZoomRatio);
    }

    private void requestPreviewParentIntercept(View child, boolean disallow) {
        if (child == null) return;
        android.view.ViewParent parent = child.getParent();
        while (parent != null) {
            parent.requestDisallowInterceptTouchEvent(disallow);
            parent = parent.getParent();
        }
    }

    private void updateMainSwipeGestureGate(boolean isGestureActive) {
        if (!(getActivity() instanceof MainActivity)) return;
        ((MainActivity) getActivity()).setPreviewGestureInProgress(isGestureActive, previewPinchZoomRatio);
    }

    private void ensureTextureViewSurfaceForPreviewStart() {
        if (textureView == null || !textureView.isAvailable()) {
            return;
        }
        SurfaceTexture st = textureView.getSurfaceTexture();
        if (st == null) {
            return;
        }
        if (textureViewSurface != null) {
            try {
                textureViewSurface.release();
            } catch (Exception ignored) {
            }
        }
        textureViewSurface = new Surface(st);
    }

    private void schedulePreviewOnlySurfacePushBurst() {
        if (!isPreviewOnlyStartPending || !isAdded()) return;
        ensureTextureViewSurfaceForPreviewStart();
        if (textureView == null || textureViewSurface == null || !textureViewSurface.isValid()) return;
        updateServiceWithCurrentSurface(textureViewSurface, textureView.getWidth(), textureView.getHeight());
        textureView.postDelayed(() -> {
            if (isPreviewOnlyStartPending && textureViewSurface != null && textureViewSurface.isValid()) {
                updateServiceWithCurrentSurface(textureViewSurface, textureView.getWidth(), textureView.getHeight());
            }
        }, 160L);
        textureView.postDelayed(() -> {
            if (isPreviewOnlyStartPending && textureViewSurface != null && textureViewSurface.isValid()) {
                updateServiceWithCurrentSurface(textureViewSurface, textureView.getWidth(), textureView.getHeight());
            }
        }, 420L);
        textureView.postDelayed(() -> {
            if (isPreviewOnlyStartPending && textureViewSurface != null && textureViewSurface.isValid()) {
                updateServiceWithCurrentSurface(textureViewSurface, textureView.getWidth(), textureView.getHeight());
            }
        }, 760L);
    }

    private void schedulePreviewOnlyStartTimeout() {
        if (!isPreviewOnlyStartPending) {
            return;
        }
        long now = SystemClock.elapsedRealtime();
        if (previewOnlyStartPendingDeadlineMs <= 0L) {
            previewOnlyStartPendingDeadlineMs = now + 1800L;
        }
        long remainingMs = previewOnlyStartPendingDeadlineMs - now;
        if (remainingMs <= 0L) {
            isPreviewOnlyStartPending = false;
            previewOnlyStartPendingDeadlineMs = 0L;
            if (tvPreviewHint != null) {
                tvPreviewHint.setText(getPreviewEnableHintResId());
            }
            setHintVisibilityAnimated(true);
            return;
        }
        if (pendingPreviewOnlyStartTimeoutRunnable != null) {
            previewOnlyStartHandler.removeCallbacks(pendingPreviewOnlyStartTimeoutRunnable);
        }
        pendingPreviewOnlyStartTimeoutRunnable = () -> {
            if (!isAdded() || !isPreviewOnlyStartPending || isPreviewOnlyActive) {
                return;
            }
            long remaining = previewOnlyStartPendingDeadlineMs - SystemClock.elapsedRealtime();
            if (remaining > 0L) {
                previewOnlyStartHandler.postDelayed(pendingPreviewOnlyStartTimeoutRunnable, Math.min(remaining, 350L));
                return;
            }
            isPreviewOnlyStartPending = false;
            previewOnlyStartPendingDeadlineMs = 0L;
            if (tvPreviewHint != null) {
                tvPreviewHint.setText(getPreviewEnableHintResId());
            }
            setHintVisibilityAnimated(true);
            if (isVisible() && !isHidden()) {
                Toast.makeText(requireContext(), getString(R.string.home_preview_failed), Toast.LENGTH_SHORT).show();
            }
        };
        previewOnlyStartHandler.postDelayed(
                pendingPreviewOnlyStartTimeoutRunnable,
                Math.min(remainingMs, 1200L));
    }

    private void setupPreviewZoomHud() {
        if (btnPreviewZoomReset != null) {
            btnPreviewZoomReset.setOnClickListener(v -> {
                CameraType cam = sharedPreferencesManager.getCameraSelection();
                previewPinchZoomRatio = 1.0f;
                previewUiScale = 1.0f;
                previewUiPanX = 0f;
                previewUiPanY = 0f;
                sharedPreferencesManager.setSpecificZoomRatio(cam, 1.0f);
                applyPreviewTransform();
                updatePreviewZoomHudUi(1.0f);
                try {
                    Intent zoomIntent = RecordingControlIntents.setZoomRatio(requireContext(), 1.0f);
                    zoomIntent.setClass(requireContext(), RecordingService.class);
                    requireContext().startService(zoomIntent);
                } catch (Exception e) {
                    FLog.w(TAG, "Failed to dispatch zoom reset: " + e.getMessage());
                }
            });
        }
        // Init the HUD/label from the PERSISTED zoom so the label never shows a
        // stale default (e.g. "1.0x" while the saved zoom is 0.5x/2.0x).
        CameraType initCam = sharedPreferencesManager != null
                ? sharedPreferencesManager.getCameraSelection() : null;
        if (initCam != null) {
            previewPinchZoomRatio = sharedPreferencesManager.getSpecificZoomRatio(initCam);
        }
        updatePreviewZoomHudUi(previewPinchZoomRatio);
    }

    private void updatePreviewZoomHudUi(float zoomRatio) {
        updatePreviewZoomHudUi(zoomRatio, false);
    }

    private void updatePreviewZoomHudUi(float zoomRatio, boolean forceLabelPop) {
        if (containerPreviewZoomHud == null || textPreviewZoomHud == null) return;
        textPreviewZoomHud.setText(String.format(java.util.Locale.getDefault(), "%.1fx", zoomRatio));
        boolean show = zoomRatio > 1.01f;
        containerPreviewZoomHud.setVisibility(show ? View.VISIBLE : View.GONE);
        if (btnPreviewZoomReset != null) {
            btnPreviewZoomReset.setVisibility(show ? View.VISIBLE : View.GONE);
        }
        updatePreviewZoomMapUi();
        updateZoomTileLabel(zoomRatio, forceLabelPop);
    }

    /**
     * Torch-style status label for the zoom tile: shows the live zoom level
     * (e.g. "1.0x", "2.5x") bottom-right, with the same scale/fade animation
     * as the torch ON/OFF label. Orange when zoomed, default color otherwise.
     *
     * Edge cases:
     *  - During an active pinch/pan the text is updated IN PLACE (no scale/fade
     *    per frame — that flickered on every little movement).
     *  - When the value is unchanged (e.g. pan echo re-broadcasts the same
     *    ratio) only the color is synced — the animation never re-runs.
     */
    private void updateZoomTileLabel(float ratio) {
        updateZoomTileLabel(ratio, false);
    }

    private void updateZoomTileLabel(float ratio, boolean forcePop) {
        if (tileZoomLabel == null || !isAdded()) return;
        String text = String.format(java.util.Locale.US, "%.1fx", ratio);
        boolean active = ratio > 1.01f;
        if (!forcePop && (previewPinchGestureActive || isPanningPreview)) {
            tileZoomLabel.setText(text);
            tileZoomLabel.setTextColor(tileLabelColor(active));
            return;
        }
        if (!forcePop && tileZoomLabel.getText().toString().equals(text)) {
            tileZoomLabel.setTextColor(tileLabelColor(active));
            return;
        }
        animateTileLabel(tileZoomLabel, text, active);
    }

    /**
     * Torch-style status label for the exposure tile: shows the EV value
     * (e.g. "+0.0", "-0.7") bottom-right, with the same scale/fade animation
     * as the torch ON/OFF label. Orange when AE locked or compensated.
     * Unchanged values (broadcast echoes) only sync the color — no re-animation.
     */
    private void updateExposureTileLabel(int evIndex) {
        if (tileExpLabel == null || !isAdded()) return;
        float step = sharedPreferencesManager.getExposureCompensationStep();
        String text = String.format(java.util.Locale.US, "%+.1f", evIndex * step);
        boolean active = aeLocked || evIndex != 0;
        if (tileExpLabel.getText().toString().equals(text)) {
            tileExpLabel.setTextColor(tileLabelColor(active));
            return;
        }
        animateTileLabel(tileExpLabel, text, active);
    }

    /** Active → orange, Snow Veil → dark gray, otherwise white. */
    private int tileLabelColor(boolean active) {
        if (active) {
            return ContextCompat.getColor(requireContext(), R.color.orange_accent);
        }
        if ("Snow Veil".equals(sharedPreferencesManager.sharedPreferences.getString(
                Constants.PREF_APP_THEME, Constants.DEFAULT_APP_THEME))) {
            return Color.parseColor("#424242");
        }
        return android.graphics.Color.WHITE;
    }

    /** Scale/fade/overshoot animation for the tile status labels (torch-style). */
    private void animateTileLabel(TextView label, String text, boolean active) {
        label.setText(text);
        label.setTextColor(tileLabelColor(active));
        label.animate().cancel();
        label.setAlpha(0f);
        label.setScaleX(0.4f);
        label.setScaleY(0.4f);
        label.animate()
                .alpha(1f).scaleX(1f).scaleY(1f)
                .setDuration(220)
                .setInterpolator(new android.view.animation.OvershootInterpolator(1.2f))
                .start();
    }

    private void updatePreviewZoomMapUi() {
        if (containerPreviewZoomMap == null || viewPreviewZoomMapViewport == null || textureView == null) return;
        if (containerPreviewZoomMap instanceof ViewGroup) {
            ((ViewGroup) containerPreviewZoomMap).setClipChildren(true);
            ((ViewGroup) containerPreviewZoomMap).setClipToPadding(true);
        }
        int mapW;
        int mapH;
        String orientation = sharedPreferencesManager.getVideoOrientation();
        boolean portrait = !SharedPreferencesManager.isLandscapeOrientation(orientation);
        float density = getResources().getDisplayMetrics().density;
        if (portrait) {
            mapW = Math.round(42f * density);
            mapH = Math.round(56f * density);
        } else {
            mapW = Math.round(56f * density);
            mapH = Math.round(42f * density);
        }
        ViewGroup.LayoutParams mapLp = containerPreviewZoomMap.getLayoutParams();
        if (mapLp != null && (mapLp.width != mapW || mapLp.height != mapH)) {
            mapLp.width = mapW;
            mapLp.height = mapH;
            containerPreviewZoomMap.setLayoutParams(mapLp);
        }

        int actualMapW = containerPreviewZoomMap.getWidth() > 0 ? containerPreviewZoomMap.getWidth() : mapW;
        int actualMapH = containerPreviewZoomMap.getHeight() > 0 ? containerPreviewZoomMap.getHeight() : mapH;

        float scale = Math.max(1.0f, previewUiScale);
        int vpW = Math.max(8, Math.min(actualMapW, Math.round(actualMapW / scale)));
        int vpH = Math.max(8, Math.min(actualMapH, Math.round(actualMapH / scale)));
        ViewGroup.LayoutParams vpLp = viewPreviewZoomMapViewport.getLayoutParams();
        if (vpLp != null && (vpLp.width != vpW || vpLp.height != vpH)) {
            vpLp.width = vpW;
            vpLp.height = vpH;
            viewPreviewZoomMapViewport.setLayoutParams(vpLp);
        }

        float viewW = textureView.getWidth();
        float viewH = textureView.getHeight();
        float maxPanX = (viewW * (scale - 1f)) / 2f;
        float maxPanY = (viewH * (scale - 1f)) / 2f;
        float nx = 0.5f;
        float ny = 0.5f;
        if (maxPanX > 0f) {
            nx = (maxPanX - previewUiPanX) / (2f * maxPanX);
        }
        if (maxPanY > 0f) {
            ny = (maxPanY - previewUiPanY) / (2f * maxPanY);
        }
        nx = Math.max(0f, Math.min(1f, nx));
        ny = Math.max(0f, Math.min(1f, ny));
        float tx = (actualMapW - vpW) * nx;
        float ty = (actualMapH - vpH) * ny;
        tx = Math.max(0f, Math.min(Math.max(0f, actualMapW - vpW), tx));
        ty = Math.max(0f, Math.min(Math.max(0f, actualMapH - vpH), ty));
        viewPreviewZoomMapViewport.setTranslationX(tx);
        viewPreviewZoomMapViewport.setTranslationY(ty);
    }

    private void syncPreviewZoomStateFromPrefs(boolean forceResetPan) {
        if (sharedPreferencesManager == null) return;
        CameraType cam = sharedPreferencesManager.getCameraSelection();
        if (cam == null) return;
        float savedZoom = sharedPreferencesManager.getSpecificZoomRatio(cam);
        float savedPanX = sharedPreferencesManager.getSpecificPanX(cam);
        float savedPanY = sharedPreferencesManager.getSpecificPanY(cam);
        previewPinchZoomRatio = savedZoom;
        previewUiScale = Math.max(1.0f, Math.min(4.0f, savedZoom));
        if (forceResetPan || previewUiScale <= 1.001f) {
            previewUiPanX = 0f;
            previewUiPanY = 0f;
            isPanningPreview = false;
            previewLongPressTriggered = false;
            updateMainSwipeGestureGate(false);
        } else {
            applyNormalizedPreviewPan(savedPanX, savedPanY);
        }
        applyPreviewTransform();
        updatePreviewZoomHudUi(previewPinchZoomRatio);
        refreshZoomTileTintFromState();
    }

    private void refreshExposureTileTintFromState() {
        if (tileExp == null || !isAdded()) {
            return;
        }

        boolean isSnowVeilTheme = "Snow Veil".equals(
            sharedPreferencesManager.sharedPreferences.getString(
                Constants.PREF_APP_THEME,
                Constants.DEFAULT_APP_THEME
            )
        );

        if (aeLocked || currentEvIndex != 0) {
            tileExp.setTextColor(
                ContextCompat.getColor(requireContext(), R.color.orange_accent)
            );
        } else if (isSnowVeilTheme) {
            tileExp.setTextColor(Color.parseColor("#424242"));
        } else {
            android.util.TypedValue typedValue = new android.util.TypedValue();
            requireContext().getTheme().resolveAttribute(
                com.google.android.material.R.attr.colorOnSurface,
                typedValue,
                true
            );
            tileExp.setTextColor(typedValue.data);
        }

        tileExp.setScaleX(aeLocked ? 1.05f : 1f);
        tileExp.setScaleY(aeLocked ? 1.05f : 1f);
        updateExposureTileLabel(currentEvIndex);
    }

    private void refreshZoomTileTintFromState() {
        if (tileZoom == null || !isAdded() || sharedPreferencesManager == null) {
            return;
        }

        CameraType currentCamera = sharedPreferencesManager.getCameraSelection();
        float currentZoom = sharedPreferencesManager.getSpecificZoomRatio(currentCamera);
        boolean isSnowVeilTheme = "Snow Veil".equals(
            sharedPreferencesManager.sharedPreferences.getString(
                Constants.PREF_APP_THEME,
                Constants.DEFAULT_APP_THEME
            )
        );

        if (Math.abs(currentZoom - 1.0f) > 0.01f) {
            tileZoom.setTextColor(
                ContextCompat.getColor(requireContext(), R.color.orange_accent)
            );
        } else if (isSnowVeilTheme) {
            tileZoom.setTextColor(Color.parseColor("#424242"));
        } else {
            android.util.TypedValue typedValue = new android.util.TypedValue();
            requireContext().getTheme().resolveAttribute(
                com.google.android.material.R.attr.colorOnSurface,
                typedValue,
                true
            );
            tileZoom.setTextColor(typedValue.data);
        }
    }

    /**
     * Get hardware supported maximum zoom ratio for the given camera type.
     * Uses the same logic as VideoSettingsFragment.
     */
    private float getHardwareSupportedMaxZoomRatio(CameraType cam) {
        final float defaultMaxZoom = 5.0f; // legacy default
        Context ctx = getContext();
        if (ctx == null) return defaultMaxZoom;

        try {
            CameraManager manager = (CameraManager) ctx.getSystemService(
                Context.CAMERA_SERVICE
            );
            String id = getActualCameraIdForType(cam);
            if (id == null) return defaultMaxZoom;

            CameraCharacteristics ch = manager.getCameraCharacteristics(id);
            if (Build.VERSION.SDK_INT >= 30) {
                Range<Float> range = ch.get(
                    CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE
                );
                if (range != null) {
                    return range.getUpper();
                }
            }
        } catch (Exception e) {
            FLog.w(TAG, "Zoom ratio query failed: " + e.getMessage());
        }
        return defaultMaxZoom;
    }

    /**
     * Get the actual camera ID for the given camera type.
     * Helper method for zoom functionality.
     */
    private String getActualCameraIdForType(CameraType cameraType) {
        // DUAL_PIP doesn't map to a single camera — fall back to BACK for capability queries
        if (cameraType != null && cameraType.isDual()) {
            cameraType = CameraType.BACK;
        }
        try {
            if (cameraManager != null) {
                if (cameraType == CameraType.FRONT) {
                    // Find front camera
                    for (String id : cameraManager.getCameraIdList()) {
                        CameraCharacteristics chars =
                            cameraManager.getCameraCharacteristics(id);
                        Integer facing = chars.get(
                            CameraCharacteristics.LENS_FACING
                        );
                        if (
                            facing != null &&
                            facing == CameraCharacteristics.LENS_FACING_FRONT
                        ) {
                            return id;
                        }
                    }
                } else {
                    // Find back camera - use selected back camera if available
                    SharedPreferencesManager sp =
                        SharedPreferencesManager.getInstance(requireContext());
                    String selectedBackId = sp.getSelectedBackCameraId();
                    if (selectedBackId != null) {
                        return selectedBackId;
                    }
                    // Fallback to first available back camera
                    for (String id : cameraManager.getCameraIdList()) {
                        CameraCharacteristics chars =
                            cameraManager.getCameraCharacteristics(id);
                        Integer facing = chars.get(
                            CameraCharacteristics.LENS_FACING
                        );
                        if (
                            facing != null &&
                            facing == CameraCharacteristics.LENS_FACING_BACK
                        ) {
                            return id;
                        }
                    }
                }
            }
        } catch (Exception e) {
            FLog.w(
                TAG,
                "getActualCameraIdForType failed: " + e.getMessage()
            );
        }
        return null;
    }

    // Zoom methods removed - using navigation to settings instead

    // Zoom methods removed - using navigation to settings instead

    // Helper method removed - using navigation to settings instead

    private void setVideoBitrate() {
        try {
            videoBitrate = sharedPreferencesManager.getCurrentBitrate();
        } catch (Exception e) {
            videoBitrate = Utils.estimateBitrate(
                sharedPreferencesManager.getCameraResolution(),
                sharedPreferencesManager.getVideoFrameRate()
            );
        }
    }

    // --- Stop Recording ---
    private void stopRecording() {
        if (!isAdded() || getActivity() == null) {
            FLog.w(TAG, "Stop: Not attached");
            return;
        }
        if (recordingState == RecordingState.NONE) {
            FLog.w(TAG, "Stop clicked but state NONE?");
            return;
        } // Prevent multi-stop

        // ── Dual Camera path ──────────────────────────────────────────
        if (isDualRecordingActive) {
            stopDualRecording();
            return;
        }

        FLog.i(TAG, ">> stopRecording user action");
        disableInteractionButtons();
        FLog.d(TAG, "stopRecording: Btns disabled.");

        Intent stopIntent = new Intent(getActivity(), RecordingService.class);
        stopIntent.setAction(Constants.INTENT_ACTION_STOP_RECORDING);
        try {
            requireActivity().startService(stopIntent);
            FLog.i(TAG, "Sent STOP intent.");
        } catch (Exception e) {
            FLog.e(TAG, "Error sending STOP intent: ", e);
            Toast.makeText(
                getContext(),
                getString(R.string.home_error_stop_service),
                Toast.LENGTH_SHORT
            ).show();
            resetUIButtonsToIdleState();
            FLog.d(TAG, "stopIntent fail: UI Reset.");
        }
        vibrateTouch();
    }

    public void switchCamera() {
        // Prevent multiple simultaneous camera switches
        if (isCameraSwitchInProgress) {
            FLog.w(TAG, "Camera switch already in progress, ignoring duplicate request");
            return;
        }

        // ── Dual Camera path — swap PiP cameras ──────────────────────
        if (isDualRecordingActive) {
            swapDualCameras();
            Toast.makeText(getContext(),
                    getString(R.string.dual_cameras_swapped),
                    Toast.LENGTH_SHORT).show();
            return;
        }

        // Determine target camera type (opposite of current)
        CameraType currentType = sharedPreferencesManager.getCameraSelection();

        // DUAL_PIP toggle is handled by swapDualCameras() above — if we reach here with
        // DUAL_PIP it means the dual check didn't match (e.g. stale state). Ignore the tap.
        if (currentType.isDual()) {
            FLog.w(TAG, "toggleCamera: DUAL_PIP reached single-camera toggle path — ignoring");
            return;
        }

        CameraType targetType = (currentType == CameraType.BACK) ? CameraType.FRONT : CameraType.BACK;

        // Check if recording or preview-only is active
        if (isRecording() || isPreviewOnlyActive) {
            // Live switch during recording: send Intent to RecordingService
            FLog.d(TAG, "Recording active, initiating live camera switch: " + currentType + " → " + targetType);
            
            isCameraSwitchInProgress = true; // Set flag to prevent duplicate requests
            Intent switchIntent = new Intent(getActivity(), RecordingService.class);
            switchIntent.setAction(Constants.INTENT_ACTION_SWITCH_CAMERA);
            switchIntent.putExtra(Constants.INTENT_EXTRA_CAMERA_TYPE_SWITCH, targetType.toString());
            
            if (getActivity() != null) {
                getActivity().startService(switchIntent);
            } else {
                FLog.e(TAG, "Activity context is null, cannot send camera switch intent");
                Toast.makeText(getContext(), getString(R.string.home_error_no_activity_context), Toast.LENGTH_SHORT).show();
                isCameraSwitchInProgress = false;
                return;
            }

            // Show feedback - keep button ENABLED so user can see it's responsive
            vibrateTouch();
            Toast.makeText(getContext(),
                    getString(R.string.home_switching_to_camera, getString(targetType == CameraType.FRONT ? R.string.camera_front : R.string.camera_rear)),
                    Toast.LENGTH_SHORT).show();
            FLog.d(TAG, "Camera switch intent sent, button stays enabled for responsiveness");
        } else {
            // Not recording: update preference only (old behavior)
            // log removed
            
            sharedPreferencesManager.sharedPreferences
                .edit()
                .putString(
                    Constants.PREF_CAMERA_SELECTION,
                    targetType.toString()
                )
                .apply();

            String message = (targetType == CameraType.FRONT) 
                ? getString(R.string.switched_front_camera)
                : getString(R.string.switched_rear_camera);
            
            FLog.d(TAG, "Camera preference updated to " + targetType);
            vibrateTouch();
            Toast.makeText(getContext(), message, Toast.LENGTH_SHORT).show();
            updateMirrorButtonVisibilityAndState();
        }
    }

    // private class LocationHelper implements LocationListener {
    //
    // private LocationManager locationManager;
    // private double latitude;
    // private double longitude;
    //
    // public LocationHelper(LocationManager locationManager) {
    // this.locationManager = locationManager;
    // }
    //
    // public void startListening() {
    // locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 0, 0,
    // this);
    // }
    //
    // @Override
    // public void onLocationChanged(Location location) {
    // latitude = location.getLatitude();
    // longitude = location.getLongitude();
    // }
    //
    // public String getLocationText() {
    // return String.format(Locale.getDefault(), "%.2f, %.2f", latitude, longitude);
    // }
    // }

    /** Starts observing the real torch state of the device. Idempotent. */
    private void ensureHomeTorchCallback() {
        if (homeTorchCallbackRegistered) {
            return;
        }
        if (cameraManager == null) {
            try {
                cameraManager = (CameraManager) requireContext()
                        .getSystemService(Context.CAMERA_SERVICE);
            } catch (Exception e) {
                return;
            }
        }
        if (cameraManager == null) {
            return;
        }
        // Provisional value until the callback reports the hardware state (the
        // registration delivers the current state, so a stale preference is
        // corrected immediately).
        isTorchOn = sharedPreferencesManager.sharedPreferences
                .getBoolean(Constants.PREF_TORCH_STATE, false);
        try {
            homeTorchCallback = new CameraManager.TorchCallback() {
                @Override
                public void onTorchModeChanged(@NonNull String cameraId, boolean enabled) {
                    if (!isAdded()) {
                        return;
                    }
                    isTorchOn = enabled;
                    sharedPreferencesManager.sharedPreferences
                            .edit()
                            .putBoolean(Constants.PREF_TORCH_STATE, enabled)
                            .apply();
                    updateTorchUI(enabled);
                }

                @Override
                public void onTorchModeUnavailable(@NonNull String cameraId) {
                    if (!isAdded() || !isTorchOn) {
                        return;
                    }
                    // While recording, the RecordingService owns the torch; a camera
                    // becoming unavailable there is transient and must not clear it.
                    if (isRecordingOrPaused() || isPreviewOnlyActive) {
                        return;
                    }
                    // Camera closed (recording stopped, app switched): the torch is
                    // off in reality even though the preference still says on.
                    isTorchOn = false;
                    sharedPreferencesManager.sharedPreferences
                            .edit()
                            .putBoolean(Constants.PREF_TORCH_STATE, false)
                            .apply();
                    updateTorchUI(false);
                }
            };
            cameraManager.registerTorchCallback(homeTorchCallback, null);
            homeTorchCallbackRegistered = true;
        } catch (Exception e) {
            FLog.w(TAG, "Torch callback registration failed: " + e.getMessage());
        }
    }

    /**
     * Reads the ACTUAL torch state from the device for every flash-capable camera
     * and updates the button. Used on resume so a torch left on by a previous run
     * (or switched off externally) is shown correctly.
     */
    private void reconcileTorchStateWithHardware() {
        // Nothing to compute from a capability; the callback delivers the truth.
        // This method exists so resume has one explicit entry point that paints the
        // current value instead of trusting a preference read.

        // The callback has already corrected the value if any torch is lit. Do not
        // fabricate a state here; just paint what we believe.
        updateTorchUI(isTorchOn);
    }

    private void teardownHomeTorchCallback() {
        if (!homeTorchCallbackRegistered || cameraManager == null || homeTorchCallback == null) {
            return;
        }
        try {
            cameraManager.unregisterTorchCallback(homeTorchCallback);
        } catch (Exception ignored) {
        }
        homeTorchCallbackRegistered = false;
        homeTorchCallback = null;
    }

    @Override
    public void onDestroyView() {
        teardownHomeTorchCallback();
        // Clean up preview avatar animators
        stopBubbleRotation(); // calls stopHomeBlinkLoop + breathing + floating
        stopHeaderBlinkLoop(); // clean up header logo blink loop
        
        // Unregister GPS provider change receiver
        if (gpsProviderReceiver != null) {
            try {
                requireContext().unregisterReceiver(gpsProviderReceiver);
            } catch (IllegalArgumentException ignored) {}
            gpsProviderReceiver = null;
        }
        
        super.onDestroyView();
        TorchService.setHomeFragment(null);

        // Safely unregister the torch receiver
        if (torchReceiver != null) {
            try {
                requireContext().unregisterReceiver(torchReceiver);
            } catch (IllegalArgumentException e) {
                FLog.w(
                    TAG,
                    "Torch receiver was not registered or already unregistered"
                );
            }
            torchReceiver = null;
        }

        // Clean up executor service
        if (executorService != null && !executorService.isShutdown()) {
            executorService.shutdown();
            executorService = null;
        }

        // Clean up all update handlers to prevent leaks
        cleanupUpdateHandlers();
        updateMainSwipeGestureGate(false);
        if (pendingPreviewOnlyStartTimeoutRunnable != null) {
            previewOnlyStartHandler.removeCallbacks(pendingPreviewOnlyStartTimeoutRunnable);
        }

        // Clean up helper
        if (fragmentHelper != null) {
            fragmentHelper.onDestroy();
            fragmentHelper = null;
        }
        
        // Clean up debounced runnables
        if (debouncedStartRecording != null) {
            debouncedStartRecording.cancel();
            debouncedStartRecording = null;
        }
        if (debouncedStopRecording != null) {
            debouncedStopRecording.cancel();
            debouncedStopRecording = null;
        }
    }

    public boolean isRecording() {
        return recordingState.equals(RecordingState.IN_PROGRESS);
    }

    public boolean isPaused() {
        return recordingState.equals(RecordingState.PAUSED);
    }

    /**
     * True when the current pause keeps the camera/encoder alive because the remote
     * server is streaming, so the preview must stay visible instead of showing the
     * frozen-frame overlay.
     */
    private boolean isPausedWithLiveView() {
        return recordingState.equals(RecordingState.PAUSED) && pausedWithLiveView;
    }

    private void initializeTorch() {
        cameraManager = (CameraManager) requireContext().getSystemService(
            Context.CAMERA_SERVICE
        );
        View wrapper = getView() != null ? getView().findViewById(R.id.torch_btn_wrapper) : null;
        try {
            cameraId = getCameraWithFlash();
            if (cameraId == null) {
                buttonTorchSwitch.setEnabled(false);
                // INSTANT visibility at init — animating here (or hiding at all)
                // re-centers the whole control row on the first frames, which the
                // user sees as the buttons appearing LEFT then jumping to their
                // real position. Keep the wrapper visible, just disabled.
                if (wrapper != null) {
                    wrapper.setVisibility(View.VISIBLE);
                    wrapper.setAlpha(1f);
                    wrapper.setTranslationX(0f);
                }
            } else {
                buttonTorchSwitch.setEnabled(true);
                if (wrapper != null) {
                    wrapper.setVisibility(View.VISIBLE);
                    wrapper.setAlpha(1f);
                    wrapper.setTranslationX(0f);
                }
            }
        } catch (CameraAccessException e) {
            FLog.e(TAG, "Camera access error: " + e.getMessage());
            e.printStackTrace();
            buttonTorchSwitch.setEnabled(false);
            if (wrapper != null) {
                wrapper.setVisibility(View.VISIBLE);
                wrapper.setAlpha(1f);
                wrapper.setTranslationX(0f);
            }
        }
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private void setupTorchButton() {
        if (buttonTorchSwitch == null) {
            FLog.e(TAG, "buttonTorchSwitch is null, cannot set up listener.");
            return;
        }

        // Pill-style tap animation for the torch control.
        // Torch: its status label scales in sync with the button.
        Utils.attachPressScaleWithCompanions(buttonTorchSwitch, 1.06f, torchStatusLabel);

        // Initial state update
        // updateTorchButtonState(isTorchOn); // This might be called too early,
        // consider moving or ensuring isTorchOn is accurate

        buttonTorchSwitch.setOnClickListener(v -> {
            if (!isAdded() || getContext() == null) {
                FLog.w(
                    TAG,
                    "Torch button clicked, but fragment not fully ready."
                );
                return;
            }

            if (isRecordingOrPaused() || isPreviewOnlyActive) {
                boolean dualRunning = isMyServiceRunning(DualCameraRecordingService.class);
                FLog.d(
                    TAG,
                    "Recording active. Sending toggle intent. dualRunning=" + dualRunning + ", isTorchOn=" +
                    isTorchOn
                );
                Intent serviceIntent = new Intent(
                    getContext(),
                    dualRunning ? DualCameraRecordingService.class : RecordingService.class
                );
                serviceIntent.setAction(
                    Constants.INTENT_ACTION_TOGGLE_RECORDING_TORCH
                );
                try {
                    ServiceStartPolicy.startRecordingAction(requireContext(), serviceIntent);
                } catch (Exception e) {
                    FLog.e(
                        TAG,
                        "Error starting RecordingService for torch toggle",
                        e
                    );
                }
            } else {
                FLog.d(
                    TAG,
                    "Not recording. Toggling torch directly. Current isTorchOn: " +
                    isTorchOn
                );
                // Assuming toggleTorch() correctly handles CameraManager.setTorchMode,
                // updates isTorchOn field, and calls updateTorchUI().
                toggleTorch();
            }
        });

        // Long press opens torch options dialog
        buttonTorchSwitch.setOnLongClickListener(v -> {
            if (!isAdded() || getContext() == null) return false;
            performHapticFeedback();
            showTorchOptionsDialog();
            return true;
        });

        // Initialize and register the broadcast receiver for torch state changes from
        // the service
        // This is important for when the service toggles the torch (e.g., during
        // recording)
        // and the UI needs to reflect that change.
        if (torchReceiver == null) {
            // Ensure it's initialized only once
            initializeTorchReceiver();
        }
        if (getContext() != null && !isTorchReceiverRegistered) {
            // Check context and registration status
            // method(setupTorchButton_correct_torch_receiver_registration)-----
            IntentFilter filter = new IntentFilter(
                Constants.BROADCAST_ON_TORCH_STATE_CHANGED
            );
            androidx.core.content.ContextCompat.registerReceiver(
                    requireContext(),
                    torchReceiver,
                    filter,
                    androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED
            );
            // method(setupTorchButton_correct_torch_receiver_registration)-----
            isTorchReceiverRegistered = true;
            FLog.d(
                TAG,
                "Torch state change receiver registered in setupTorchButton."
            );
        }
        // Fetch initial torch state and update UI (if not already handled by
        // onResume/onStart)
        // This part might need careful placement depending on overall lifecycle
        // management
        // For now, assuming 'isTorchOn' is correctly initialized elsewhere (e.g.
        // initializeTorch())
        // and 'updateTorchUI' correctly updates the button.
        // updateTorchUI(isTorchOn); // This updates the button drawable
    }

    // Ensure toggleTorch method exists and correctly uses
    // CameraManager.setTorchMode
    // and updates the local isTorchOn variable and calls updateTorchUI.
    private void toggleTorch() {
        if (cameraManager == null) {
            FLog.e(TAG, "CameraManager not available to toggle torch.");
            return;
        }

        // Read torch source preferences
        android.content.SharedPreferences torchPrefs =
                getContext().getSharedPreferences(com.fadcam.Constants.PREFS_NAME, android.content.Context.MODE_PRIVATE);
        String torchSource = torchPrefs.getString(Constants.PREF_SELECTED_TORCH_SOURCE, null);
        boolean bothTorches = torchPrefs.getBoolean(Constants.PREF_BOTH_TORCHES_ENABLED, false);

        // If "both torches" is selected, toggle both cameras' torches
        if (bothTorches) {
            toggleBothTorches(torchSource);
            return;
        }

        // Otherwise use the selected torch source, or fall back to current camera
        String targetCameraId = null;
        if ("back".equals(torchSource)) {
            targetCameraId = getBackCameraIdWithFlash();
        } else if ("front".equals(torchSource)) {
            targetCameraId = getFrontCameraIdWithFlash();
        }

        // If no torch source was configured or not found, fall back to current camera
        if (targetCameraId == null) {
            targetCameraId = getCameraIdForTorch();
        }

        if (targetCameraId == null) {
            FLog.e(TAG, "No valid camera ID found for torch.");
            return;
        }

        try {
            isTorchOn = !isTorchOn;
            cameraManager.setTorchMode(targetCameraId, isTorchOn);

            // Update SharedPreferences so RemoteStreamManager can read current torch state
            android.content.SharedPreferences prefs = getContext().getSharedPreferences(com.fadcam.Constants.PREFS_NAME, android.content.Context.MODE_PRIVATE);
            prefs.edit()
                .putBoolean(Constants.PREF_TORCH_STATE, isTorchOn)
                .apply();

            // Same heartbeat haptic as the torch shortcut intent, for consistency.
            try {
                if (isAdded() && getContext() != null) {
                    com.fadcam.Utils.vibrateTorchShortcut(requireContext(), isTorchOn);
                }
            } catch (Exception ignored) {
            }

            FLog.d(
                TAG,
                "Torch toggled directly via CameraManager. New state: " +
                isTorchOn +
                " for camera " +
                targetCameraId
            );
            updateTorchUI(isTorchOn); // Update button appearance and any other UI
        } catch (CameraAccessException e) {
            FLog.e(TAG, "Failed to toggle torch directly", e);
            isTorchOn = !isTorchOn; // Revert state on error
            updateTorchUI(isTorchOn); // Update UI back
            Utils.showQuickToast(getContext(), "Error toggling torch.");
        } catch (IllegalArgumentException e) {
            FLog.e(
                TAG,
                "Failed to toggle torch: Camera device " +
                targetCameraId +
                " is no longer connected or available.",
                e
            );
            // This can happen if the camera is closed or in use by another app.
            // Reset torch state and UI.
            isTorchOn = false;
            updateTorchUI(false);
            Utils.showQuickToast(getContext(), "Torch unavailable.");
        }
    }

    /** Toggles both back and front torches simultaneously. */
    private void toggleBothTorches(String preferredSource) {
        String backId = getBackCameraIdWithFlash();
        String frontId = getFrontCameraIdWithFlash();

        if (backId == null && frontId == null) {
            FLog.e(TAG, "No torch cameras available for both-torch toggle.");
            return;
        }

        try {
            isTorchOn = !isTorchOn;
            if (backId != null) {
                cameraManager.setTorchMode(backId, isTorchOn);
            }
            if (frontId != null) {
                cameraManager.setTorchMode(frontId, isTorchOn);
            }

            android.content.SharedPreferences prefs = getContext().getSharedPreferences(com.fadcam.Constants.PREFS_NAME, android.content.Context.MODE_PRIVATE);
            prefs.edit()
                .putBoolean(Constants.PREF_TORCH_STATE, isTorchOn)
                .apply();

            // Same heartbeat haptic as the torch shortcut intent, for consistency.
            try {
                if (isAdded() && getContext() != null) {
                    com.fadcam.Utils.vibrateTorchShortcut(requireContext(), isTorchOn);
                }
            } catch (Exception ignored) {
            }

            FLog.d(TAG, "Both torches toggled. New state: " + isTorchOn);
            updateTorchUI(isTorchOn);
        } catch (CameraAccessException e) {
            FLog.e(TAG, "Failed to toggle both torches", e);
            isTorchOn = !isTorchOn;
            updateTorchUI(isTorchOn);
            Utils.showQuickToast(getContext(), "Error toggling torches.");
        }
    }

    private String getBackCameraIdWithFlash() {
        try {
            if (cameraManager == null) return null;
            // First try the user's selected back camera
            String preferredId = sharedPreferencesManager.getSelectedBackCameraId();
            if (preferredId != null) {
                CameraCharacteristics chars = cameraManager.getCameraCharacteristics(preferredId);
                Boolean flash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                Integer facing = chars.get(CameraCharacteristics.LENS_FACING);
                if (Boolean.TRUE.equals(flash) && facing != null && facing == CameraCharacteristics.LENS_FACING_BACK) {
                    return preferredId;
                }
            }
            // Fallback: find any back camera with flash
            for (String id : cameraManager.getCameraIdList()) {
                CameraCharacteristics chars = cameraManager.getCameraCharacteristics(id);
                Boolean flash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                Integer facing = chars.get(CameraCharacteristics.LENS_FACING);
                if (Boolean.TRUE.equals(flash) && facing != null && facing == CameraCharacteristics.LENS_FACING_BACK) {
                    return id;
                }
            }
        } catch (CameraAccessException e) {
            FLog.w(TAG, "Error finding back camera with flash", e);
        }
        return null;
    }

    private String getFrontCameraIdWithFlash() {
        try {
            if (cameraManager == null) return null;
            for (String id : cameraManager.getCameraIdList()) {
                CameraCharacteristics chars = cameraManager.getCameraCharacteristics(id);
                Boolean flash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                Integer facing = chars.get(CameraCharacteristics.LENS_FACING);
                if (Boolean.TRUE.equals(flash) && facing != null && facing == CameraCharacteristics.LENS_FACING_FRONT) {
                    return id;
                }
            }
        } catch (CameraAccessException e) {
            FLog.w(TAG, "Error finding front camera with flash", e);
        }
        return null;
    }

    private String getCameraIdForTorch() {
        // This method should return the ID of the camera that HomeFragment
        // is currently configured to use for its general operations (like preview if it
        // had one, or torch).
        // It might be based on SharedPreferencesManager.getCameraSelection() and
        // SharedPreferencesManager.getSelectedBackCameraId()
        // This is a simplified placeholder. You need to ensure this returns the
        // correct, active camera ID.
        if (this.cameraId != null) return this.cameraId; // If HomeFragment already has a determined primary camera ID

        // Fallback or more complex logic to determine the appropriate camera ID:
        try {
            if (cameraManager == null && getContext() != null) {
                cameraManager = (CameraManager) getContext().getSystemService(
                    Context.CAMERA_SERVICE
                );
            }
            if (cameraManager == null) return null;

            CameraType selectedType =
                sharedPreferencesManager.getCameraSelection();
            if (selectedType == CameraType.FRONT) {
                for (String id : cameraManager.getCameraIdList()) {
                    CameraCharacteristics characteristics =
                        cameraManager.getCameraCharacteristics(id);
                    Integer facing = characteristics.get(
                        CameraCharacteristics.LENS_FACING
                    );
                    Boolean flashAvailable = characteristics.get(
                        CameraCharacteristics.FLASH_INFO_AVAILABLE
                    );
                    if (
                        facing != null &&
                        facing == CameraCharacteristics.LENS_FACING_FRONT &&
                        flashAvailable != null &&
                        flashAvailable
                    ) {
                        return id;
                    }
                }
            } else {
                // BACK
                String preferredBackId =
                    sharedPreferencesManager.getSelectedBackCameraId();
                if (preferredBackId != null) {
                    CameraCharacteristics characteristics =
                        cameraManager.getCameraCharacteristics(preferredBackId);
                    Integer facing = characteristics.get(
                        CameraCharacteristics.LENS_FACING
                    );
                    Boolean flashAvailable = characteristics.get(
                        CameraCharacteristics.FLASH_INFO_AVAILABLE
                    );
                    if (
                        facing != null &&
                        facing == CameraCharacteristics.LENS_FACING_BACK &&
                        flashAvailable != null &&
                        flashAvailable
                    ) {
                        return preferredBackId;
                    }
                }
                // Fallback to default back camera if preferred is not suitable or not found
                for (String id : cameraManager.getCameraIdList()) {
                    CameraCharacteristics characteristics =
                        cameraManager.getCameraCharacteristics(id);
                    Integer facing = characteristics.get(
                        CameraCharacteristics.LENS_FACING
                    );
                    Boolean flashAvailable = characteristics.get(
                        CameraCharacteristics.FLASH_INFO_AVAILABLE
                    );
                    if (
                        facing != null &&
                        facing == CameraCharacteristics.LENS_FACING_BACK &&
                        flashAvailable != null &&
                        flashAvailable
                    ) {
                        return id; // Return first available back camera with flash
                    }
                }
            }
        } catch (CameraAccessException e) {
            FLog.e(TAG, "Error accessing camera for torch ID", e);
        }
        return null; // No suitable camera found
    }

    private void updateTorchButtonState(boolean isOn) {
        if (buttonTorchSwitch != null) {
            buttonTorchSwitch.setIcon(
                AppCompatResources.getDrawable(
                    requireContext(),
                    R.drawable.ic_flashlight_on
                )
            );
            buttonTorchSwitch.setEnabled(true);
        }
    }

    // ── Torch options bottom sheet (uses same picker pattern as settings) ──

    private void showTorchOptionsDialog() {
        if (!isAdded() || getActivity() == null) return;

        if (isRecordingInProgress()) {
            Toast.makeText(requireContext(), R.string.torch_recording_note, Toast.LENGTH_SHORT).show();
            return;
        }

        android.content.SharedPreferences prefs = requireContext().getSharedPreferences(com.fadcam.Constants.PREFS_NAME, android.content.Context.MODE_PRIVATE);
        String currentSource = prefs.getString(Constants.PREF_SELECTED_TORCH_SOURCE, null);
        boolean bothEnabled = prefs.getBoolean(Constants.PREF_BOTH_TORCHES_ENABLED, false);

        // Detect available torch sources
        CameraManager cameraManager = (CameraManager) requireContext().getSystemService(Context.CAMERA_SERVICE);
        if (cameraManager == null) return;

        try {
            String backCameraId = null;
            String frontCameraId = null;
            boolean hasBackTorch = false;
            boolean hasFrontTorch = false;

            for (String cameraId : cameraManager.getCameraIdList()) {
                CameraCharacteristics characteristics = cameraManager.getCameraCharacteristics(cameraId);
                Boolean hasFlash = characteristics.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                Integer facing = characteristics.get(CameraCharacteristics.LENS_FACING);
                if (hasFlash != null && hasFlash) {
                    if (facing != null && facing == CameraCharacteristics.LENS_FACING_BACK) {
                        backCameraId = cameraId;
                        hasBackTorch = true;
                    } else if (facing != null && facing == CameraCharacteristics.LENS_FACING_FRONT) {
                        frontCameraId = cameraId;
                        hasFrontTorch = true;
                    }
                }
            }

            ArrayList<com.fadcam.ui.picker.OptionItem> items = new ArrayList<>();
            if (hasBackTorch) {
                items.add(new com.fadcam.ui.picker.OptionItem("back", getString(R.string.torch_back)));
            }
            if (hasFrontTorch) {
                items.add(new com.fadcam.ui.picker.OptionItem("front", getString(R.string.torch_front)));
            }
            if (hasBackTorch && hasFrontTorch) {
                items.add(new com.fadcam.ui.picker.OptionItem("both", getString(R.string.torch_both)));
            }

            String currentId;
            if (bothEnabled) {
                currentId = "both";
            } else if (currentSource != null) {
                // Convert saved camera ID back to label ("back"/"front") for picker display
                if (currentSource.equals(backCameraId)) {
                    currentId = "back";
                } else if (currentSource.equals(frontCameraId)) {
                    currentId = "front";
                } else {
                    currentId = null;  // Invalid saved ID, use fallback
                }
            } else {
                currentId = null;
            }
            
            // If no valid currentId, default to first available
            if (currentId == null) {
                currentId = hasBackTorch ? "back" : (hasFrontTorch ? "front" : null);
            }

            if (currentId == null) {
                Toast.makeText(requireContext(), getString(R.string.home_no_torch), Toast.LENGTH_SHORT).show();
                return;
            }

            final String fBackId = backCameraId;
            final String fFrontId = frontCameraId;
            final boolean fHasBack = hasBackTorch;
            final boolean fHasFront = hasFrontTorch;

            final String resultKey = "picker_result_torch";
            getParentFragmentManager().setFragmentResultListener(resultKey, getViewLifecycleOwner(), (key, bundle) -> {
                String sel = bundle.getString(com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SELECTED_ID);
                if (sel == null) return;

                android.content.SharedPreferences.Editor editor = prefs.edit();
                editor.putBoolean(Constants.PREF_BOTH_TORCHES_ENABLED, "both".equals(sel));
                // Map descriptive labels back to actual camera IDs for CameraManager.setTorchMode()
                String torchIdToSave;
                if ("back".equals(sel)) {
                    torchIdToSave = fBackId;    // e.g. "0"
                } else if ("front".equals(sel)) {
                    torchIdToSave = fFrontId;   // e.g. "2"
                } else {
                    torchIdToSave = null;        // "both" mode — TorchService iterates all
                }
                editor.putString(Constants.PREF_SELECTED_TORCH_SOURCE, torchIdToSave);
                editor.apply();

                FLog.d(TAG, "Saved torch settings - Both: " + "both".equals(sel) + ", Source: " + sel + ", CameraId: " + torchIdToSave);
                Toast.makeText(requireContext(), getString(R.string.home_torch_set, sel), Toast.LENGTH_SHORT).show();
            });

            com.fadcam.ui.picker.PickerBottomSheetFragment sheet =
                    com.fadcam.ui.picker.PickerBottomSheetFragment.newInstance(
                            getString(R.string.torch_options_title), items, currentId, resultKey,
                            "Choose which torch to use. Applies to both idle and recording torch toggle.");
            sheet.show(getParentFragmentManager(), "torch_options_picker");
        } catch (CameraAccessException e) {
            FLog.e(TAG, "Error accessing camera for torch options: " + e.getMessage());
        }
    }

    private String getCameraWithFlash() throws CameraAccessException {
        for (String id : cameraManager.getCameraIdList()) {
            CameraCharacteristics characteristics =
                cameraManager.getCameraCharacteristics(id);
            Boolean flashAvailable = characteristics.get(
                CameraCharacteristics.FLASH_INFO_AVAILABLE
            );
            if (flashAvailable != null && flashAvailable) {
                return id;
            }
        }
        return null;
    }

    @SuppressWarnings("deprecation") // getRunningServices only returns own-app services on API 26+, which is exactly what we check
    private boolean isRecordingInProgress() {
        ActivityManager manager =
            (ActivityManager) requireContext().getSystemService(
                Context.ACTIVITY_SERVICE
            );
        for (ActivityManager.RunningServiceInfo service : manager.getRunningServices(
            Integer.MAX_VALUE
        )) {
            if (
                RecordingService.class.getName().equals(
                    service.service.getClassName()
                )
                || DualCameraRecordingService.class.getName().equals(
                    service.service.getClassName()
                )
            ) {
                return true;
            }
        }
        return false;
    }

    public void updateTorchUI(boolean isOn) {
        if (isAdded() && getActivity() != null) {
            getActivity().runOnUiThread(() -> {
                    try {
                        // Ensure buttonTorchSwitch is not null
                        if (buttonTorchSwitch == null) {
                            FLog.w(
                                "TorchDebug",
                                "updateTorchUI: buttonTorchSwitch is null, cannot update."
                            );
                            return;
                        }

                        buttonTorchSwitch.setIcon(
                            AppCompatResources.getDrawable(
                                requireContext(),
                                R.drawable.ic_flashlight_on // Icon itself might not need to change, selector handles tint
                            )
                        );
                        buttonTorchSwitch.setSelected(isOn); // This controls the visual feedback (e.g., tint)
                        // Yellow border when the torch is ON.
                        buttonTorchSwitch.setBackgroundResource(isOn
                                ? R.drawable.control_button_bg_yellow
                                : R.drawable.control_button_bg);

                        // ON/OFF label — same green/red + scale/fade/overshoot
                        // animation as the custom AvatarToggleView status label.
                        if (torchStatusLabel != null) {
                            torchStatusLabel.setText(isOn ? "ON" : "OFF");
                            // Neutral palette matching the cam-switch button (white on / gray off).
                            torchStatusLabel.setTextColor(isOn ? 0xFFFFFFFF : 0xFFB0BEC5);
                            torchStatusLabel.animate().cancel();
                            torchStatusLabel.setAlpha(0f);
                            torchStatusLabel.setScaleX(0.4f);
                            torchStatusLabel.setScaleY(0.4f);
                            torchStatusLabel.animate()
                                    .alpha(1f).scaleX(1f).scaleY(1f)
                                    .setDuration(220)
                                    .setInterpolator(new android.view.animation.OvershootInterpolator(1.2f))
                                    .start();
                        }

                        // Store the torch state
                        isTorchOn = isOn;

                        // Check if we're in Snow Veil theme and reapply special tinting
                        String currentTheme =
                            sharedPreferencesManager.sharedPreferences.getString(
                                com.fadcam.Constants.PREF_APP_THEME,
                                Constants.DEFAULT_APP_THEME
                            );
                        if ("Snow Veil".equals(currentTheme)) {
                            // For Snow Veil theme, we need to manually handle the icon tint
                            if (isOn) {
                                // Use yellow/amber color for ON state
                                buttonTorchSwitch.setIconTint(
                                    ColorStateList.valueOf(
                                        Color.parseColor("#FFC107")
                                    )
                                );
                            } else {
                                // Use black for OFF state
                                buttonTorchSwitch.setIconTint(
                                    ColorStateList.valueOf(Color.BLACK)
                                );
                            }
                        }

                        // DO NOT set enabled state here; it's handled by recording state UI methods.
                        FLog.d(
                            "TorchDebug",
                            "Torch UI updated (selected state): " +
                            isOn +
                            ", Enabled: " +
                            buttonTorchSwitch.isEnabled()
                        );
                    } catch (Exception e) {
                        FLog.e(
                            "TorchDebug",
                            "Error updating torch UI: " + e.getMessage()
                        );
                    }
                });
        }
    }

    private void setupAppLogoLongPressListener(View view) {
        if (ivAppTitle != null) {
            ivAppTitle.setOnLongClickListener(v -> {
                performHapticFeedback();
                FLog.i(
                    TAG,
                    "App logo long-pressed. Navigating to TrashFragment manually."
                );
                // Navigate to TrashFragment manually
                try {
                    TrashFragment trashFragment = new TrashFragment();
                    FragmentManager fragmentManager =
                        getParentFragmentManager(); // Use getParentFragmentManager
                    FragmentTransaction fragmentTransaction =
                        fragmentManager.beginTransaction();

                    // Add fade in animation
                    fragmentTransaction.setCustomAnimations(
                        android.R.animator.fade_in,
                        android.R.animator.fade_out,
                        android.R.animator.fade_in,
                        android.R.animator.fade_out
                    );

                    // Make the overlay container visible with a fade effect
                    View overlayContainer = requireActivity().findViewById(
                        R.id.overlay_fragment_container
                    );
                    if (overlayContainer != null) {
                        // First make it visible but transparent
                        overlayContainer.setVisibility(View.VISIBLE);
                        overlayContainer.setAlpha(0f);

                        // Then animate to fully visible
                        overlayContainer
                            .animate()
                            .alpha(1f)
                            .setDuration(250)
                            .setListener(null);
                    } else {
                        FLog.e(
                            TAG,
                            "R.id.overlay_fragment_container not found in MainActivity! Cannot show TrashFragment."
                        );
                        Toast.makeText(
                            getContext(),
                            getString(R.string.home_error_trash_container),
                            Toast.LENGTH_SHORT
                        ).show();
                        return true; // Consume click but don't proceed
                    }

                    fragmentTransaction.replace(
                        R.id.overlay_fragment_container,
                        trashFragment
                    );
                    fragmentTransaction.addToBackStack(null);
                    fragmentTransaction.commit();
                } catch (Exception e) {
                    FLog.e(TAG, "Manual navigation to TrashFragment failed.", e);
                    Toast.makeText(
                        getContext(),
                        getString(R.string.home_error_trash),
                        Toast.LENGTH_SHORT
                    ).show();
                }
                return true; // Consume the long click
            });
        }
    }

    /**
     * Plays a nice slide-up reveal animation for the app logo in the header.
     * Matches the timing and style of the bottom navigation dock reveal.
     */
    private void startLogoRevealAnimation() {
        if (ivAppTitle == null) return;

        // Only animate once per process session — skip if already played
        // (e.g. returning after switching to FadRec/other mode).
        if (sLogoAnimationPlayed) {
            ivAppTitle.setAlpha(1f);
            ivAppTitle.setTranslationY(0f);
            return;
        }

        // Respect system animation scale (accessibility)
        if (isAnimationDisabled(ivAppTitle)) {
            ivAppTitle.setAlpha(1f);
            ivAppTitle.setTranslationY(0f);
            sLogoAnimationPlayed = true;
            return;
        }

        // The logo is static. The slide-in started from alpha 0 after a layout post, which left
        // the header empty for the first frames and read as a late-loading logo on slower
        // devices.
        sLogoAnimationPlayed = true;
        ivAppTitle.setTranslationY(0f);
        ivAppTitle.setAlpha(1f);
    }

    /**
     * Returns true if the user has disabled animations via accessibility or
     * developer options (global animation scale = 0).
     */
    private boolean isAnimationDisabled(View view) {
        try {
            android.content.ContentResolver cr = view.getContext().getContentResolver();
            float scale = android.provider.Settings.Global.getFloat(cr,
                    android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
            return scale == 0f;
        } catch (Exception ignored) {
            return false;
        }
    }

    // ── Header Logo Style (Default FadCam text vs Animated Avatar) ──────────

    /**
     * Reads the header logo preference and swaps the header ImageView between
     * the static FadCam logo and a small animated avatar that blinks.
     * Safe to call repeatedly (e.g. on resume) — only mutates when the pref changes.
     */
    private void applyHeaderLogoStyle() {
        if (ivAppTitle == null || sharedPreferencesManager == null) return;
        String style = sharedPreferencesManager.sharedPreferences.getString(
                Constants.PREF_HEADER_LOGO_STYLE, Constants.HEADER_LOGO_DEFAULT);

        if (Constants.HEADER_LOGO_AVATAR.equals(style)) {
            // Show the avatar idle drawable (respects eye color) and start blink loop.
            ivAppTitle.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
            ivAppTitle.setImageResource(resolveHomeDrawable(RES_IDLE));
            startHeaderBlinkLoop();
        } else {
            // Restore default FadCam text logo.
            stopHeaderBlinkLoop();
            ivAppTitle.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
            ivAppTitle.setImageResource(com.fadcam.utils.BrandAssets.logo());
        }
    }

    /** Starts a random blink loop on the header logo avatar. */
    private void startHeaderBlinkLoop() {
        stopHeaderBlinkLoop();
        // Initial delay before first blink
        scheduleNextHeaderBlink(2000 + headerBlinkRandom.nextInt(2000));
    }

    private void scheduleNextHeaderBlink(long delayMs) {
        headerBlinkRunnable = () -> {
            if (ivAppTitle == null || !ivAppTitle.isAttachedToWindow()) return;
            // Only blink when still in avatar mode
            String style = (sharedPreferencesManager != null)
                    ? sharedPreferencesManager.sharedPreferences.getString(
                            Constants.PREF_HEADER_LOGO_STYLE, Constants.HEADER_LOGO_DEFAULT)
                    : Constants.HEADER_LOGO_DEFAULT;
            if (!Constants.HEADER_LOGO_AVATAR.equals(style)) return;

            ivAppTitle.setImageResource(resolveHomeDrawable(RES_BLINK));
            android.graphics.drawable.Drawable d = ivAppTitle.getDrawable();
            if (d instanceof android.graphics.drawable.Animatable2) {
                ((android.graphics.drawable.Animatable2) d).registerAnimationCallback(
                    new android.graphics.drawable.Animatable2.AnimationCallback() {
                        @Override public void onAnimationEnd(android.graphics.drawable.Drawable drawable) {
                            if (ivAppTitle != null && ivAppTitle.isAttachedToWindow()) {
                                ivAppTitle.setImageResource(resolveHomeDrawable(RES_IDLE));
                                scheduleNextHeaderBlink(3000 + headerBlinkRandom.nextInt(3000));
                            }
                        }
                    });
                ((android.graphics.drawable.Animatable2) d).start();
            } else if (d instanceof android.graphics.drawable.Animatable) {
                ((android.graphics.drawable.Animatable) d).start();
                ivAppTitle.postDelayed(() -> {
                    if (ivAppTitle != null && ivAppTitle.isAttachedToWindow()) {
                        ivAppTitle.setImageResource(resolveHomeDrawable(RES_IDLE));
                        scheduleNextHeaderBlink(3000 + headerBlinkRandom.nextInt(3000));
                    }
                }, 260);
            }
        };
        headerBlinkHandler.postDelayed(headerBlinkRunnable, delayMs);
    }

    /** Stops the header blink loop. */
    private void stopHeaderBlinkLoop() {
        if (headerBlinkRunnable != null) {
            headerBlinkHandler.removeCallbacks(headerBlinkRunnable);
            headerBlinkRunnable = null;
        }
    }

    /**
     * Wires the "Stats" card to navigate to the Records tab.
     * Applies only to Home and is safe across configuration changes.
     */
    private void setupStatsCardNavigation(@NonNull View root) {
        try {
            CardView stats = root.findViewById(R.id.cardStats);
            if (stats == null) return;
            stats.setClickable(true);
            stats.setFocusable(true);
            stats.setOnClickListener(v -> {
                performHapticFeedback();
                try {
                    if (getActivity() instanceof com.fadcam.MainActivity) {
                        com.fadcam.MainActivity act = (com.fadcam.MainActivity) getActivity();
                        act.switchFragment(1, true);
                    }
                } catch (Exception e) {
                    FLog.e(TAG, "Failed to navigate to Records from Stats card", e);
                }
            });
        } catch (Exception e) {
            FLog.e(TAG, "setupStatsCardNavigation error", e);
        }
    }

    private void initializeViews(View view) {
        homeRootLayout = (view instanceof ConstraintLayout) ? (ConstraintLayout) view : null;
        tvCameraTitle = view.findViewById(R.id.tvCameraTitle);
        tvCameraSubtitle = view.findViewById(R.id.tvCameraSubtitle);
        ivCameraIcon = view.findViewById(R.id.ivCameraIcon);
        // Seed the mark before the first camera-state callback, so the row never shows
        // the XML default for a frame after the user has already chosen a lens.
        if (ivCameraIcon != null) {
            int iconRes = com.fadcam.CameraType.FRONT.equals(
                    SharedPreferencesManager.getInstance(requireContext()).getCameraSelection())
                    ? R.drawable.ic_camera_front
                    : R.drawable.ic_camera_back;
            ivCameraIcon.setImageResource(iconRes);
            ivCameraIcon.setTag(R.id.ivCameraIcon, iconRes);
        }
        tvEstimateTitle = view.findViewById(R.id.tvEstimateTitle);
        tvEstimateSubtitle = view.findViewById(R.id.tvEstimateSubtitle);
        ivEstimateIcon = view.findViewById(R.id.ivEstimateIcon);
        tvSpaceTitle = view.findViewById(R.id.tvSpaceTitle);
        tvSpaceSubtitle = view.findViewById(R.id.tvSpaceSubtitle);
        storageProgressRing = view.findViewById(R.id.storageProgressRing);
        // ...existing code...
        tvElapsedTitle = view.findViewById(R.id.tvElapsedTitle);
        viewElapsedCompact = view.findViewById(R.id.viewElapsedCompact);
        tvElapsedSubtitle = view.findViewById(R.id.tvElapsedSubtitle);
        tvElapsedReadable = view.findViewById(R.id.tvElapsedReadable);
        if (tvElapsedReadable != null) {
            tvElapsedReadable.setVisibility(View.GONE);
        }
        if (sharedPreferencesManager != null) {
            sharedPreferencesManager.sharedPreferences.edit()
                    .remove(Constants.PREF_SCREEN_RECORDING_ELAPSED_TIME_LABELS)
                    .apply();
        }
        cardElapsedHero = view.findViewById(R.id.cardElapsedHero);
        tvElapsedStateIcon = view.findViewById(R.id.tvElapsedStateIcon);
        ivElapsedAccent = view.findViewById(R.id.ivElapsedAccent);
        layoutElapsedContent = view.findViewById(R.id.layoutElapsedContent);
        layoutElapsedMetaRow = view.findViewById(R.id.layoutElapsedMetaRow);
        rowStorageAvailable = view.findViewById(R.id.rowStorageAvailable);
        rowEstimateTime = view.findViewById(R.id.rowEstimateTime);
        rowCamera = view.findViewById(R.id.rowCamera);
        // Pill-style tap animation for all tappable rail rows.
        // Wide full-width rows: smaller scale (1.03) so the growth stays subtle.
        Utils.attachPressScale(rowStorageAvailable, 1.03f, false);
        Utils.attachPressScale(rowEstimateTime, 1.03f, false);
        Utils.attachPressScale(rowCamera, 1.03f, false);
        Utils.attachPressScale(view.findViewById(R.id.cardClock), 1.03f, false);
        Utils.attachPressScale(view.findViewById(R.id.cardStats), 1.03f, false);
        cameraRowUiInitialized = false;
        layoutCards = view.findViewById(R.id.layoutCards);
        layoutCardRailSection = view.findViewById(R.id.layoutCardRailSection);
        leftPanel = view.findViewById(R.id.leftPanel);
        rightPanel = view.findViewById(R.id.rightPanel);
        cardRailTogglePortrait = view.findViewById(R.id.cardRailTogglePortrait);
        // Tiny arrow (38x16dp): bigger press scale so the animation is visible.
        Utils.attachPressScale(cardRailTogglePortrait, 1.15f);
        cardRailToggleLandscape = view.findViewById(R.id.cardRailToggleLandscape);
        ivCardRailTogglePortrait = view.findViewById(R.id.ivCardRailTogglePortrait);
        ivCardRailToggleLandscape = view.findViewById(R.id.ivCardRailToggleLandscape);
        tvRemainingTitle = null;
        tvRemainingSubtitle = null;
        btnHamburgerMenu = view.findViewById(R.id.btnHamburgerMenu);
        // Small 24dp icon: bigger press scale so the animation is clearly visible.
        Utils.attachPressScale(btnHamburgerMenu, 1.15f);
        hamburgerBadgeDot = view.findViewById(R.id.hamburgerBadgeDot);
        ivAppTitle = view.findViewById(R.id.ivAppTitle);
        if (ivAppTitle != null) {
            // Both editions ship their own header wordmark; same dimensions, different art.
            ivAppTitle.setImageResource(com.fadcam.utils.BrandAssets.logo());
        }
        // Set up header logo click handler for Privacy Black Mode
        if (ivAppTitle != null) {
            ivAppTitle.setOnClickListener(v -> {
                if (sharedPreferencesManager.isPrivacyBlackModeEnabled()) {
                    Intent intent = new Intent(requireContext(), PrivacyBlackActivity.class);
                    startActivity(intent);
                } else {
                    Toast.makeText(requireContext(), R.string.privacy_black_enable_needed_hint, Toast.LENGTH_SHORT).show();
                }
            });
        }

        // Hamburger badge only shows "Update" when an update is available.
        // (The "What's New" badge is handled by the sidebar fragment itself.)
        // It starts GONE from XML — the update check in onStart() will show it.

        // Set up hamburger menu click handler
        if (btnHamburgerMenu != null) {
            btnHamburgerMenu.setOnClickListener(v -> {
                HomeSidebarFragment sidebar = HomeSidebarFragment.newInstance();
                sidebar.show(getParentFragmentManager(), "HomeSidebar");
            });
        }

        // When a control button appears/disappears, the center-aligned row
        // re-lays out — animate those position changes so the remaining buttons
        // SLIDE horizontally to make space instead of teleporting. The appearing/
        // disappearing button itself animates via animateControlButtonScale().
        // (Safe at cold start now: the torch wrapper never hides/shows at init,
        // so no startup slide is triggered.)
        try {
            View controlsRow = view.findViewById(R.id.layoutControls);
            if (controlsRow instanceof android.widget.LinearLayout) {
                android.animation.LayoutTransition lt = new android.animation.LayoutTransition();
                lt.setDuration(260);
                lt.setStartDelay(android.animation.LayoutTransition.CHANGE_APPEARING, 0);
                lt.setStartDelay(android.animation.LayoutTransition.CHANGE_DISAPPEARING, 0);
                lt.setAnimator(android.animation.LayoutTransition.APPEARING, null);
                lt.setAnimator(android.animation.LayoutTransition.DISAPPEARING, null);
                ((android.widget.LinearLayout) controlsRow).setLayoutTransition(lt);
            }
        } catch (Exception e) {
            FLog.w(TAG, "LayoutTransition setup failed: " + e.getMessage());
        }

        tvPreviewPlaceholder = view.findViewById(R.id.tvPreviewPlaceholder);
        tvPreviewHint = view.findViewById(R.id.tvPreviewHint);
        buttonStartStop = view.findViewById(R.id.buttonStartStop);
        buttonPauseResume = view.findViewById(R.id.buttonPauseResume);
        buttonCamSwitch = view.findViewById(R.id.buttonCamSwitch);
        buttonMirrorSwitch = view.findViewById(R.id.buttonMirrorSwitch);
        cardPreview = view.findViewById(R.id.cardPreview); // Assuming R.id.cardPreview exists

        // MaterialButton applies a theme background tint over custom backgrounds,
        // which would flatten our gradient drawables to a solid dark color.
        // Strip the tint so the colored-glass backgrounds render as designed.
        try {
            com.google.android.material.button.MaterialButton[] glassButtons = {
                (com.google.android.material.button.MaterialButton) view.findViewById(R.id.buttonTorchSwitch),
                (com.google.android.material.button.MaterialButton) view.findViewById(R.id.buttonStartStop),
                (com.google.android.material.button.MaterialButton) view.findViewById(R.id.buttonPauseResume),
                (com.google.android.material.button.MaterialButton) view.findViewById(R.id.buttonFadRecMute),
                (com.google.android.material.button.MaterialButton) view.findViewById(R.id.buttonCamSwitch),
                (com.google.android.material.button.MaterialButton) view.findViewById(R.id.buttonMirrorSwitch)
            };
            for (com.google.android.material.button.MaterialButton b : glassButtons) {
                if (b != null) b.setBackgroundTintList(null);
            }
        } catch (Exception e) {
            FLog.w(TAG, "Failed to strip MaterialButton tints: " + e.getMessage());
        }

        // GPS warning banner
        View bannerGpsWarning = view.findViewById(R.id.banner_gps_warning);
        View btnDismissGpsBanner = view.findViewById(R.id.btn_dismiss_gps_banner);
        if (btnDismissGpsBanner != null && bannerGpsWarning != null) {
            btnDismissGpsBanner.setOnClickListener(v -> bannerGpsWarning.setVisibility(View.GONE));
        }
        updateGpsWarningBanner();

        // Register GPS provider change listener for real-time banner updates
        gpsProviderReceiver = new GpsProviderReceiver();
        IntentFilter gpsFilter = new IntentFilter(android.location.LocationManager.PROVIDERS_CHANGED_ACTION);
        requireContext().registerReceiver(gpsProviderReceiver, gpsFilter);

        // Listen for location-related pref changes so the banner updates immediately
        // when the user toggles location watermark or motion lab features
        sharedPreferencesManager.sharedPreferences
            .registerOnSharedPreferenceChangeListener((sp, key) -> {
                if (key != null && (key.startsWith("location_") || key.startsWith("embed_location")
                        || key.startsWith("watermark_location") || key.startsWith("motion_"))) {
                    updateGpsWarningBanner();
                }
                if (key != null && (SharedPreferencesManager.PREF_MAX_RECORDING_DURATION_OPTION.equals(key)
                        || SharedPreferencesManager.PREF_MAX_RECORDING_DURATION_CUSTOM_SECONDS.equals(key))) {
                    refreshQuickTimerValue();
                }
            });

        btnFullscreenPreview = view.findViewById(R.id.btnFullscreenPreview);
        btnCaptureShotPreview = view.findViewById(R.id.btnCaptureShotPreview);
        btnQuickMuteAudio = view.findViewById(R.id.btnQuickMuteAudio);
        btnQuickTimer = view.findViewById(R.id.btnQuickTimer);
        tvQuickTimerValue = view.findViewById(R.id.tvQuickTimerValue);
        ivQuickMuteIcon = view.findViewById(R.id.ivQuickMuteIcon);
        tvQuickMuteLabel = view.findViewById(R.id.tvQuickMuteLabel);
        quickActionsRow = view.findViewById(R.id.quick_actions_row);
        containerPreviewZoomHud = view.findViewById(R.id.containerPreviewZoomHud);
        textPreviewZoomHud = view.findViewById(R.id.textPreviewZoomHud);
        containerPreviewZoomMap = view.findViewById(R.id.containerPreviewZoomMap);
        viewPreviewZoomMapViewport = view.findViewById(R.id.viewPreviewZoomMapViewport);
        btnPreviewZoomReset = view.findViewById(R.id.btnPreviewZoomReset);
        setupFullscreenButton();
        setupCaptureShotButton();
        setupQuickMuteButton();
        setupQuickTimerButton();
        setupQuickActionsReorder();
        setupPreviewZoomHud();
        // NOTE: quick-action press haptics live inside the reorder gesture's
        // ACTION_DOWN (handleQuickActionGesture) — attaching a second
        // OnTouchListener here would REPLACE the reorder gesture listener and
        // kill long-press rearrange mode entirely (S20 FE report).
        vibrator = androidx.core.content.ContextCompat.getSystemService(requireActivity(), Vibrator.class);

        // Initialize pause button to be visibly disabled from the start
        if (buttonPauseResume != null) {
            buttonPauseResume.setEnabled(false);
            buttonPauseResume.setAlpha(0.5f);
        }

        // Clock related views
        cardClock = view.findViewById(R.id.cardClock); // Corrected ID
        tvClock = view.findViewById(R.id.tvClock);
        tvDateEnglish = view.findViewById(R.id.tvDateEnglish);
        tvDateArabic = view.findViewById(R.id.tvDateArabic);
        layoutClockInner = view.findViewById(R.id.layoutClockInner);
        layoutClockContent = view.findViewById(R.id.layoutClockContent);

        // Stats views — split label/value layout
        tvVideoCount = view.findViewById(R.id.tvVideoCount);
        tvVideoSize = view.findViewById(R.id.tvVideoSize);
        tvSpaceTotal = view.findViewById(R.id.tvSpaceTotal);
        setupHomeCustomizationListeners();
        syncElapsedDisplayModeViews();
        applyElapsedAlignmentPreference();
        applyElapsedSizePreference();
        applyElapsedFontPreference();
        applyElapsedFlagPreference();
        applyStorageIndicatorStylePreference();
        applyStorageTotalVisibilityPreference();
        applyTimeLeftAccentPreference();
        updateElapsedHeroAppearance();
        applyCardRailFoldedState(false);
        setupCardRailToggle();

        // Torch button (already initialized elsewhere, but good to have it
        // consistently)
        buttonTorchSwitch = view.findViewById(R.id.buttonTorchSwitch);
        torchStatusLabel = view.findViewById(R.id.torch_status_label);
        mirrorStatusLabel = view.findViewById(R.id.mirror_status_label);
        updateMirrorButtonVisibilityAndState(false); // instant on cold start

        // Bind preview avatar views (replace bubble + CCTV icon)
        ivPreviewAvatar = view.findViewById(R.id.iv_preview_avatar);
        ivPreviewEyeOverlay = view.findViewById(R.id.iv_preview_eye_overlay);
        ivWakeSun = view.findViewById(R.id.iv_wake_sun);
        zzzHomeBadgeGroup = view.findViewById(R.id.zzz_home_badge_group);
        tvHomeZ1 = view.findViewById(R.id.tv_home_zzz_1);
        tvHomeZ2 = view.findViewById(R.id.tv_home_zzz_2);
        tvHomeZ3 = view.findViewById(R.id.tv_home_zzz_3);

        // Compact overlay handling removed: we now use PickerBottomSheetFragment for
        // controls.

        // Initialize other views as needed here.
        // textureView is handled by setupTextureView
    }

    /**
     * Called in onResume to initialise or resume the preview-area avatar animation.
     * Replaces the old bubble-rotation animation; keeps the same call-sites.
     * Home avatar is ALWAYS sleeping — it only shows when the camera feed is not visible,
     * so there is no "awake" state needed here.
     */
    /**
     * Called by the launch splash overlay before it starts moving. Hides the real
     * avatar and freezes its idle animation so the overlay is the only visible
     * avatar; returns the target view for exact bounds measurement.
     */
    public View beginSplashTransition() {
        if (ivPreviewAvatar == null || getView() == null || isHidden()) {
            com.fadcam.FLog.d("SplashAvatar", "begin: unavailable avatar="
                    + (ivPreviewAvatar != null) + " view=" + (getView() != null)
                    + " hidden=" + isHidden());
            return null;
        }
        View avatarArea = getView().findViewById(R.id.fl_preview_avatar);
        if (avatarArea == null) {
            com.fadcam.FLog.d("SplashAvatar", "begin: no avatar container");
            return null;
        }
        if (ivPreviewAvatar.getWidth() <= 0 || ivPreviewAvatar.getHeight() <= 0) {
            com.fadcam.FLog.d("SplashAvatar", "begin: avatar not laid out "
                    + ivPreviewAvatar.getWidth() + "x" + ivPreviewAvatar.getHeight());
            return null;
        }
        // The avatar container may still be GONE on a cold start (it flips visible
        // only after the service reports its preview state). It must be visible for
        // the landing measurement, so show it here.
        if (avatarArea.getVisibility() != View.VISIBLE) {
            avatarArea.setVisibility(View.VISIBLE);
        }

        // Establish a still, sleeping Home state WITHOUT starting any animator.
        // Calling applyHomeAvatarState() here started the moon twinkle and the
        // avatar breathing while the overlay was still fading, which is what made
        // the moon flash brighter than normal as Home was revealed.
        stopHomeBlinkLoop();
        stopHomeBreathing();
        stopHomeFloatingZAnims();
        if (ambianceTwinkleAnim != null) {
            ambianceTwinkleAnim.cancel();
            ambianceTwinkleAnim = null;
        }
        homeAvatarLastEnabled = false;
        View ambiance = getView().findViewById(R.id.iv_sleep_ambiance);
        if (ambiance != null) {
            ambiance.animate().cancel();
            ambiance.setScaleX(1f);
            ambiance.setScaleY(1f);
            ambiance.setAlpha(0.55f);
        }
        if (ivWakeSun != null) {
            ivWakeSun.animate().cancel();
            ivWakeSun.setAlpha(0f);
        }
        if (zzzHomeBadgeGroup != null) {
            // Lay the badge out now, while the overlay still covers Home, and keep
            // it at alpha 0. Making it VISIBLE at the landing frame instead forced
            // a layout pass on the exact frame the avatar lands (a dropped frame).
            resetHomeZLetters();
            zzzHomeBadgeGroup.setAlpha(1f);
            zzzHomeBadgeGroup.setVisibility(View.VISIBLE);
            zzzHomeBadgeGroup.setAlpha(0f);
        }
        ivPreviewAvatar.setImageResource(R.drawable.toggle_off);
        ivPreviewAvatar.setAlpha(1f);
        ivPreviewAvatar.setScaleX(1f);
        ivPreviewAvatar.setScaleY(1f);
        ivPreviewAvatar.setTranslationY(0f);
        ivPreviewAvatar.setVisibility(View.INVISIBLE);
        splashTransitionActive = true;
        if (splashHandoffTimeout != null) {
            splashHandoffHandler.removeCallbacks(splashHandoffTimeout);
        }
        splashHandoffTimeout = () -> {
            if (splashTransitionActive) cancelSplashTransition();
        };
        splashHandoffHandler.postDelayed(splashHandoffTimeout, 5000L);
        return ivPreviewAvatar;
    }

    /** Called when the splash overlay has landed on the avatar's exact bounds. */
    public void finishSplashTransition() {
        if (!splashTransitionActive) return;
        splashTransitionActive = false;
        clearSplashHandoffTimeout();
        if (ivPreviewAvatar == null) return;
        // Match the first frame of startHomeBreathing() so the swap is invisible.
        ivPreviewAvatar.setAlpha(0.62f);
        ivPreviewAvatar.setScaleX(0.96f);
        ivPreviewAvatar.setScaleY(0.96f);
        ivPreviewAvatar.setTranslationY(0f);
        ivPreviewAvatar.setVisibility(View.VISIBLE);
        applyHomeAvatarState(false, false);
        if (zzzHomeBadgeGroup != null) {
            zzzHomeBadgeGroup.setAlpha(1f);
        }
    }

    /**
     * The real Home zzz badge, so the launch overlay can land its own badge on
     * exactly the same pixels instead of approximating the offset.
     */
    public View getSplashHandoffZzzBadge() {
        return zzzHomeBadgeGroup;
    }

    /** True while the launch overlay owns the avatar and it must not be touched. */
    public boolean isSplashTransitionActive() {
        return splashTransitionActive;
    }

    /** Restores the real avatar if the splash overlay is interrupted. */
    public void cancelSplashTransition() {
        splashTransitionActive = false;
        clearSplashHandoffTimeout();
        if (ivPreviewAvatar == null) return;
        ivPreviewAvatar.setAlpha(1f);
        ivPreviewAvatar.setScaleX(1f);
        ivPreviewAvatar.setScaleY(1f);
        ivPreviewAvatar.setTranslationY(0f);
        ivPreviewAvatar.setVisibility(View.VISIBLE);
        applyHomeAvatarState(false, false);
    }

    private void clearSplashHandoffTimeout() {
        if (splashHandoffTimeout != null) {
            splashHandoffHandler.removeCallbacks(splashHandoffTimeout);
            splashHandoffTimeout = null;
        }
    }

    private void startBubbleRotation() {
        if (ivPreviewAvatar == null) return;
        if (splashTransitionActive) return;
        clearSplashHandoffTimeout();
        ivPreviewAvatar.setVisibility(View.VISIBLE);
        applyHomeAvatarState(false, false); // always sleeping in home fragment
    }

    /**
     * Suspends avatar animations (call on onPause / tab hidden).
     * Keeps the visual state — animations resume on next startBubbleRotation().
     */
    private void stopBubbleRotation() {
        stopHomeBlinkLoop();
        if (ambianceTwinkleAnim != null) { ambianceTwinkleAnim.cancel(); ambianceTwinkleAnim = null; }
        if (ivWakeSun != null) { ivWakeSun.animate().cancel(); }
        if (homeBreathingAnimator != null) { homeBreathingAnimator.cancel(); homeBreathingAnimator = null; }
        if (homeAvatarFloatAnim != null) { homeAvatarFloatAnim.cancel(); homeAvatarFloatAnim = null; }
        if (ivPreviewAvatar != null) { ivPreviewAvatar.setScaleX(1f); ivPreviewAvatar.setScaleY(1f); ivPreviewAvatar.setTranslationY(0f); }
        for (ObjectAnimator a : homeFloatingZAnims) a.cancel();
        homeFloatingZAnims.clear();
    }

    // ── Preview Avatar Animation Logic ───────────────────────────────────────

    /**
     * Applies awake (enabled=true) or sleeping (enabled=false) state to the home
     * preview avatar, mirroring the sidebar toggle behaviour.
     *
     * @param enabled true = awake (toggle_on_idle + blink loop)
     * @param animate true = play transition animations; false = instant state
     */
    private void applyHomeAvatarState(boolean enabled, boolean animate) {
        if (ivPreviewAvatar == null) return;
        homeAvatarLastEnabled = enabled;

        if (enabled) {
            stopHomeBlinkLoop();
            stopHomeBreathing();
            ivPreviewAvatar.setAlpha(1.0f);
            // Cancel twinkle + animate moon out, spin sun in
            if (ambianceTwinkleAnim != null) { ambianceTwinkleAnim.cancel(); ambianceTwinkleAnim = null; }
            if (getView() != null) {
                View ivAmbiance = getView().findViewById(R.id.iv_sleep_ambiance);
                if (ivAmbiance != null) {
                    ivAmbiance.animate().cancel();
                    ivAmbiance.animate().alpha(0f).scaleX(0.75f).scaleY(0.75f)
                        .setDuration(280)
                        .setInterpolator(new android.view.animation.AccelerateInterpolator())
                        .start();
                }
                if (ivWakeSun != null) {
                    ivWakeSun.animate().cancel();
                    ivWakeSun.setAlpha(0f);
                    ivWakeSun.setScaleX(0.2f);
                    ivWakeSun.setScaleY(0.2f);
                    ivWakeSun.setRotation(-30f);
                    ivWakeSun.animate()
                        .alpha(1f).scaleX(1f).scaleY(1f).rotation(0f)
                        .setDuration(520)
                        .setInterpolator(new android.view.animation.OvershootInterpolator(1.5f))
                        .start();
                }
            }
            // Hide zzz
            if (zzzHomeBadgeGroup != null) {
                if (animate && zzzHomeBadgeGroup.getVisibility() == View.VISIBLE) {
                    zzzHomeBadgeGroup.animate().alpha(0f).setDuration(180).withEndAction(() -> {
                        zzzHomeBadgeGroup.setVisibility(View.GONE);
                        zzzHomeBadgeGroup.setAlpha(1f);
                        resetHomeZLetters();
                    }).start();
                } else {
                    zzzHomeBadgeGroup.setVisibility(View.GONE);
                    resetHomeZLetters();
                }
            }
            if (animate) {
                // Wake-up AVD → idle + blink
                ivPreviewAvatar.setImageResource(resolveHomeDrawable(RES_WAKE));
                // Post-delay ensures drawable is fully loaded before animation starts
                ivPreviewAvatar.post(() -> {
                    android.graphics.drawable.Drawable d = ivPreviewAvatar.getDrawable();
                    if (d instanceof android.graphics.drawable.Animatable2) {
                        ((android.graphics.drawable.Animatable2) d).clearAnimationCallbacks();
                        ((android.graphics.drawable.Animatable2) d).registerAnimationCallback(
                            new android.graphics.drawable.Animatable2.AnimationCallback() {
                                @Override public void onAnimationEnd(android.graphics.drawable.Drawable drawable) {
                                    if (ivPreviewAvatar != null && ivPreviewAvatar.isAttachedToWindow()) {
                                        ivPreviewAvatar.setImageResource(resolveHomeDrawable(RES_IDLE));
                                        startHomeBlinkLoop();
                                    }
                                }
                            });
                        ((android.graphics.drawable.Animatable2) d).start();
                    } else if (d instanceof android.graphics.drawable.Animatable) {
                        ((android.graphics.drawable.Animatable) d).start();
                        ivPreviewAvatar.postDelayed(() -> {
                            if (ivPreviewAvatar != null && ivPreviewAvatar.isAttachedToWindow()) {
                                ivPreviewAvatar.setImageResource(resolveHomeDrawable(RES_IDLE));
                                startHomeBlinkLoop();
                            }
                        }, 480);
                    }
                });
            } else {
                ivPreviewAvatar.setImageResource(resolveHomeDrawable(RES_IDLE));
                startHomeBlinkLoop();
            }

        } else {
            stopHomeBlinkLoop();
            // NOTE: startHomeBreathing() is intentionally NOT called here.
            // It is called inside afterOff (after the sleep AVD finishes) so the breathing
            // alpha-pulse does not immediately dim the avatar and mask the sleep animation.
            // Sun fades out (if visible), moon rises back in with slow twinkle
            if (getView() != null) {
                View ivAmbiance = getView().findViewById(R.id.iv_sleep_ambiance);
                // Dismiss sun
                if (ivWakeSun != null && ivWakeSun.getAlpha() > 0.02f) {
                    ivWakeSun.animate().cancel();
                    ivWakeSun.animate().alpha(0f).scaleX(0.4f).scaleY(0.4f).rotation(20f)
                        .setDuration(220)
                        .setInterpolator(new android.view.animation.AccelerateInterpolator())
                        .start();
                }
                // Moon rises back in (or starts twinkle directly if already visible)
                if (ivAmbiance != null) {
                    ivAmbiance.animate().cancel();
                    if (ivAmbiance.getAlpha() < 0.1f) {
                        // Was hidden by wake animation — animate back in
                        ivAmbiance.setScaleX(0.8f);
                        ivAmbiance.setScaleY(0.8f);
                        ivAmbiance.animate().alpha(0.55f).scaleX(1f).scaleY(1f)
                            .setDuration(380)
                            .setInterpolator(new android.view.animation.DecelerateInterpolator(1.2f))
                            .withEndAction(() -> {
                                if (!isAdded() || getView() == null || ivAmbiance.getAlpha() < 0.1f) return;
                                if (ambianceTwinkleAnim != null) ambianceTwinkleAnim.cancel();
                                ambianceTwinkleAnim = ObjectAnimator.ofFloat(ivAmbiance, "alpha", 0.55f, 1.0f);
                                ambianceTwinkleAnim.setDuration(3500);
                                ambianceTwinkleAnim.setRepeatCount(ObjectAnimator.INFINITE);
                                ambianceTwinkleAnim.setRepeatMode(ObjectAnimator.REVERSE);
                                ambianceTwinkleAnim.setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator());
                                ambianceTwinkleAnim.start();
                            }).start();
                    } else {
                        // Already visible — reset scale and just start twinkle
                        ivAmbiance.setScaleX(1f);
                        ivAmbiance.setScaleY(1f);
                        if (ambianceTwinkleAnim != null) ambianceTwinkleAnim.cancel();
                        ambianceTwinkleAnim = ObjectAnimator.ofFloat(ivAmbiance, "alpha", 0.55f, 1.0f);
                        ambianceTwinkleAnim.setDuration(3500);
                        ambianceTwinkleAnim.setRepeatCount(ObjectAnimator.INFINITE);
                        ambianceTwinkleAnim.setRepeatMode(ObjectAnimator.REVERSE);
                        ambianceTwinkleAnim.setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator());
                        ambianceTwinkleAnim.start();
                    }
                }
            }

            if (animate) {
                ivPreviewAvatar.setAlpha(1f); // ensure full brightness before sleep AVD plays
                ivPreviewAvatar.setImageResource(resolveHomeDrawable(RES_SLEEP));
                // Post-delay ensures drawable is fully loaded before animation starts
                ivPreviewAvatar.post(() -> {
                    android.graphics.drawable.Drawable d = ivPreviewAvatar.getDrawable();
                    Runnable afterOff = () -> {
                        if (ivPreviewAvatar == null || !ivPreviewAvatar.isAttachedToWindow()) return;
                        ivPreviewAvatar.setImageResource(R.drawable.toggle_off);
                        startHomeBreathing(); // start breathing AFTER animation completes
                        showHomeZzzLetters(true);
                    };
                    if (d instanceof android.graphics.drawable.Animatable2) {
                        ((android.graphics.drawable.Animatable2) d).clearAnimationCallbacks();
                        ((android.graphics.drawable.Animatable2) d).registerAnimationCallback(
                            new android.graphics.drawable.Animatable2.AnimationCallback() {
                                @Override public void onAnimationEnd(android.graphics.drawable.Drawable drawable) { afterOff.run(); }
                            });
                        ((android.graphics.drawable.Animatable2) d).start();
                    } else if (d instanceof android.graphics.drawable.Animatable) {
                        ((android.graphics.drawable.Animatable) d).start();
                        ivPreviewAvatar.postDelayed(afterOff, 480);
                    } else {
                        afterOff.run();
                    }
                });
            } else {
                ivPreviewAvatar.setImageResource(R.drawable.toggle_off);
                startHomeBreathing();
                showHomeZzzLetters(false);
            }
        }
    }

    private void showHomeZzzLetters(boolean animate) {
        if (zzzHomeBadgeGroup == null) return;
        stopHomeFloatingZAnims();
        if (animate) {
            resetHomeZLetters();
            View[] zs = {tvHomeZ1, tvHomeZ2, tvHomeZ3};
            for (View z : zs) { if (z != null) { z.setAlpha(0f); z.setScaleX(0.1f); z.setScaleY(0.1f); z.setTranslationY(8f); } }
            zzzHomeBadgeGroup.setVisibility(View.VISIBLE);
            long delay = 130;
            for (View z : zs) {
                if (z == null) continue;
                z.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0f)
                    .setStartDelay(delay).setDuration(290)
                    .setInterpolator(new android.view.animation.OvershootInterpolator(2.5f)).start();
                delay += 115;
            }
            zzzHomeBadgeGroup.postDelayed(() -> startHomeFloatingZAnims(), 700);
        } else {
            zzzHomeBadgeGroup.setVisibility(View.VISIBLE);
            resetHomeZLetters();
            startHomeFloatingZAnims();
        }
    }

    private void resetHomeZLetters() {
        for (View z : new View[]{tvHomeZ1, tvHomeZ2, tvHomeZ3}) {
            if (z == null) continue;
            z.setAlpha(1f); z.setScaleX(1f); z.setScaleY(1f); z.setTranslationY(0f);
        }
    }

    private void startHomeBreathing() {
        if (homeBreathingAnimator != null) homeBreathingAnimator.cancel();
        if (ivPreviewAvatar == null) return;

        // Alpha + scale pulse: gentle "inhale/exhale" feel
        homeBreathingAnimator = ValueAnimator.ofFloat(0.0f, 1.0f);
        homeBreathingAnimator.setDuration(2600);
        homeBreathingAnimator.setRepeatCount(ValueAnimator.INFINITE);
        homeBreathingAnimator.setRepeatMode(ValueAnimator.REVERSE);
        homeBreathingAnimator.setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator());
        homeBreathingAnimator.addUpdateListener(a -> {
            if (ivPreviewAvatar == null || !ivPreviewAvatar.isAttachedToWindow()) return;
            float t = (float) a.getAnimatedValue();             // 0 → 1
            float alpha = 0.62f + 0.30f * t;                    // 0.62 ↔ 0.92
            float scale = 0.96f + 0.04f * t;                    // 0.96 ↔ 1.00
            ivPreviewAvatar.setAlpha(alpha);
            ivPreviewAvatar.setScaleX(scale);
            ivPreviewAvatar.setScaleY(scale);
        });
        homeBreathingAnimator.start();

        // Gentle floating bob up/down
        if (homeAvatarFloatAnim != null) homeAvatarFloatAnim.cancel();
        homeAvatarFloatAnim = ObjectAnimator.ofFloat(ivPreviewAvatar, "translationY", 0f, -9f);
        homeAvatarFloatAnim.setDuration(3400);
        homeAvatarFloatAnim.setRepeatCount(ObjectAnimator.INFINITE);
        homeAvatarFloatAnim.setRepeatMode(ObjectAnimator.REVERSE);
        homeAvatarFloatAnim.setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator());
        homeAvatarFloatAnim.start();
    }

    private void stopHomeBreathing() {
        if (homeBreathingAnimator != null) { homeBreathingAnimator.cancel(); homeBreathingAnimator = null; }
        if (homeAvatarFloatAnim != null) { homeAvatarFloatAnim.cancel(); homeAvatarFloatAnim = null; }
        if (ivPreviewAvatar != null) {
            ivPreviewAvatar.setAlpha(1.0f);
            ivPreviewAvatar.setScaleX(1.0f);
            ivPreviewAvatar.setScaleY(1.0f);
            ivPreviewAvatar.setTranslationY(0f);
        }
    }

    private void startHomeFloatingZAnims() {
        stopHomeFloatingZAnims();
        View[] zs = {tvHomeZ1, tvHomeZ2, tvHomeZ3};
        long[] durations = {1600, 1900, 2200};
        float[] amps = {5f, 6f, 7f};
        for (int i = 0; i < zs.length; i++) {
            if (zs[i] == null) continue;
            ObjectAnimator a = ObjectAnimator.ofFloat(zs[i], "translationY", 0f, -amps[i]);
            a.setDuration(durations[i]); a.setRepeatCount(ObjectAnimator.INFINITE);
            a.setRepeatMode(ObjectAnimator.REVERSE);
            a.setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator());
            a.start(); homeFloatingZAnims.add(a);
        }
    }

    private void stopHomeFloatingZAnims() {
        for (ObjectAnimator a : homeFloatingZAnims) a.cancel();
        homeFloatingZAnims.clear();
    }

    // ── Home Avatar Color Drawable Resolution ──────────────────────────────────

    private static final int RES_IDLE = 0, RES_BLINK = 1, RES_WAKE = 2, RES_SLEEP = 3;
    private static final int[] HOME_DEFAULT_DRAWABLES = {
        R.drawable.toggle_on_idle, R.drawable.toggle_on_blink,
        R.drawable.toggle_on_anim, R.drawable.toggle_off_anim
    };
    /** Maps eye-color ARGB ints → [idle, blink, wake, sleep] drawable resource IDs. */
    private static final java.util.Map<Integer, int[]> HOME_EYE_COLOR_DRAWABLES;
    static {
        java.util.Map<Integer, int[]> m = new java.util.HashMap<>();
        m.put(0xFFE60012, new int[]{ R.drawable.toggle_on_idle_ruby,    R.drawable.toggle_on_blink_ruby,    R.drawable.toggle_on_anim_ruby,    R.drawable.toggle_off_anim_ruby });
        m.put(0xFF00B8D4, new int[]{ R.drawable.toggle_on_idle_cyan,    R.drawable.toggle_on_blink_cyan,    R.drawable.toggle_on_anim_cyan,    R.drawable.toggle_off_anim_cyan });
        m.put(0xFFAA00FF, new int[]{ R.drawable.toggle_on_idle_violet,  R.drawable.toggle_on_blink_violet,  R.drawable.toggle_on_anim_violet,  R.drawable.toggle_off_anim_violet });
        m.put(0xFF2962FF, new int[]{ R.drawable.toggle_on_idle_cobalt,  R.drawable.toggle_on_blink_cobalt,  R.drawable.toggle_on_anim_cobalt,  R.drawable.toggle_off_anim_cobalt });
        m.put(0xFFFFAB00, new int[]{ R.drawable.toggle_on_idle_amber,   R.drawable.toggle_on_blink_amber,   R.drawable.toggle_on_anim_amber,   R.drawable.toggle_off_anim_amber });
        m.put(0xFF00C853, new int[]{ R.drawable.toggle_on_idle_lime,    R.drawable.toggle_on_blink_lime,    R.drawable.toggle_on_anim_lime,    R.drawable.toggle_off_anim_lime });
        m.put(0xFFC51162, new int[]{ R.drawable.toggle_on_idle_magenta, R.drawable.toggle_on_blink_magenta, R.drawable.toggle_on_anim_magenta, R.drawable.toggle_off_anim_magenta });
        HOME_EYE_COLOR_DRAWABLES = java.util.Collections.unmodifiableMap(m);
    }

    /**
     * Returns the drawable resource for the given animation state,
     * choosing the color-specific variant when a custom eye color is set.
     */
    private int resolveHomeDrawable(int resIndex) {
        if (sharedPreferencesManager == null) return HOME_DEFAULT_DRAWABLES[resIndex];
        int eyeColor = sharedPreferencesManager.sharedPreferences.getInt(
                Constants.PREF_AVATAR_EYE_COLOR, Constants.DEFAULT_AVATAR_EYE_COLOR);
        int[] res = HOME_EYE_COLOR_DRAWABLES.get(eyeColor);
        return res != null ? res[resIndex] : HOME_DEFAULT_DRAWABLES[resIndex];
    }

    private void startHomeBlinkLoop() {
        stopHomeBlinkLoop();
        scheduleNextHomeBlink(2500 + homeBlinkRandom.nextInt(2000));
    }

    private void scheduleNextHomeBlink(long delayMs) {
        homeBlinkRunnable = () -> {
            if (ivPreviewAvatar == null || !ivPreviewAvatar.isAttachedToWindow() || !homeAvatarLastEnabled) return;
            ivPreviewAvatar.setImageResource(resolveHomeDrawable(RES_BLINK));
            android.graphics.drawable.Drawable d = ivPreviewAvatar.getDrawable();
            if (d instanceof android.graphics.drawable.Animatable2) {
                android.graphics.drawable.Animatable2 avd2 = (android.graphics.drawable.Animatable2) d;
                avd2.clearAnimationCallbacks(); // prevent stale callback accumulation
                avd2.registerAnimationCallback(
                    new android.graphics.drawable.Animatable2.AnimationCallback() {
                        @Override public void onAnimationEnd(android.graphics.drawable.Drawable drawable) {
                            // Guard: don't reset to idle if we've already transitioned to sleep
                            if (ivPreviewAvatar != null && ivPreviewAvatar.isAttachedToWindow() && homeAvatarLastEnabled) {
                                ivPreviewAvatar.setImageResource(resolveHomeDrawable(RES_IDLE));
                                scheduleNextHomeBlink(3000 + homeBlinkRandom.nextInt(2500));
                            }
                        }
                    });
                avd2.start();
            } else if (d instanceof android.graphics.drawable.Animatable) {
                ((android.graphics.drawable.Animatable) d).start();
                homeBlinkHandler.postDelayed(() -> {
                    if (ivPreviewAvatar != null && ivPreviewAvatar.isAttachedToWindow() && homeAvatarLastEnabled) {
                        ivPreviewAvatar.setImageResource(resolveHomeDrawable(RES_IDLE));
                        scheduleNextHomeBlink(3000 + homeBlinkRandom.nextInt(2500));
                    }
                }, 260);
            }
        };
        homeBlinkHandler.postDelayed(homeBlinkRunnable, delayMs);
    }

    private void stopHomeBlinkLoop() {
        if (homeBlinkRunnable != null) { homeBlinkHandler.removeCallbacks(homeBlinkRunnable); homeBlinkRunnable = null; }
        // Stop and clear any blink AVD currently playing so its onAnimationEnd cannot fire
        // and reset the drawable back to idle after we've already transitioned to sleep.
        if (ivPreviewAvatar != null) {
            android.graphics.drawable.Drawable cur = ivPreviewAvatar.getDrawable();
            if (cur instanceof android.graphics.drawable.Animatable2) {
                ((android.graphics.drawable.Animatable2) cur).clearAnimationCallbacks();
                ((android.graphics.drawable.Animatable2) cur).stop();
            } else if (cur instanceof android.graphics.drawable.Animatable) {
                ((android.graphics.drawable.Animatable) cur).stop();
            }
        }
    }

    // ── End Preview Avatar Animation Logic ───────────────────────────────────

    // ─── Fullscreen Preview ──────────────────────────────────────────────────

    /**
     * Wires the fullscreen preview button: launches {@link FullscreenPreviewActivity}
     * when tapped, and re-sends the HomeFragment surface when the user returns.
     */
    private void setupFullscreenButton() {
        if (btnFullscreenPreview == null) return;

        btnFullscreenPreview.setOnClickListener(v -> {
            // Launch fullscreen preview — the activity will take over the preview surface
            Intent intent = new Intent(requireContext(), FullscreenPreviewActivity.class);
            isLaunchingFullscreen = true;
            fullscreenLauncher.launch(intent);
        });
    }

    private void setupCaptureShotButton() {
        if (btnCaptureShotPreview == null) return;
        btnCaptureShotPreview.setOnClickListener(v -> captureShotFromCurrentPreview());
    }

    /**
     * Wires the maximum-recording-duration quick-action. Opens the SAME duration
     * picker component used by the Video settings screen (single source of
     * truth — same prefs, same validation). The compact value badge next to the
     * icon reflects the configured limit and refreshes after picking.
     */
    private void setupQuickTimerButton() {
        if (btnQuickTimer == null) return;
        btnQuickTimer.setOnClickListener(v -> {
            try {
                if (com.fadcam.Utils.hapticsAllowedForUi(v.getContext())) {
                    v.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM);
                }
            } catch (Exception ignored) {
            }
            showQuickTimerDurationPicker();
        });
    }

    private void showQuickTimerDurationPicker() {
        try {
            if (sharedPreferencesManager == null) {
                sharedPreferencesManager = SharedPreferencesManager.getInstance(requireContext());
            }
            // The quick action opens the same duration-option sheet as Settings
            // (No limit / presets / Custom) so "no timer" is one tap away.
            final String optionsKey = "picker_result_quick_timer_duration_options";
            getParentFragmentManager().setFragmentResultListener(optionsKey, this, (key, result) -> {
                String selected = result.getString(
                        com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SELECTED_ID);
                if (selected == null) {
                    return;
                }
                if (com.fadcam.MaximumRecordingDuration.OPTION_CUSTOM.equals(selected)) {
                    showQuickTimerCustomDurationSheet();
                    return;
                }
                if (sharedPreferencesManager.setMaximumRecordingDurationOption(selected)) {
                    refreshQuickTimerValue();
                }
            });

            com.fadcam.ui.picker.PickerBottomSheetFragment sheet =
                    com.fadcam.ui.picker.PickerBottomSheetFragment.newInstance(
                            getString(R.string.maximum_recording_duration_title),
                            com.fadcam.MaximumRecordingDuration.buildOptionItems(requireContext()),
                            sharedPreferencesManager.getMaximumRecordingDurationOption(),
                            optionsKey,
                            getString(R.string.maximum_recording_duration_summary));
            sheet.show(getParentFragmentManager(), "quick_timer_duration_picker");
        } catch (Exception e) {
            FLog.w(TAG, "Failed to open quick timer picker", e);
        }
    }

    /** Custom option chain: the exact-hours picker for the quick-action timer. */
    private void showQuickTimerCustomDurationSheet() {
        try {
            if (sharedPreferencesManager == null) {
                sharedPreferencesManager = SharedPreferencesManager.getInstance(requireContext());
            }
            final String resultKey = "picker_result_quick_timer_duration";
            getParentFragmentManager().setFragmentResultListener(resultKey, this, (key, result) -> {
                if (!result.containsKey(
                        com.fadcam.ui.picker.MaterialNumberPickerBottomSheetFragment.RESULT_DURATION_SECONDS)) {
                    return;
                }
                int seconds = result.getInt(
                        com.fadcam.ui.picker.MaterialNumberPickerBottomSheetFragment.RESULT_DURATION_SECONDS);
                // 0:00:00 means "no timer" — switch to the no-limit option so
                // the badge and settings stay consistent.
                if (seconds <= 0) {
                    sharedPreferencesManager.setMaximumRecordingDurationOption(
                            com.fadcam.MaximumRecordingDuration.OPTION_NO_LIMIT);
                    refreshQuickTimerValue();
                } else if (sharedPreferencesManager != null
                        && sharedPreferencesManager.setCustomMaximumRecordingDurationSeconds(seconds)) {
                    sharedPreferencesManager.setMaximumRecordingDurationOption(
                            com.fadcam.MaximumRecordingDuration.OPTION_CUSTOM);
                    refreshQuickTimerValue();
                }
            });

            com.fadcam.ui.picker.MaterialNumberPickerBottomSheetFragment sheet =
                    com.fadcam.ui.picker.MaterialNumberPickerBottomSheetFragment.newTimeInstance(
                            getString(R.string.maximum_recording_duration_custom_title),
                            sharedPreferencesManager.getCustomMaximumRecordingDurationSeconds(),
                            resultKey);
            if (sheet.getArguments() != null) {
                sheet.getArguments().putString(
                        com.fadcam.ui.picker.MaterialNumberPickerBottomSheetFragment.ARG_FOOTER,
                        getString(R.string.maximum_recording_duration_summary));
            }
            sheet.show(getParentFragmentManager(), "quick_timer_custom_picker");
        } catch (Exception e) {
            FLog.w(TAG, "Failed to open quick timer custom picker", e);
        }
    }

    /** Compact badge value for the timer quick action: "5m" / "1h 30m" / "45s" / "No limit". */
    private void refreshQuickTimerValue() {
        if (btnQuickTimer == null) return;
        try {
            // While a countdown session is active the badge is owned by
            // updateQuickTimerCountdown(); repainting it here would flash the
            // configured total back during pause/resume UI refreshes.
            if (quickCountdownSessionActive) return;
            if (sharedPreferencesManager == null) {
                sharedPreferencesManager = SharedPreferencesManager.getInstance(requireContext());
            }
            String option = sharedPreferencesManager.getMaximumRecordingDurationOption();
            String label;
            if (com.fadcam.MaximumRecordingDuration.OPTION_NO_LIMIT.equals(option)) {
                label = getString(R.string.maximum_recording_duration_no_limit);
            } else if (com.fadcam.MaximumRecordingDuration.OPTION_1_MINUTE.equals(option)) {
                label = "1m";
            } else if (com.fadcam.MaximumRecordingDuration.OPTION_2_MINUTES.equals(option)) {
                label = "2m";
            } else if (com.fadcam.MaximumRecordingDuration.OPTION_3_MINUTES.equals(option)) {
                label = "3m";
            } else if (com.fadcam.MaximumRecordingDuration.OPTION_4_MINUTES.equals(option)) {
                label = "4m";
            } else if (com.fadcam.MaximumRecordingDuration.OPTION_5_MINUTES.equals(option)) {
                label = "5m";
            } else if (com.fadcam.MaximumRecordingDuration.OPTION_10_MINUTES.equals(option)) {
                label = "10m";
            } else if (com.fadcam.MaximumRecordingDuration.OPTION_30_MINUTES.equals(option)) {
                label = "30m";
            } else if (com.fadcam.MaximumRecordingDuration.OPTION_1_HOUR.equals(option)) {
                label = "1h";
            } else if (com.fadcam.MaximumRecordingDuration.OPTION_2_HOURS.equals(option)) {
                label = "2h";
            } else if (com.fadcam.MaximumRecordingDuration.OPTION_3_HOURS.equals(option)) {
                label = "3h";
            } else if (com.fadcam.MaximumRecordingDuration.OPTION_4_HOURS.equals(option)) {
                label = "4h";
            } else if (com.fadcam.MaximumRecordingDuration.OPTION_5_HOURS.equals(option)) {
                label = "5h";
            } else {
                label = sharedPreferencesManager.getCustomMaximumRecordingDurationHuman();
            }
            if (tvQuickTimerValue != null) {
                if (tvQuickTimerValue instanceof com.fadcam.ui.utils.AnimatedTextView) {
                    ((com.fadcam.ui.utils.AnimatedTextView) tvQuickTimerValue).cancelAnimation();
                }
                tvQuickTimerValue.setText(label);
                tvQuickTimerValue.setVisibility(
                        btnQuickTimer.getVisibility() == View.VISIBLE ? View.VISIBLE : View.GONE);
                // Idle state: neutral gray (default = no limit, not an active color).
                tvQuickTimerValue.setTextColor(0xFFB0BEC5);
                tvQuickTimerValue.animate().scaleX(1f).scaleY(1f).setDuration(120L).start();
            }
        } catch (Exception e) {
            FLog.w(TAG, "Failed to refresh quick timer value", e);
        }
    }

    /**
     * Wires the realtime audio mute/unmute quick-action. Toggles the LIVE audio
     * track of the running recording via the service. The muted state is loaded
     * from the saved preference (user's choice persists across sessions).
     */
    private void setupQuickMuteButton() {
        if (btnQuickMuteAudio == null) return;
        try {
            if (sharedPreferencesManager == null) {
                sharedPreferencesManager = SharedPreferencesManager.getInstance(requireContext());
            }
            quickAudioMuted = sharedPreferencesManager.isAudioMuted();
        } catch (Exception e) {
            quickAudioMuted = false;
        }
        btnQuickMuteAudio.setOnClickListener(v -> {
            quickAudioMuted = !quickAudioMuted;
            try {
                if (sharedPreferencesManager != null) {
                    sharedPreferencesManager.setAudioMuted(quickAudioMuted);
                }
                Intent i = new Intent(Constants.INTENT_ACTION_SET_AUDIO_MUTED);
                i.setClass(requireContext(),
                        isDualRecordingActive ? DualCameraRecordingService.class : RecordingService.class);
                i.putExtra(Constants.EXTRA_AUDIO_MUTED, quickAudioMuted);
                requireContext().startService(i);
            } catch (Exception e) {
                FLog.w(TAG, "Failed to dispatch audio mute change: " + e.getMessage());
            }
            updateQuickMuteUi();
        });
        updateQuickMuteUi();
    }

    /** Updates the mute button's icon + label to reflect the current state.
     *  Uses the native Material Icons ligatures (mic / mic_off): green border +
     *  mic when audio is on, red border + mic-with-slash when muted. */
    private void updateQuickMuteUi() {
        if (btnQuickMuteAudio == null) return;
        if (ivQuickMuteIcon != null) {
            ivQuickMuteIcon.setImageResource(quickAudioMuted
                    ? R.drawable.ic_mic_off
                    : R.drawable.ic_mic_on);
            ivQuickMuteIcon.setBackgroundResource(quickAudioMuted
                    ? R.drawable.fullscreen_icon_bg_gradient_red
                    : R.drawable.fullscreen_icon_bg_gradient_green);
        }
        if (tvQuickMuteLabel != null) {
            tvQuickMuteLabel.setText(quickAudioMuted
                    ? getString(R.string.quick_unmute_label)
                    : getString(R.string.quick_mute_label));
        }
    }

    // ─── Quick-actions rearrange (hold → drag → release) ───────────────────

    /**
     * Long-press any quick-action icon to rearrange: the row highlights and the
     * icons jiggle; keep holding and drag the pressed icon anywhere along the
     * row; release to snap it to the nearest slot. Positions persist across
     * sessions. Icons default to the right end of the row.
     */
    private void setupQuickActionsReorder() {
        if (quickActionsRow == null) return;
        // Unclip all ancestors so the pick-up scale (1.12) and press nudge never clip.
        try {
            android.view.ViewParent p = quickActionsRow.getParent();
            while (p instanceof android.view.ViewGroup) {
                android.view.ViewGroup g = (android.view.ViewGroup) p;
                g.setClipChildren(false);
                g.setClipToPadding(false);
                p = p.getParent();
            }
        } catch (Exception ignored) {
        }
        // Re-apply when layout is known so the buttons never show a frame
        // stacked at the left edge on slow devices. The first layout event
        // fires the single initial pass; the width gate skips duplicates.
        quickActionsRow.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            int w = v.getWidth();
            if (w > 0 && w != quickLastRowWidth) {
                quickLastRowWidth = w;
                applyQuickActionSlotsSoon();
            }
        });

        View[] buttons = { btnQuickMuteAudio, btnFullscreenPreview, btnCaptureShotPreview, btnQuickTimer };
        for (final View b : buttons) {
            if (b == null) continue;
            b.setOnTouchListener((v, event) -> handleQuickActionGesture(v, event));
        }
    }

    private int quickLastRowWidth = 0;

    /** Applies slot positions as soon as the row has a width (retries via post). */
    private void applyQuickActionSlotsSoon() {
        if (quickActionsRow == null) return;
        if (quickActionsRow.getWidth() > 0) {
            quickLastRowWidth = quickActionsRow.getWidth();
            applyQuickActionSlots();
        } else {
            quickActionsRow.post(this::applyQuickActionSlotsSoon);
        }
    }

    /** Loads persisted slots (or right-packs by default) and positions the icons. */
    private void applyQuickActionSlots() {
        if (quickActionsRow == null) return;
        int rowW = quickActionsRow.getWidth();
        if (rowW <= 0) {
            FLog.w("QuickActions", "applyQuickActionSlots skipped: row width=" + rowW);
            return;
        }
        float density = getResources().getDisplayMetrics().density;
        // Slot width mirrors the quick-action button width (dimen-driven so the
        // skeletons and positions stay aligned with the real icon size).
        quickSlotWidth = Math.round(getResources().getDimension(R.dimen.home_quick_slot_w));
        int padL = quickActionsRow.getPaddingLeft();
        int padR = quickActionsRow.getPaddingRight();
        int contentW = rowW - padL - padR;
        quickSlotCount = Math.max(4, contentW / quickSlotWidth); // min 4 slots (mute, full, fadshot, timer)
        // Equal spacing across the padded content area — symmetric on both sides.
        quickSlotStep = contentW / (float) quickSlotCount;
        quickSlotMap.clear();
        FLog.d("QuickActions", "applyQuickActionSlots: rowW=" + rowW + " slotCount=" + quickSlotCount
                + " padL=" + padL + " padR=" + padR);

        String pref = Constants.DEFAULT_QUICK_ACTIONS_ORDER;
        try {
            if (sharedPreferencesManager == null) {
                sharedPreferencesManager = SharedPreferencesManager.getInstance(requireContext());
            }
            pref = sharedPreferencesManager.getQuickActionsOrder();
        } catch (Exception ignored) {
        }

        boolean hasExplicitSlots = pref.contains(":");
        if (hasExplicitSlots) {
            for (String part : pref.split(",")) {
                String[] kv = part.trim().split(":");
                if (kv.length != 2) continue;
                int id = quickActionTokenToId(kv[0].trim());
                View v = id == 0 ? null : quickActionsRow.findViewById(id);
                if (v == null) continue;
                try {
                    quickSlotMap.put(v, Integer.parseInt(kv[1].trim()));
                } catch (Exception ignored) {
                }
            }
        }

        // Legacy migration: the OLD default packed all four buttons together
        // on the right (timer first of the group). If the saved order still
        // matches that pattern exactly, re-default the timer to the very left
        // slot so existing users get the new organized layout.
        if (hasExplicitSlots && quickSlotMap.size() == 4) {
            int minSlot = Integer.MAX_VALUE;
            int maxSlot = -1;
            for (int s : quickSlotMap.values()) {
                minSlot = Math.min(minSlot, s);
                maxSlot = Math.max(maxSlot, s);
            }
            if (btnQuickTimer != null && quickSlotMap.containsKey(btnQuickTimer)
                    && minSlot == quickSlotCount - 4 && maxSlot == quickSlotCount - 1
                    && quickSlotMap.get(btnQuickTimer) == minSlot) {
                quickSlotMap.remove(btnQuickTimer);
            }
        }

        // Default layout: the timer is pinned to the very left available slot,
        // and the remaining buttons stay right-packed together (mute, full,
        // fadshot) so the row looks organized instead of cluttered.
        // Any button missing from the saved slots (corrupt/outdated data) is
        // placed into the default position so the layout is never broken.
        View[] buttons = { btnQuickTimer, btnQuickMuteAudio, btnFullscreenPreview, btnCaptureShotPreview };
        int nextSlot = quickSlotCount - (buttons.length - 1);
        for (View b : buttons) {
            if (b == null) continue;
            if (!quickSlotMap.containsKey(b)) {
                int slot;
                if (b == btnQuickTimer) {
                    slot = 0; // timer: the very left slot
                } else {
                    while (quickSlotMap.containsValue(nextSlot)) nextSlot++;
                    slot = Math.min(nextSlot, quickSlotCount - 1);
                    nextSlot++;
                }
                quickSlotMap.put(b, slot);
            } else {
                // Clamp any out-of-range saved slot.
                int clamped = Math.max(0, Math.min(quickSlotCount - 1, quickSlotMap.get(b)));
                quickSlotMap.put(b, clamped);
            }
        }

        // Right-pack migration: if the widest used slot leaves empty trailing
        // slots (e.g. slot width changed after a bucket switch, or older data
        // was saved against a narrower grid), shift every NON-TIMER button
        // right so the group stays flush against the right edge — no orphan
        // empty slot. The timer stays pinned to slot 0 (very left), so moving
        // it is never needed and would create an empty slot to its left.
        int maxUsed = -1;
        for (int s : quickSlotMap.values()) maxUsed = Math.max(maxUsed, s);
        if (maxUsed < quickSlotCount - 1) {
            int delta = quickSlotCount - 1 - maxUsed;
            for (java.util.Map.Entry<View, Integer> e : new java.util.ArrayList<>(quickSlotMap.entrySet())) {
                if (e.getKey() == btnQuickTimer) continue;
                quickSlotMap.put(e.getKey(), e.getValue() + delta);
            }
        }
        // Self-heal: if the timer ended up off the left edge (e.g. a previous
        // migration shifted it, or legacy data), pin it back to slot 0 when
        // that slot is free — the timer is defined as the very-left button.
        if (btnQuickTimer != null && quickSlotMap.containsKey(btnQuickTimer)) {
            int timerSlot = quickSlotMap.get(btnQuickTimer);
            if (timerSlot > 0 && !quickSlotMap.containsValue(0)) {
                quickSlotMap.put(btnQuickTimer, 0);
            }
        }

        // De-duplicate: after clamping, saved data (or a rotation changing slot
        // count) can leave two buttons on the same slot — that would overlap them.
        java.util.HashSet<Integer> usedSlots = new java.util.HashSet<>();
        for (View b : buttons) {
            if (b == null || !quickSlotMap.containsKey(b)) continue;
            int slot = Math.max(0, Math.min(quickSlotCount - 1, quickSlotMap.get(b)));
            if (usedSlots.contains(slot)) {
                // Reassign to the nearest free slot.
                for (int d = 1; d < quickSlotCount; d++) {
                    if (slot - d >= 0 && !usedSlots.contains(slot - d)) {
                        slot = slot - d;
                        break;
                    }
                    if (slot + d < quickSlotCount && !usedSlots.contains(slot + d)) {
                        slot = slot + d;
                        break;
                    }
                }
            }
            usedSlots.add(slot);
            quickSlotMap.put(b, slot);
        }
        applyQuickActionPositions();
    }

    /** Places each icon at its slot X position within the row (padding-aware). */
    private void applyQuickActionPositions() {
        int padL = quickActionsRow.getPaddingLeft();
        StringBuilder log = new StringBuilder("positions:");
        for (java.util.Map.Entry<View, Integer> e : quickSlotMap.entrySet()) {
            View v = e.getKey();
            if (v == null || v.getParent() != quickActionsRow) continue;
            int slot = Math.max(0, Math.min(quickSlotCount - 1, e.getValue()));
            v.setX(padL + Math.round(quickSlotStep * slot));
            log.append(" ").append(quickActionIdToToken(v.getId()))
               .append("=").append(slot).append("(x").append(v.getX()).append(")");
        }
        FLog.d("QuickActions", log.toString());
    }

    /** Persists "token:slot" pairs ordered by slot position. */
    private void saveQuickActionsOrder() {
        java.util.List<java.util.Map.Entry<View, Integer>> list =
                new java.util.ArrayList<>(quickSlotMap.entrySet());
        list.sort((a, b) -> Integer.compare(a.getValue(), b.getValue()));
        StringBuilder sb = new StringBuilder();
        for (java.util.Map.Entry<View, Integer> e : list) {
            String token = quickActionIdToToken(e.getKey().getId());
            if (token == null) continue;
            if (sb.length() > 0) sb.append(",");
            sb.append(token).append(":").append(e.getValue());
        }
        try {
            if (sharedPreferencesManager != null) {
                sharedPreferencesManager.setQuickActionsOrder(sb.toString());
            }
            FLog.d(TAG, "Saved quick actions order: " + sb);
        } catch (Exception e) {
            FLog.w(TAG, "Failed to save quick actions order: " + e.getMessage());
        }
    }

    /** Gesture state machine: hold → drag freely → release to snap into place. */
    private boolean handleQuickActionGesture(View v, android.view.MotionEvent event) {
        switch (event.getActionMasked()) {
            case android.view.MotionEvent.ACTION_DOWN:
                // Central gated press haptic — this listener owns the touch
                // stream (a second OnTouchListener would replace it).
                com.fadcam.Utils.pressTick(v);
                // Pill-style press nudge (superseded by the 1.12 pick-up on long-press).
                v.animate().scaleX(1.06f).scaleY(1.06f)
                        .setDuration(90)
                        .setInterpolator(new android.view.animation.DecelerateInterpolator())
                        .start();
                cancelQuickLongPress();
                quickDragView = null;
                quickDragStartRawX = event.getRawX();
                final View pressView = v;
                quickLongPressRunnable = () -> {
                    // Hold reached: enter rearrange mode and arm this icon for free dragging.
                    setQuickActionsEditMode(true);
                    // Re-assert slot positions: some layout passes can reset x to 0,
                    // which would otherwise teleport the held icon to the left.
                    if (quickSlotCount <= 0) {
                        applyQuickActionSlots();
                    } else {
                        applyQuickActionPositions();
                    }
                    quickDragView = pressView;
                    // Icons are positioned via setX; the drag delta must be ADDED to
                    // the slot translation (getTranslationX), not replace it.
                    quickDragBaseX = pressView.getTranslationX();
                    // "Pick up" the icon: lift + scale up slightly, with a haptic —
                    // standard drag-and-release affordance.
                    pressView.animate().scaleX(1.12f).scaleY(1.12f).setDuration(150).start();
                    pressView.setTranslationZ(10f * getResources().getDisplayMetrics().density);
                    if (com.fadcam.Utils.hapticsAllowedForUi(pressView.getContext())) {
                        pressView.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                    }
                    showQuickSnapMarkers();
                    FLog.d("QuickActions", "long-press armed: " + quickActionIdToToken(pressView.getId())
                            + " slot=" + quickSlotMap.get(pressView) + " getX=" + pressView.getX());
                    // Keep the other icons jiggling while this one is dragged.
                    startQuickActionJiggle(pressView);
                };
                quickActionsHandler.postDelayed(quickLongPressRunnable, 450L);
                return false;
            case android.view.MotionEvent.ACTION_MOVE: {
                float dx = event.getRawX() - quickDragStartRawX;
                if (quickDragView == v) {
                    // Long-press fired — the icon follows the finger freely (no live swap).
                    View drag = quickDragView; // local ref: crash-proof against re-entrancy
                    // translationX = base slot translation + finger delta; clamp so
                    // the icon never leaves the padded row container.
                    int padL = quickActionsRow.getPaddingLeft();
                    int padR = quickActionsRow.getPaddingRight();
                    float minTx = 0f;
                    float maxTx = quickActionsRow.getWidth() - padL - padR - drag.getWidth();
                    float tx = Math.max(minTx, Math.min(maxTx, quickDragBaseX + dx));
                    drag.setTranslationX(tx);
                    drag.setTranslationY(0f);
                    // Update which snap point is under the icon.
                    int slot = computeQuickTargetSlot(drag,
                            quickSlotMap.containsKey(drag) ? quickSlotMap.get(drag) : -1);
                    if (slot != quickHighlightedSlot) {
                        for (int i = 0; i < quickSnapMarkers.size(); i++) {
                            setQuickSnapMarkerState(quickSnapMarkers.get(i), i == slot);
                        }
                        quickHighlightedSlot = slot;
                        // Subtle tick when the highlighted slot changes.
                        if (com.fadcam.Utils.hapticsAllowedForUi(drag.getContext())) {
                            drag.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                        }
                        FLog.d("QuickActions", "drag: token=" + quickActionIdToToken(drag.getId())
                                + " baseX=" + quickDragBaseX + " dx=" + dx + " tx=" + tx
                                + " getX=" + drag.getX() + " highlightSlot=" + slot);
                    }
                    return true;
                }
                // Moved before the hold completed — treat as a normal tap/click.
                if (Math.abs(dx) > android.view.ViewConfiguration
                        .get(requireContext()).getScaledTouchSlop()) {
                    cancelQuickLongPress();
                }
                return false;
            }
            case android.view.MotionEvent.ACTION_UP:
            case android.view.MotionEvent.ACTION_CANCEL: {
                cancelQuickLongPress();
                if (quickDragView == v) {
                    View drag = quickDragView;
                    // Snap to the nearest slot on release. If another icon occupies
                    // that slot, swap their slots instead of crashing.
                    if (drag.getParent() == quickActionsRow) {
                        int currentSlot = quickSlotMap.containsKey(drag)
                                ? quickSlotMap.get(drag) : -1;
                        int target = computeQuickTargetSlot(drag, currentSlot);
                        FLog.d("QuickActions", "release: token=" + quickActionIdToToken(drag.getId())
                                + " targetSlot=" + target + " currentSlot=" + currentSlot);
                        if (target >= 0) {
                            View occupant = null;
                            for (java.util.Map.Entry<View, Integer> e : quickSlotMap.entrySet()) {
                                if (e.getKey() != drag && e.getValue() == target) {
                                    occupant = e.getKey();
                                    break;
                                }
                            }
                            if (occupant != null && currentSlot >= 0) {
                                quickSlotMap.put(occupant, currentSlot); // swap
                            }
                            quickSlotMap.put(drag, target);
                            // Position the other icons instantly; animate the dragged
                            // icon settling into its slot so the snap feels intentional.
                            int padL = quickActionsRow.getPaddingLeft();
                            for (java.util.Map.Entry<View, Integer> e : quickSlotMap.entrySet()) {
                                if (e.getKey() == drag) continue;
                                e.getKey().setX(padL + Math.round(quickSlotStep * Math.max(0,
                                        Math.min(quickSlotCount - 1, e.getValue()))));
                            }
                            drag.animate()
                                    .translationX(Math.round(quickSlotStep * Math.max(0,
                                            Math.min(quickSlotCount - 1, target))))
                                    .setDuration(160)
                                    .start();
                        }
                    }
                    // Settle back to normal size/elevation and confirm the snap.
                    drag.animate().scaleX(1f).scaleY(1f).setDuration(160).start();
                    drag.setTranslationZ(0f);
                    if (com.fadcam.Utils.hapticsAllowedForUi(drag.getContext())) {
                        drag.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM);
                    }
                    drag.setPressed(false);
                    drag.setHovered(false);
                    drag.jumpDrawablesToCurrentState();
                    quickDragView = null;
                    hideQuickSnapMarkers();
                    setQuickActionsEditMode(false); // persists the new order
                    return true;
                }
                quickDragView = null;
                // Plain tap (no drag): spring the press nudge back with an overshoot.
                v.animate().scaleX(1f).scaleY(1f)
                        .setDuration(220)
                        .setInterpolator(new android.view.animation.OvershootInterpolator(1.4f))
                        .start();
                // Safety net: never leave the icons stuck in rearrange mode.
                if (quickActionsEditMode) {
                    setQuickActionsEditMode(false);
                    return true;
                }
                return false;
            }
            default:
                return false;
        }
    }

    /** Builds the snap-point markers across the full-width row (parent space).
     *  Each marker is a skeleton of a quick-action button: an icon-shaped outline
     *  with a small label bar beneath it. */
    private void buildQuickSnapMarkers() {
        for (View m : quickSnapMarkers) {
            ViewGroup p = (ViewGroup) m.getParent();
            if (p != null) p.removeView(m);
        }
        quickSnapMarkers.clear();
        ViewGroup parent = (ViewGroup) quickActionsRow.getParent();
        if (parent == null) return;
        int rowW = quickActionsRow.getWidth();
        if (rowW <= 0) return;
        float density = getResources().getDisplayMetrics().density;
        quickSlotWidth = Math.round(getResources().getDimension(R.dimen.home_quick_slot_w));
        // MUST mirror applyQuickActionSlots() exactly: count from the PADDED
        // content width and equally-spaced step, or the snap points overflow
        // past paddingRight (too close to the screen edge) while the icons
        // stay padding-aware — the asymmetric markers bug.
        int padL = quickActionsRow.getPaddingLeft();
        int padR = quickActionsRow.getPaddingRight();
        int contentW = rowW - padL - padR;
        quickSlotCount = Math.max(4, contentW / quickSlotWidth); // min 4 slots (mute, full, fadshot, timer)
        quickSlotStep = contentW / (float) quickSlotCount;
        // Skeleton mirrors the real button: icon-shaped ghost + label bar ghost.
        int outlineSize = Math.round(getResources().getDimension(R.dimen.home_quick_icon_size));
        int barW = Math.round(getResources().getDimension(R.dimen.home_quick_slot_bar_w));
        int barH = Math.round(getResources().getDimension(R.dimen.home_quick_slot_bar_h));
        for (int i = 0; i < quickSlotCount; i++) {
            // Skeleton mirrors the real button exactly: 44dp wide container,
            // 36dp icon-shaped ghost at the top, 2dp gap, then a label-shaped
            // ghost (same height as the 9sp label).
            android.widget.LinearLayout skeleton = new android.widget.LinearLayout(requireContext());
            skeleton.setOrientation(android.widget.LinearLayout.VERTICAL);
            skeleton.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
            View outline = new View(requireContext());
            outline.setBackgroundResource(R.drawable.quick_snap_outline);
            skeleton.addView(outline, new ViewGroup.LayoutParams(outlineSize, outlineSize));
            View bar = new View(requireContext());
            bar.setBackgroundResource(R.drawable.quick_snap_labelbar);
            android.widget.LinearLayout.LayoutParams barLp =
                    new android.widget.LinearLayout.LayoutParams(barW, barH);
            barLp.topMargin = Math.round(2f * density); // matches label marginTop
            skeleton.addView(bar, barLp);
            skeleton.setTag(outline); // keep ref for active-state styling
            skeleton.setTag(R.id.ivQuickMuteIcon, bar);
            // Insert BELOW the row so the dragged icon (and its label) always
            // draws on top of the slot skeletons — professional drag UX.
            int insertAt = Math.max(0, parent.indexOfChild(quickActionsRow));
            parent.addView(skeleton, insertAt, new ViewGroup.LayoutParams(quickSlotWidth,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            float slotCenterX = quickActionsRow.getLeft()
                    + quickActionsRow.getPaddingLeft() + quickSlotStep * (i + 0.5f);
            skeleton.setX(slotCenterX - quickSlotWidth / 2f);
            skeleton.setY(quickActionsRow.getTop() + quickActionsRow.getPaddingTop());
            skeleton.setVisibility(View.GONE);
            quickSnapMarkers.add(skeleton);
        }
        quickHighlightedSlot = -1;
    }

    private void setQuickSnapMarkerState(View marker, boolean active) {
        if (!(marker instanceof android.widget.LinearLayout)) return;
        android.widget.LinearLayout skeleton = (android.widget.LinearLayout) marker;
        View outline = (View) skeleton.getTag();
        View bar = (View) skeleton.getTag(R.id.ivQuickMuteIcon);
        if (outline != null) {
            outline.setBackgroundResource(active ? R.drawable.quick_snap_outline_active
                                                 : R.drawable.quick_snap_outline);
        }
        if (bar != null) {
            bar.setBackgroundResource(active ? R.drawable.quick_snap_labelbar_active
                                             : R.drawable.quick_snap_labelbar);
        }
    }

    private void showQuickSnapMarkers() {
        buildQuickSnapMarkers();
        for (View m : quickSnapMarkers) {
            m.setVisibility(View.VISIBLE);
            setQuickSnapMarkerState(m, false);
        }
        quickHighlightedSlot = -1;
    }

    private void hideQuickSnapMarkers() {
        for (View m : quickSnapMarkers) {
            m.setVisibility(View.GONE);
        }
        quickHighlightedSlot = -1;
    }

    /** Nearest snap slot for the dragged icon (padding-aware, row-relative space).
     *  NOTE: getX() already includes the drag translation — do NOT add
     *  getTranslationX() again or the highlight/snap races 2x away from the finger.
     *  Hysteresis: small nudges near the boundary keep the icon in its current
     *  slot, so the icon only moves when the user clearly drags it to another slot. */
    private int computeQuickTargetSlot(View drag, int currentSlot) {
        if (quickSlotStep <= 0f) return -1;
        float centerInRow = drag.getX() + drag.getWidth() / 2f
                - quickActionsRow.getPaddingLeft();
        int slot = Math.round(centerInRow / quickSlotStep - 0.5f);
        slot = Math.max(0, Math.min(quickSlotCount - 1, slot));
        if (currentSlot >= 0 && Math.abs(slot - currentSlot) <= 1) {
            float curCenter = (currentSlot + 0.5f) * quickSlotStep;
            if (Math.abs(centerInRow - curCenter) < quickSlotStep * 0.35f) {
                return currentSlot; // nudge too small — stay put
            }
        }
        return slot;
    }

    private void cancelQuickLongPress() {
        if (quickLongPressRunnable != null) {
            quickActionsHandler.removeCallbacks(quickLongPressRunnable);
            quickLongPressRunnable = null;
        }
    }

    private int quickActionTokenToId(String token) {
        if ("mute".equals(token)) return R.id.btnQuickMuteAudio;
        if ("full".equals(token)) return R.id.btnFullscreenPreview;
        if ("fadshot".equals(token)) return R.id.btnCaptureShotPreview;
        if ("timer".equals(token)) return R.id.btnQuickTimer;
        return 0;
    }

    private String quickActionIdToToken(int id) {
        if (id == R.id.btnQuickMuteAudio) return "mute";
        if (id == R.id.btnFullscreenPreview) return "full";
        if (id == R.id.btnCaptureShotPreview) return "fadshot";
        if (id == R.id.btnQuickTimer) return "timer";
        return null;
    }

    private void setQuickActionsEditMode(boolean edit) {
        if (quickActionsEditMode == edit) return;
        quickActionsEditMode = edit;
        // While rearranging, tab-swipes and the sidebar swipe must not interfere.
        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).setQuickActionsRearrangeActive(edit);
        }
        // Highlight the draggable area so the user sees where icons can be moved.
        if (quickActionsRow != null) {
            quickActionsRow.setBackgroundResource(edit ? R.drawable.quick_actions_edit_bg : 0);
        }
        // Dim the whole home screen except the row (bright window) for focus.
        ensureQuickActionsScrim();
        if (quickActionsScrim != null) {
            quickActionsScrim.setVisibility(edit ? View.VISIBLE : View.GONE);
            if (edit) updateQuickScrimWindow();
        }
        if (edit) {
            buildQuickSnapMarkers();
            startQuickActionJiggle(null);
        } else {
            stopQuickActionJiggle();
            hideQuickSnapMarkers();
            saveQuickActionsOrder();
        }
    }

    /**
     * Dim overlay covering the ENTIRE home screen with a transparent rounded
     * window over the quick-actions row, so only the drag zone stays bright.
     */
    private void ensureQuickActionsScrim() {
        if (quickActionsScrim != null) return;
        // Attach to the ACTIVITY content root (not the fragment view) so the dim
        // covers EVERYTHING: home, the bottom nav dock, and the status-bar area.
        // The bright-window math uses screen coordinates, so this stays aligned.
        View root = getActivity() != null
                ? getActivity().findViewById(android.R.id.content)
                : getView();
        if (!(root instanceof ViewGroup) || quickActionsRow == null) return;
        float density = getResources().getDisplayMetrics().density;
        final android.graphics.Paint dimPaint = new android.graphics.Paint();
        dimPaint.setColor(0x66000000);
        final android.graphics.Paint clearPaint = new android.graphics.Paint();
        clearPaint.setXfermode(new android.graphics.PorterDuffXfermode(
                android.graphics.PorterDuff.Mode.CLEAR));
        final float corner = 14f * density;
        quickActionsScrim = new View(requireContext()) {
            @Override
            protected void onDraw(android.graphics.Canvas canvas) {
                super.onDraw(canvas);
                int w = getWidth(), h = getHeight();
                if (w <= 0 || h <= 0) return;
                canvas.drawRect(0, 0, w, h, dimPaint);
                if (quickScrimWindow.width() > 0 && quickScrimWindow.height() > 0) {
                    canvas.drawRoundRect(quickScrimWindow, corner, corner, clearPaint);
                }
            }
        };
        // CLEAR xfermode needs a software layer to punch reliably.
        quickActionsScrim.setLayerType(View.LAYER_TYPE_SOFTWARE, null);
        // The scrim is added DIRECTLY to the root ConstraintLayout — it MUST have
        // an id or ConstraintSet.clone(root) throws "All children of ConstraintLayout
        // must have ids" (e.g. the landscape rail fold toggle crashed).
        quickActionsScrim.setId(android.view.View.generateViewId());
        ((ViewGroup) root).addView(quickActionsScrim, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        quickActionsScrim.setVisibility(View.GONE);
        // Keep the window aligned with the row (rotation / layout changes).
        quickActionsRow.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (quickActionsEditMode) updateQuickScrimWindow();
        });
    }

    /** Recomputes the bright window over the row in scrim coordinates. */
    private void updateQuickScrimWindow() {
        if (quickActionsScrim == null || quickActionsRow == null) return;
        int[] sLoc = new int[2];
        int[] rLoc = new int[2];
        quickActionsScrim.getLocationOnScreen(sLoc);
        quickActionsRow.getLocationOnScreen(rLoc);
        quickScrimWindow.set(rLoc[0] - sLoc[0], rLoc[1] - sLoc[1],
                rLoc[0] - sLoc[0] + quickActionsRow.getWidth(),
                rLoc[1] - sLoc[1] + quickActionsRow.getHeight());
        quickActionsScrim.invalidate();
    }

    private void startQuickActionJiggle(View exclude) {
        stopQuickActionJiggle();
        View[] buttons = { btnQuickMuteAudio, btnFullscreenPreview, btnCaptureShotPreview, btnQuickTimer };
        java.util.Random r = new java.util.Random();
        for (View b : buttons) {
            if (b == null || b == exclude) continue;
            float amp = 2f + r.nextFloat() * 2f;
            long duration = 260 + r.nextInt(140);
            android.animation.ObjectAnimator anim = android.animation.ObjectAnimator
                    .ofFloat(b, "rotation", -amp, amp);
            anim.setDuration(duration);
            anim.setRepeatMode(android.animation.ValueAnimator.REVERSE);
            anim.setRepeatCount(android.animation.ValueAnimator.INFINITE);
            anim.setInterpolator(new android.view.animation.LinearInterpolator());
            anim.setStartDelay(r.nextInt(120));
            anim.start();
            quickJiggleAnimators.add(anim);
        }
    }

    private void stopQuickActionJiggle() {
        for (android.animation.ObjectAnimator a : quickJiggleAnimators) {
            if (a != null) a.cancel();
        }
        quickJiggleAnimators.clear();
        View[] buttons = { btnQuickMuteAudio, btnFullscreenPreview, btnCaptureShotPreview, btnQuickTimer };
        for (View b : buttons) {
            if (b != null) b.setRotation(0f);
        }
    }

    private void captureShotFromCurrentPreview() {
        if (isRecordingOrPaused() || isPreviewOnlyActive || isPreviewOnlyStartPending) {
            Intent intent = new Intent(
                    requireContext(),
                    isDualRecordingActive ? DualCameraRecordingService.class : RecordingService.class
            );
            intent.setAction(Constants.INTENT_ACTION_CAPTURE_PHOTO);
            requireContext().startService(intent);
            return;
        }
        if (!isRecordingOrPaused()) {
            try {
                isLaunchingPhotoCapture = true;
                Intent shotIntent = new Intent(requireContext(), com.fadcam.PhotoCaptureActivity.class);
                shotIntent.addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION);
                startActivity(shotIntent);
            } catch (Exception e) {
                isLaunchingPhotoCapture = false;
                Toast.makeText(requireContext(), R.string.photo_capture_failed, Toast.LENGTH_SHORT).show();
            }
            return;
        }
    }

    /**
     * Activity result launcher for returning from fullscreen preview.
     * Re-sends the HomeFragment TextureView surface to the recording service.
     */
    private final androidx.activity.result.ActivityResultLauncher<Intent> fullscreenLauncher =
            registerForActivityResult(
                    new androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult(),
                    result -> {
                        // Fullscreen activity finished — push our surface immediately.
                        // FullscreenPreview does NOT send null on destroy, so there
                        // is no race condition. We just need to reclaim the preview.
                        isLaunchingFullscreen = false;
                        isReturningFromFullscreen = true;
                        resetTextureView();
                        syncPreviewZoomStateFromPrefs(true);
                        // Safety retry: if TextureView wasn't ready yet (e.g. it
                        // was recreated), onSurfaceTextureAvailable handles it.
                        // But if it IS available and the first reset didn't take
                        // (debounce / timing), retry once more.
                        new android.os.Handler(android.os.Looper.getMainLooper())
                                .postDelayed(() -> {
                                    if (textureViewSurface == null
                                            || !textureViewSurface.isValid()) {
                                        resetTextureView();
                                    }
                                    syncPreviewZoomStateFromPrefs(true);
                                    // Clear the guard flag after surface should be stable
                                    isReturningFromFullscreen = false;
                                }, 600);
                    });

    /**
     * Update fullscreen button visibility based on the "preview quick actions" setting.
     * When "always visible" is ON  → show regardless of recording state.
     * When "always visible" is OFF → show only while recording/paused.
     */
    private void updateFullscreenButtonVisibility() {
        if (btnFullscreenPreview == null) return;
        boolean alwaysVisible = false;
        try {
            if (sharedPreferencesManager != null) {
                alwaysVisible = sharedPreferencesManager.isPreviewQuickActionsAlwaysVisible();
            }
        } catch (Exception ignored) {
        }
        boolean show = alwaysVisible || isRecordingOrPaused();
        btnFullscreenPreview.setVisibility(show ? View.VISIBLE : View.GONE);
        if (btnCaptureShotPreview != null) {
            btnCaptureShotPreview.setVisibility(show ? View.VISIBLE : View.GONE);
        }
        // Timer quick action is always relevant (set before or during recording).
        if (btnQuickTimer != null) {
            btnQuickTimer.setVisibility(show ? View.VISIBLE : View.GONE);
        }
        refreshQuickTimerValue();
        // Mute button is only meaningful when audio recording is enabled.
        if (btnQuickMuteAudio != null) {
            boolean audioEnabled = true;
            try {
                if (sharedPreferencesManager == null) {
                    sharedPreferencesManager = SharedPreferencesManager.getInstance(requireContext());
                }
                audioEnabled = sharedPreferencesManager.isRecordAudioEnabled();
            } catch (Exception ignored) {
            }
            btnQuickMuteAudio.setVisibility((show && audioEnabled) ? View.VISIBLE : View.GONE);
        }
        // Keep the preview hint clear of the icon row whenever it appears/disappears.
        updatePreviewHintPosition();
    }

    private boolean isRecordingOrPaused() {
        return (
            recordingState == RecordingState.IN_PROGRESS ||
            recordingState == RecordingState.PAUSED
        );
    }

    // This method replaces/refines the old updateRecordingSurface
    private void updateServiceWithCurrentSurface(
        @Nullable Surface surfaceToUse
    ) {
        updateServiceWithCurrentSurface(surfaceToUse, -1, -1, false);
    }

    private void updateServiceWithCurrentSurface(
        @Nullable Surface surfaceToUse,
        int width,
        int height
    ) {
        updateServiceWithCurrentSurface(surfaceToUse, width, height, false);
    }

    private void updateServiceWithCurrentSurface(
        @Nullable Surface surfaceToUse,
        int width,
        int height,
        boolean isFullscreenTransition
    ) {
        if (!isAdded() || getContext() == null) {
            FLog.w(
                TAG,
                "updateServiceWithCurrentSurface: Fragment not added or context is null, cannot send surface update."
            );
            return;
        }

        // During fullscreen launch, NEVER send HomeFragment surfaces to the service.
        // The fullscreen activity owns the preview surface during this time.
        if (isLaunchingFullscreen && !isFullscreenTransition) {
            FLog.d(TAG, "updateServiceWithCurrentSurface: Blocked — fullscreen is launching");
            return;
        }

        // Avoid waking RecordingService with ACTION_CHANGE_SURFACE when nothing is active.
        // This prevents service churn (create/destroy loops) while idle.
        boolean shouldSyncSingleService =
            isRecordingOrPaused() ||
            isPreviewOnlyActive ||
            isPreviewOnlyStartPending ||
            isMyServiceRunning(RecordingService.class) ||
            isFullscreenTransition;
        if (!isDualRecordingActive && !shouldSyncSingleService) {
            return;
        }

        // When dual camera recording is active, send the surface to
        // DualCameraRecordingService instead of RecordingService.
        if (isDualRecordingActive) {
            Intent dualIntent = new Intent(getContext(),
                    com.fadcam.dualcam.service.DualCameraRecordingService.class);
            dualIntent.setAction(Constants.INTENT_ACTION_CHANGE_SURFACE);
            if (surfaceToUse != null && surfaceToUse.isValid()) {
                dualIntent.putExtra("SURFACE", surfaceToUse);
                if (width > 0 && height > 0) {
                    dualIntent.putExtra("SURFACE_WIDTH", width);
                    dualIntent.putExtra("SURFACE_HEIGHT", height);
                }
                // Mark as fullscreen transition when exiting fullscreen with valid surface
                if (isReturningFromFullscreen) {
                    dualIntent.putExtra("IS_FULLSCREEN_TRANSITION", true);
                }
            } else {
                dualIntent.putExtra("SURFACE", (Surface) null);
                if (isFullscreenTransition) {
                    dualIntent.putExtra("IS_FULLSCREEN_TRANSITION", true);
                }
            }
            Context ctx = getContext();
            if (ctx != null) {
                ctx.startService(dualIntent);
            }
            return;
        }

        Intent intent = new Intent(getContext(), RecordingService.class);
        intent.setAction(Constants.INTENT_ACTION_CHANGE_SURFACE);
        if (surfaceToUse != null && surfaceToUse.isValid()) {
            intent.putExtra("SURFACE", surfaceToUse);

            // Also send surface dimensions if available
            if (width > 0 && height > 0) {
                intent.putExtra("SURFACE_WIDTH", width);
                intent.putExtra("SURFACE_HEIGHT", height);
                // Mark as fullscreen transition when returning with valid surface
                if (isReturningFromFullscreen) {
                    intent.putExtra("IS_FULLSCREEN_TRANSITION", true);
                }
            } else {
                // Mark as fullscreen return if coming back with valid surface but no dimensions yet
                if (isReturningFromFullscreen) {
                    intent.putExtra("IS_FULLSCREEN_TRANSITION", true);
                }
            }
        } else {
            intent.putExtra("SURFACE", (Surface) null);
            if (isFullscreenTransition) {
                intent.putExtra("IS_FULLSCREEN_TRANSITION", true);
            }
        }

        // Use requireContext() for starting service if preferred and appropriate for
        // fragment version
        Context context = getContext();
        if (context != null) {
            context.startService(intent);
        }
    }

    @SuppressWarnings("deprecation") // getRunningServices only returns own-app services on API 26+, which is exactly what we check
    private boolean isMyServiceRunning(Class<?> serviceClass) {
        if (getContext() == null) {
            return false;
        }
        ActivityManager manager =
            (ActivityManager) getContext().getSystemService(
                Context.ACTIVITY_SERVICE
            );
        if (manager == null) {
            return false;
        }
        for (ActivityManager.RunningServiceInfo service : manager.getRunningServices(
            Integer.MAX_VALUE
        )) {
            if (serviceClass.getName().equals(service.service.getClassName())) {
                return true;
            }
        }
        return false;
    }

    private void applyClockCardColor(String colorHex) {
        if (
            cardClock != null &&
            colorHex != null &&
            tvClock != null &&
            tvDateEnglish != null &&
            tvDateArabic != null
        ) {
            try {
                // Parse the color and apply background immediately
                int backgroundColor = Color.parseColor(colorHex);
                cardClock.setCardBackgroundColor(backgroundColor);

                // Determine if the background color is light or dark
                boolean isLightBackground = isLightColor(backgroundColor);

                // Set text colors IMMEDIATELY based on background brightness for better
                // contrast
                int textColor = isLightBackground ? Color.BLACK : Color.WHITE;

                // Apply text colors directly without delay
                tvClock.setTextColor(textColor);
                tvDateEnglish.setTextColor(textColor);
                tvDateArabic.setTextColor(textColor);

                // Force redraw
                cardClock.invalidate();

                FLog.i(
                    TAG,
                    "Applied clock card color: " +
                    colorHex +
                    " with text color: " +
                    (isLightBackground ? "BLACK" : "WHITE")
                );
            } catch (IllegalArgumentException e) {
                FLog.e(
                    TAG,
                    "Invalid color hex for clock card: " + colorHex,
                    e
                );
                // Optionally apply default color if parse fails
                cardClock.setCardBackgroundColor(
                    Color.parseColor(
                        SharedPreferencesManager.DEFAULT_CLOCK_CARD_COLOR
                    )
                );
                FLog.i(
                    TAG,
                    "Fallback to default color: " +
                    SharedPreferencesManager.DEFAULT_CLOCK_CARD_COLOR
                );
            }
        } else {
            FLog.w(
                TAG,
                "Cannot apply clock color - missing views: cardClock=" +
                (cardClock != null) +
                ", tvClock=" +
                (tvClock != null) +
                ", tvDateEnglish=" +
                (tvDateEnglish != null) +
                ", tvDateArabic=" +
                (tvDateArabic != null) +
                ", colorHex=" +
                colorHex
            );
        }
    }

    /**
     * Home uses the standard back behaviour (double back to exit). Recording is a
     * foreground service and is not interrupted by leaving the screen.
     */

    /**
     * Initializes the receiver for camera resource availability status updates
     */
    private void initializeCameraResourceAvailabilityReceiver() {
        if (cameraResourceAvailabilityReceiver == null) {
            cameraResourceAvailabilityReceiver = new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    if (
                        !isAdded() ||
                        intent == null ||
                        !Constants.ACTION_CAMERA_RESOURCE_AVAILABILITY.equals(
                            intent.getAction()
                        )
                    ) {
                        return;
                    }

                    boolean isAvailable = intent.getBooleanExtra(
                        Constants.EXTRA_CAMERA_RESOURCES_AVAILABLE,
                        true
                    );

            areCameraResourcesAvailable = isAvailable && hasRequiredRecordingHardware;
                    updateStartButtonAvailability();
                }
            };
        }
    }

    /**
     * Registers the camera resource availability receiver
     */
    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private void registerCameraResourceAvailabilityReceiver() {
        if (
            isCameraResourceAvailabilityReceiverRegistered ||
            getContext() == null
        ) {
            return;
        }

        initializeCameraResourceAvailabilityReceiver();
        if (cameraResourceAvailabilityReceiver == null) {
            FLog.e(
                TAG,
                "Cannot register: Failed to initialize camera resource availability receiver"
            );
            return;
        }

        IntentFilter filter = new IntentFilter(
            Constants.ACTION_CAMERA_RESOURCE_AVAILABILITY
        );
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                requireContext().registerReceiver(
                    cameraResourceAvailabilityReceiver,
                    filter,
                    Context.RECEIVER_NOT_EXPORTED
                );
            } else {
                requireContext().registerReceiver(
                    cameraResourceAvailabilityReceiver,
                    filter
                );
            }
            isCameraResourceAvailabilityReceiverRegistered = true;
            FLog.d(TAG, "Camera resource availability receiver registered");
        } catch (Exception e) {
            FLog.e(
                TAG,
                "Error registering camera resource availability receiver",
                e
            );
        }
    }

    /**
     * Unregisters the camera resource availability receiver
     */
    private void unregisterCameraResourceAvailabilityReceiver() {
        if (
            !isCameraResourceAvailabilityReceiverRegistered ||
            getContext() == null
        ) {
            return;
        }

        try {
            requireContext().unregisterReceiver(
                cameraResourceAvailabilityReceiver
            );
            isCameraResourceAvailabilityReceiverRegistered = false;
            FLog.d(TAG, "Camera resource availability receiver unregistered");
        } catch (IllegalArgumentException e) {
            FLog.w(
                TAG,
                "Error unregistering camera resource availability receiver: " +
                e.getMessage()
            );
        }
    }

    private void initializeSegmentCompleteStatsReceiver() {
        if (segmentCompleteStatsReceiver == null) {
            segmentCompleteStatsReceiver = new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    if (
                        intent != null &&
                        Constants.ACTION_RECORDING_SEGMENT_COMPLETE.equals(
                            intent.getAction()
                        )
                    ) {
                        FLog.d(
                            TAG,
                            "Segment complete, updating stats from HomeFragment."
                        );
                        if (isAdded()) {
                            // Ensure fragment is still attached
                            updateStats();
                        }
                    }
                }
            };
        }
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private void registerSegmentCompleteStatsReceiver(Context context) {
        // Guard: Don't register twice
        if (isSegmentCompleteStatsReceiverRegistered) {
            FLog.d(TAG, "Segment complete stats receiver already registered, skipping.");
            return;
        }
        
        // First check if fragment is attached to prevent IllegalStateException
        if (!isAdded() || isDetached()) {
            FLog.e(
                TAG,
                "Fragment not attached or is detached, cannot register segmentCompleteStatsReceiver"
            );
            isSegmentCompleteStatsReceiverRegistered = false;
            return;
        }

        if (context == null) {
            FLog.e(
                TAG,
                "Context is null, cannot register segmentCompleteStatsReceiver"
            );
            isSegmentCompleteStatsReceiverRegistered = false;
            return;
        }

        try {
            initializeSegmentCompleteStatsReceiver(); // Ensure it's initialized

            if (segmentCompleteStatsReceiver != null) {
                IntentFilter filter = new IntentFilter(
                    Constants.ACTION_RECORDING_SEGMENT_COMPLETE
                );
                androidx.core.content.ContextCompat.registerReceiver(
                        context,
                        segmentCompleteStatsReceiver,
                        filter,
                        androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED
                );
                isSegmentCompleteStatsReceiverRegistered = true;
                // OPTIMIZATION: Removed generic receiver registration log
            } else {
                isSegmentCompleteStatsReceiverRegistered = false;
                FLog.e(
                    TAG,
                    "segmentCompleteStatsReceiver is null, not registering."
                );
            }
        } catch (IllegalStateException e) {
            FLog.e(TAG, "Fragment not associated with fragment manager", e);
            isSegmentCompleteStatsReceiverRegistered = false;
        }
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        FLog.d(TAG, "onHiddenChanged: Fragment " + (hidden ? "hidden" : "shown") + ", isResumed=" + isResumed());
        
        if (!isAdded() || getContext() == null || getActivity() == null) {
            return;
        }
        
            if (!hidden) {
            // Reset stale pending text/state on tab return; real state comes from service callback.
            clearPreviewOnlyPendingState(true);
            // Tab switched back — resume all operations
            if (isResumed()) {
        performResumeOperations();
        
        // Restore paused overlay after resume (in case state callback was missed).
        // A paused session that keeps streaming must show the live preview.
        if (isPaused() && !isPausedWithLiveView()) {
            showPausedOverlay();
        } else if (!isRecording()) {
            hidePausedOverlay();
        }
            }
            // Restore the overlay only when the session is genuinely paused without
            // a live view. The previous branch hid it only when already paused, so a
            // stale paused overlay stayed on screen while recording was running.
            if (isPaused() && !isPausedWithLiveView()) {
                showPausedOverlay();
            } else {
                hidePausedOverlay();
            }
            
            // Camera surface handling
            if (
                isPreviewEnabled &&
                (isRecordingOrPaused() || isPreviewOnlyActive || isPreviewOnlyStartPending) &&
                textureViewSurface != null &&
                textureViewSurface.isValid()
            ) {
                FLog.d(TAG, "onHiddenChanged: Preview enabled, sending valid surface to service");
                updateServiceWithCurrentSurface(textureViewSurface);
            } else if (!isPreviewEnabled || (!isRecordingOrPaused() && !isPreviewOnlyActive && !isPreviewOnlyStartPending)) {
                FLog.d(TAG, "onHiddenChanged: Preview disabled or not recording, sending null surface");
                updateServiceWithCurrentSurface(null);
            }
            if (isPreviewOnlyStartPending && !isPreviewOnlyActive) {
                schedulePreviewOnlyStartTimeout();
            }
        } else {
            // Tab switched away — pause heavy operations
            removeProReminderCallbacks();
            dismissProReminderDialog();
            pauseUpdateHandlers();
            if (!isLaunchingPhotoCapture) {
                stopBubbleRotation();
            }
        if (!isRecordingOrPaused() && (isPreviewOnlyActive || isPreviewOnlyStartPending) && !isLaunchingFullscreen) {
                dispatchStopPreviewOnly();
                clearPreviewOnlyPendingState(true);
                isPreviewOnlyActive = false;
                updatePreviewVisibility();
            } else if (isPreviewOnlyStartPending && !isPreviewOnlyActive) {
                clearPreviewOnlyPendingState(false);
            }
            
            if (isRecordingOrPaused() || isPreviewOnlyActive) {
                FLog.d(TAG, "onHiddenChanged: Fragment hidden while recording, sending null surface");
                updateServiceWithCurrentSurface(null);
            }
        }
    }

    private void dispatchStopPreviewOnly() {
        if (!isAdded() || getContext() == null) {
            return;
        }
        long now = SystemClock.elapsedRealtime();
        if (now - lastPreviewOnlyToggleDispatchMs < PREVIEW_ONLY_TOGGLE_DEBOUNCE_MS) {
            FLog.d(TAG, "dispatchStopPreviewOnly: skipped by debounce");
            return;
        }
        lastPreviewOnlyToggleDispatchMs = now;
        try {
            Intent stopIntent = new Intent(requireContext(), RecordingService.class);
            stopIntent.setAction(Constants.INTENT_ACTION_STOP_PREVIEW_ONLY);
            ServiceStartPolicy.startRecordingAction(requireContext(), stopIntent);
            FLog.d(TAG, "dispatchStopPreviewOnly: sent stop preview-only intent");
        } catch (Exception e) {
            FLog.w(TAG, "dispatchStopPreviewOnly: failed to dispatch: " + e.getMessage());
        }
    }

    private void setTextColorsRecursive(View view, int primary, int secondary) {
        if (view == null) return;
        // Skip views tagged "preserve_color" (e.g. zzZ badge letters) — they have
        // semantic colors that must not be overridden by theme recoloring.
        if ("preserve_color".equals(view.getTag())) return;
        if (view instanceof TextView) {
            TextView tv = (TextView) view;
            CharSequence text = tv.getText();
            if (
                text != null && text.length() > 0 && (tv.getTextSize() >= 16f)
            ) {
                tv.setTextColor(primary);
            } else {
                tv.setTextColor(secondary);
            }
        } else if (view instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) view;
            for (int i = 0; i < vg.getChildCount(); i++) {
                setTextColorsRecursive(vg.getChildAt(i), primary, secondary);
            }
        }
    }

    private String getDefaultClockColorForTheme(String themeName) {
        FLog.i(
            TAG,
            "getDefaultClockColorForTheme called with themeName=[" +
            themeName +
            "]"
        );

        String result;
        // Check for AMOLED theme first (prioritize this check)
        if (
            "AMOLED".equals(themeName) ||
            "Faded Night".equals(themeName) ||
            "Amoled".equals(themeName) ||
            "amoled".equals(themeName)
        ) {
            result = CLOCK_COLOR_HEX_VALUES[6]; // Dark Grey (#424242)
            FLog.i(
                TAG,
                "AMOLED theme match, using Dark Grey: " + result
            );

            // Extra check: force reset the saved color for any AMOLED theme variant
            String savedColor = sharedPreferencesManager.getClockCardColor();
            if ("#673AB7".equals(savedColor)) {
                // If it's still the default purple
                sharedPreferencesManager.setClockCardColor("#424242"); // Force set to Dark Grey
                Toast.makeText(
                    requireContext(),
                    "Applied Dark Grey for AMOLED theme",
                    Toast.LENGTH_SHORT
                ).show();
                FLog.i(
                    TAG,
                    "FORCE RESET: Changed saved clock color from Purple to Dark Grey for AMOLED"
                );
            }
        } else if ("Crimson Bloom".equals(themeName)) {
            result = CLOCK_COLOR_HEX_VALUES[5]; // Red (#F44336)
            FLog.i(
                TAG,
                "Crimson Bloom theme match, using Red: " + result
            );
        } else if ("Premium Gold".equals(themeName)) {
            result = CLOCK_COLOR_HEX_VALUES[9]; // Gold (#FFD700)
            FLog.i(
                TAG,
                "Premium Gold theme match, using Gold: " + result
            );
        } else if ("Midnight Dusk".equals(themeName)) {
            result = CLOCK_COLOR_HEX_VALUES[0]; // Purple (#673AB7)
            FLog.i(
                TAG,
                "Midnight Dusk theme match, using Purple: " + result
            );
        } else if ("Blue Ocean".equals(themeName)) {
            result = CLOCK_COLOR_HEX_VALUES[1]; // Blue (#2196F3)
            FLog.i(
                TAG,
                "Blue Ocean theme match, using Blue: " + result
            );
        } else if ("Green Fields".equals(themeName)) {
            result = CLOCK_COLOR_HEX_VALUES[2]; // Green (#4CAF50)
            FLog.i(
                TAG,
                "Green Fields theme match, using Green: " + result
            );
        } else if ("Teal Dream".equals(themeName)) {
            result = CLOCK_COLOR_HEX_VALUES[3]; // Teal (#009688)
            FLog.i(
                TAG,
                "Teal Dream theme match, using Teal: " + result
            );
        } else if ("Orange Sunset".equals(themeName)) {
            result = CLOCK_COLOR_HEX_VALUES[4]; // Orange (#FF9800)
            FLog.i(
                TAG,
                "Orange Sunset theme match, using Orange: " + result
            );
        } else if ("Dark Grey".equals(themeName)) {
            result = CLOCK_COLOR_HEX_VALUES[6]; // Dark Grey (#424242)
            FLog.i(
                TAG,
                "Dark Grey theme match, using Dark Grey: " + result
            );
        } else if ("Silent Forest".equals(themeName)) {
            result = CLOCK_COLOR_HEX_VALUES[2]; // Green (#4CAF50)
            FLog.i(
                TAG,
                "Silent Forest theme match, using Green: " + result
            );
        } else if ("Shadow Alloy".equals(themeName)) {
            result = CLOCK_COLOR_HEX_VALUES[8]; // Amoled Gray closest to silver
            FLog.i(
                TAG,
                "Shadow Alloy theme match, using Silver-ish: " + result
            );
        } else if ("Pookie Pink".equals(themeName)) {
            result = CLOCK_COLOR_HEX_VALUES[10]; // Pink (#F06292)
            FLog.i(
                TAG,
                "Pookie Pink theme match, using Pink: " + result
            );
        } else {
            // Fallback to default
            result = CLOCK_COLOR_HEX_VALUES[0]; // Purple (#673AB7)
            FLog.w(
                TAG,
                "No specific theme match found for [" +
                themeName +
                "], defaulting to Purple"
            );
        }

        FLog.i(
            TAG,
            "Final default clock color for theme [" + themeName + "]: " + result
        );
        return result;
    }

    /**
     * Applies Snow Veil theme UI adjustments to improve contrast
     */
    private void applySnowVeilThemeToUI(View rootView) {
        // Selectively tint only essential buttons, not all icons
        applyButtonTinting();

        // Ensure text in cards has proper contrast
        ensureCardTextContrast(rootView);

        // Apply Snow Veil specific fixes
        applySnowVeilSpecificFixes(rootView);
    }

    /**
     * Apply Snow Veil theme specific fixes for text contrast and colors
     */
    private void applySnowVeilSpecificFixes(View rootView) {
        // Find storage card and ensure all text is black
        CardView cardStorage = rootView.findViewById(R.id.cardStorage);
        if (cardStorage != null) {
            // Force all text in storage card to black for better contrast on white
            // background
            setTextColorsRecursive(
                cardStorage,
                Color.BLACK,
                Color.parseColor("#424242")
            );
        }

        // Find any other text views that might need contrast fixes
        // This ensures all text is properly visible on the light theme
        View[] textContainers = {
            rootView.findViewById(R.id.cardStats),
            rootView.findViewById(R.id.cardClock),
        };

        for (View container : textContainers) {
            if (container != null) {
                setTextColorsRecursive(
                    container,
                    Color.BLACK,
                    Color.parseColor("#424242")
                );
            }
        }
    }

    /**
     * Apply tinting only to main action buttons
     */
    private void applyButtonTinting() {
        // Only tint the main action buttons that we already have references to
        // This avoids searching for IDs that might not exist

        // Start/Stop button
        if (buttonStartStop != null) {
            buttonStartStop.setTextColor(Color.BLACK);
            buttonStartStop.setIconTint(ColorStateList.valueOf(Color.BLACK));
        }

        // Pause/Resume button
        if (buttonPauseResume != null) {
            buttonPauseResume.setTextColor(Color.BLACK);
            buttonPauseResume.setIconTint(ColorStateList.valueOf(Color.BLACK));
        }

        // Torch switch button - special handling for on/off state
        if (buttonTorchSwitch != null) {
            buttonTorchSwitch.setTextColor(Color.BLACK);

            // Only set black icon tint if torch is OFF
            // For ON state, preserve the yellow color by not setting a black tint
            if (!isTorchOn) {
                buttonTorchSwitch.setIconTint(
                    ColorStateList.valueOf(Color.BLACK)
                );
            } else {
                // Use yellow/amber color for the torch when it's ON
                buttonTorchSwitch.setIconTint(
                    ColorStateList.valueOf(Color.parseColor("#FFC107"))
                );
            }
        }

        // Camera switch button
        if (buttonCamSwitch != null) {
            buttonCamSwitch.setTextColor(Color.BLACK);
        }

        // Recording tiles - apply dark colors for Snow Veil theme visibility
        if (tileAfToggle != null) {
            // Use dark gray instead of black for better visibility on light background
            tileAfToggle.setTextColor(Color.parseColor("#424242"));
        }

        if (tileExp != null) {
            // Check if exposure is active (orange tint should be preserved)
            if (aeLocked || currentEvIndex != 0) {
                // Keep orange tint for active state
                tileExp.setTextColor(
                    ContextCompat.getColor(
                        requireContext(),
                        R.color.orange_accent
                    )
                );
            } else {
                // Use dark gray for inactive state
                tileExp.setTextColor(Color.parseColor("#424242"));
            }
        }

        if (tileZoom != null) {
            // Check if zoom is active (not at 1.0x)
            SharedPreferencesManager sp = SharedPreferencesManager.getInstance(
                requireContext()
            );
            CameraType currentCamera = sp.getCameraSelection();
            float currentZoom = sp.getSpecificZoomRatio(currentCamera);

            if (Math.abs(currentZoom - 1.0f) > 0.01f) {
                // Keep orange tint for active zoom
                tileZoom.setTextColor(
                    ContextCompat.getColor(
                        requireContext(),
                        R.color.orange_accent
                    )
                );
            } else {
                // Use dark gray for default zoom
                tileZoom.setTextColor(Color.parseColor("#424242"));
            }
        }
    }

    /**
     * Apply Faded Night theme styling to recording control tiles
     */
    private void applyFadedNightThemeToTiles() {
        // Define the Faded Night surface color (same as used for cards)
        int fadedNightSurface = Color.parseColor("#181A1B");

        // Create a custom drawable with ripple effect for Faded Night theme
        android.graphics.drawable.GradientDrawable shape =
            new android.graphics.drawable.GradientDrawable();
        shape.setShape(android.graphics.drawable.GradientDrawable.RECTANGLE);
        shape.setColor(fadedNightSurface);
        shape.setCornerRadius(8 * getResources().getDisplayMetrics().density); // 8dp in pixels

        // Create ripple drawable with the custom background
        android.graphics.drawable.RippleDrawable rippleDrawable =
            new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(
                    Color.parseColor("#33FFFFFF")
                ), // Ripple color
                // (semi-transparent white)
                shape, // Background
                null // Mask (null means use background as mask)
            );

        // Apply the custom drawable to recording tiles
        if (tileAfToggle != null) {
            tileAfToggle.setBackground(rippleDrawable);
        }
        if (tileExp != null) {
            // Create a new instance for each tile to avoid sharing the same drawable
            android.graphics.drawable.GradientDrawable expShape =
                new android.graphics.drawable.GradientDrawable();
            expShape.setShape(
                android.graphics.drawable.GradientDrawable.RECTANGLE
            );
            expShape.setColor(fadedNightSurface);
            expShape.setCornerRadius(
                8 * getResources().getDisplayMetrics().density
            );

            android.graphics.drawable.RippleDrawable expRipple =
                new android.graphics.drawable.RippleDrawable(
                    android.content.res.ColorStateList.valueOf(
                        Color.parseColor("#33FFFFFF")
                    ),
                    expShape,
                    null
                );
            tileExp.setBackground(expRipple);
        }
        if (tileZoom != null) {
            // Create a new instance for each tile to avoid sharing the same drawable
            android.graphics.drawable.GradientDrawable zoomShape =
                new android.graphics.drawable.GradientDrawable();
            zoomShape.setShape(
                android.graphics.drawable.GradientDrawable.RECTANGLE
            );
            zoomShape.setColor(fadedNightSurface);
            zoomShape.setCornerRadius(
                8 * getResources().getDisplayMetrics().density
            );

            android.graphics.drawable.RippleDrawable zoomRipple =
                new android.graphics.drawable.RippleDrawable(
                    android.content.res.ColorStateList.valueOf(
                        Color.parseColor("#33FFFFFF")
                    ),
                    zoomShape,
                    null
                );
            tileZoom.setBackground(zoomRipple);
        }
    }

    /**
     * Apply Midnight Dusk theme styling to recording control tiles
     */
    private void applyMidnightDuskThemeToTiles() {
        // Define the Midnight Dusk surface color (same as used for cards)
        int midnightDuskSurface = ContextCompat.getColor(
            requireContext(),
            R.color.dark_purple_bar
        );

        // Create a custom drawable with ripple effect for Midnight Dusk theme
        android.graphics.drawable.GradientDrawable shape =
            new android.graphics.drawable.GradientDrawable();
        shape.setShape(android.graphics.drawable.GradientDrawable.RECTANGLE);
        shape.setColor(midnightDuskSurface);
        shape.setCornerRadius(8 * getResources().getDisplayMetrics().density); // 8dp in pixels

        // Create ripple drawable with the custom background
        android.graphics.drawable.RippleDrawable rippleDrawable =
            new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(
                    Color.parseColor("#33FFFFFF")
                ), // Ripple color
                // (semi-transparent white)
                shape, // Background
                null // Mask (null means use background as mask)
            );

        // Apply the custom drawable to recording tiles
        if (tileAfToggle != null) {
            tileAfToggle.setBackground(rippleDrawable);
        }
        if (tileExp != null) {
            // Create a new instance for each tile to avoid sharing the same drawable
            android.graphics.drawable.GradientDrawable expShape =
                new android.graphics.drawable.GradientDrawable();
            expShape.setShape(
                android.graphics.drawable.GradientDrawable.RECTANGLE
            );
            expShape.setColor(midnightDuskSurface);
            expShape.setCornerRadius(
                8 * getResources().getDisplayMetrics().density
            );

            android.graphics.drawable.RippleDrawable expRipple =
                new android.graphics.drawable.RippleDrawable(
                    android.content.res.ColorStateList.valueOf(
                        Color.parseColor("#33FFFFFF")
                    ),
                    expShape,
                    null
                );
            tileExp.setBackground(expRipple);
        }
        if (tileZoom != null) {
            // Create a new instance for each tile to avoid sharing the same drawable
            android.graphics.drawable.GradientDrawable zoomShape =
                new android.graphics.drawable.GradientDrawable();
            zoomShape.setShape(
                android.graphics.drawable.GradientDrawable.RECTANGLE
            );
            zoomShape.setColor(midnightDuskSurface);
            zoomShape.setCornerRadius(
                8 * getResources().getDisplayMetrics().density
            );

            android.graphics.drawable.RippleDrawable zoomRipple =
                new android.graphics.drawable.RippleDrawable(
                    android.content.res.ColorStateList.valueOf(
                        Color.parseColor("#33FFFFFF")
                    ),
                    zoomShape,
                    null
                );
            tileZoom.setBackground(zoomRipple);
        }
    }

    /**
     * Apply theme-specific colors to the mode switcher (FadCam, FadRec, FadMic)
     */
    private void applyModeSwitcherTheming(String themeName) {
        try {
            View root = getView();
            if (root == null) return;

            View activeIndicator = root.findViewById(R.id.segment_active_indicator);
            if (activeIndicator != null) {
                activeIndicator.setBackgroundResource(R.drawable.segment_active_background);
            }

            View segmentFadCam = root.findViewById(R.id.segment_fadcam);
            View segmentFadRec = root.findViewById(R.id.segment_fadrec);
            View segmentFadMic = root.findViewById(R.id.segment_fadmic);

            if (segmentFadCam != null) segmentFadCam.setBackground(null);
            if (segmentFadRec != null) segmentFadRec.setBackground(null);
            if (segmentFadMic != null) segmentFadMic.setBackground(null);
        } catch (Exception e) {
            FLog.w(
                "HomeFragment",
                "Error applying mode switcher theming",
                e
            );
        }
    }

    /**
     * Ensure text in cards has proper contrast with focused handling for video
     * states card
     */
    private void ensureCardTextContrast(View rootView) {
        // Find cards by their actual IDs from the layout
        CardView cardStats = rootView.findViewById(R.id.cardStats);
        CardView cardStorage = rootView.findViewById(R.id.cardStorage);
        CardView cardClock = rootView.findViewById(R.id.cardClock);

        // Stats card text — tvVideoCount and tvVideoSize preserve their XML colors
        // via android:tag="preserve_color" so no extra colour handling is needed here.
        if (cardStats != null) {
            // Force all text in the stats card to black (Snow Veil theme — white background).
            forceForceMakeAllTextBlack(cardStats);
        }

        // Storage info card text - use white text since it has dark background
        if (cardStorage != null) {
            makeStorageCardTextWhite(cardStorage);
        }

        // Direct access to known TextViews for clock
        if (tvClock != null) {
            tvClock.setTextColor(Color.BLACK);
        }

        if (tvDateEnglish != null) {
            tvDateEnglish.setTextColor(Color.BLACK);
        }

        if (tvDateArabic != null) {
            tvDateArabic.setTextColor(Color.BLACK);
        }

        // Update colors for storage widget TextViews - use white for dark background
        if (tvCameraTitle != null) tvCameraTitle.setTextColor(Color.WHITE);
        if (tvCameraSubtitle != null) tvCameraSubtitle.setTextColor(
            Color.WHITE
        );
        applyTimeLeftAccentPreference();
        if (tvEstimateSubtitle != null) tvEstimateSubtitle.setTextColor(
            Color.parseColor("#B0B0B0")
        );
        if (tvSpaceTitle != null) tvSpaceTitle.setTextColor(Color.WHITE);
        if (tvSpaceSubtitle != null) tvSpaceSubtitle.setTextColor(Color.WHITE);
        updateElapsedHeroAppearance();

        // The camera icon follows the rail's primary text colour (white on dark
        // cards, dark on the Snow Veil light card); no per-theme override here.

        // Handle other icons by finding them in the storage card
        if (cardStorage != null) {
            findAndColorIconsByText(cardStorage);
        }
    }

    /**
     * Helper method to find and color icon TextViews by their text content
     */
    private void findAndColorIconsByText(ViewGroup viewGroup) {
        try {
            for (int i = 0; i < viewGroup.getChildCount(); i++) {
                View child = viewGroup.getChildAt(i);
                if (child instanceof TextView) {
                    TextView textView = (TextView) child;
                    String text = textView.getText().toString();

                    // Apply semantic colors based on icon text
                    switch (text) {
                        case "timer":
                            textView.setTextColor(Color.parseColor("#D32F2F")); // Red for timer
                            break;
                        case "access_time":
                            textView.setTextColor(Color.parseColor("#F57C00")); // Orange for hourglass/estimated time
                            break;
                        case "play_arrow":
                            textView.setTextColor(Color.parseColor("#4CAF50")); // Green for play/elapsed time
                            break;
                        case "folder":
                            textView.setTextColor(Color.parseColor("#616161")); // Gray for folder/storage
                            break;
                        case "database":
                            textView.setTextColor(Color.parseColor("#1976D2")); // Blue for database/storage
                            break;
                    }
                } else if (child instanceof ViewGroup) {
                    findAndColorIconsByText((ViewGroup) child);
                }
            }
        } catch (Exception e) {
            FLog.e(TAG, "Error coloring icons: " + e.getMessage());
        }
    }

    private void setupHomeCustomizationListeners() {
        if (cardElapsedHero != null) {
            cardElapsedHero.setOnClickListener(v -> {
                performHapticFeedback();
                showElapsedCustomizeSheet();
            });
        }

        if (rowStorageAvailable != null) {
            rowStorageAvailable.setOnClickListener(v -> {
                performHapticFeedback();
                showStorageCustomizeSheet();
            });
        }

        if (rowEstimateTime != null) {
            rowEstimateTime.setOnClickListener(v -> {
                performHapticFeedback();
                showTimeLeftColorSheet();
            });
        }

        if (rowCamera != null) {
            rowCamera.setOnClickListener(v -> {
                animatePressBounce(v, () -> {
                    performHapticFeedback();
                    if (getActivity() != null) {
                        OverlayNavUtil.show(
                                getActivity(),
                                new com.fadcam.ui.VideoSettingsFragment(),
                                "VideoSettingsFragment"
                        );
                    }
                });
            });
        }
    }

    private void setupCardRailToggle() {
        View.OnClickListener listener = v -> {
            performHapticFeedback();
            boolean folded = sharedPreferencesManager != null
                    && sharedPreferencesManager.sharedPreferences.getBoolean(
                    Constants.PREF_HOME_CARD_RAIL_FOLDED,
                    false);
            boolean next = !folded;
            if (sharedPreferencesManager != null) {
                sharedPreferencesManager.sharedPreferences.edit()
                        .putBoolean(Constants.PREF_HOME_CARD_RAIL_FOLDED, next)
                        .apply();
            }
            applyCardRailFoldedState(true);
        };
        if (cardRailTogglePortrait != null) {
            cardRailTogglePortrait.setOnClickListener(listener);
        }
        if (cardRailToggleLandscape != null) {
            cardRailToggleLandscape.setOnClickListener(listener);
        }
    }

    protected boolean isCardRailCurrentlyFolded() {
        return sharedPreferencesManager != null
                && sharedPreferencesManager.sharedPreferences.getBoolean(
                Constants.PREF_HOME_CARD_RAIL_FOLDED,
                false);
    }

    protected void updateStartStopButtonForFoldedState() {
        if (buttonStartStop == null || !isAdded()) {
            return;
        }

        boolean folded = isCardRailCurrentlyFolded();
        boolean showTimerOnButton = folded && (isRecording() || isPaused());
        CharSequence currentText = buttonStartStop.getText();
        String currentValue = currentText != null ? currentText.toString() : "";
        boolean currentShowsTimer = isElapsedTimerDisplayText(currentText);

        if (showTimerOnButton) {
            buttonStartStop.setIcon(AppCompatResources.getDrawable(
                    requireContext(),
                    R.drawable.stop_rounded));
            if (!currentValue.equals(latestElapsedDisplay)) {
                if (buttonStartStop instanceof com.fadcam.ui.utils.AnimatedMaterialButton
                        && currentShowsTimer) {
                    com.fadcam.ui.utils.AnimatedMaterialButton animatedButton =
                            (com.fadcam.ui.utils.AnimatedMaterialButton) buttonStartStop;
                    animatedButton.animateSlot(latestElapsedDisplay, 400);
                } else {
                    buttonStartStop.setText(latestElapsedDisplay);
                }
            }
            return;
        }

        if (!currentShowsTimer) {
            return;
        }

        android.graphics.drawable.Drawable icon = AppCompatResources.getDrawable(
                requireContext(),
                recordingState == RecordingState.NONE
                        ? R.drawable.play_button_rounded
                        : R.drawable.stop_rounded);
        buttonStartStop.setIcon(icon);
        buttonStartStop.setText(recordingState == RecordingState.NONE
                ? getString(R.string.button_start)
                : getString(R.string.button_stop));
    }

    private void applyCardRailFoldedState(boolean animate) {
        boolean folded = isCardRailCurrentlyFolded();

        if (homeRootLayout != null && animate) {
            AutoTransition transition = new AutoTransition();
            transition.setDuration(220);
            TransitionManager.beginDelayedTransition(homeRootLayout, transition);
        }

        if (isLandscapeMode()) {
            if (leftPanel != null) {
                leftPanel.setVisibility(folded ? View.GONE : View.VISIBLE);
            }
            applyLandscapeFoldConstraints(folded);
            if (ivCardRailToggleLandscape != null) {
                ivCardRailToggleLandscape.animate().cancel();
                if (animate) {
                    ivCardRailToggleLandscape.animate()
                            .rotation(folded ? 0f : 180f)
                            .setDuration(220)
                            .start();
                } else {
                    ivCardRailToggleLandscape.setRotation(folded ? 0f : 180f);
                }
            }
            if (cardRailToggleLandscape != null) {
                cardRailToggleLandscape.setVisibility(View.VISIBLE);
                cardRailToggleLandscape.setAlpha(0.9f);
            }
            if (cardRailTogglePortrait != null) {
                cardRailTogglePortrait.setVisibility(View.GONE);
            }
        } else {
            if (layoutCardRailSection != null) {
                layoutCardRailSection.setVisibility(folded ? View.GONE : View.VISIBLE);
            } else if (layoutCards != null) {
                layoutCards.setVisibility(folded ? View.GONE : View.VISIBLE);
            }
            if (ivCardRailTogglePortrait != null) {
                ivCardRailTogglePortrait.animate().cancel();
                if (animate) {
                    ivCardRailTogglePortrait.animate()
                            .rotation(folded ? 0f : 180f)
                            .setDuration(220)
                            .start();
                } else {
                    ivCardRailTogglePortrait.setRotation(folded ? 0f : 180f);
                }
            }
            if (cardRailTogglePortrait != null) {
                cardRailTogglePortrait.setVisibility(View.VISIBLE);
                cardRailTogglePortrait.setTranslationY(0f);
                cardRailTogglePortrait.setAlpha(0.9f);
            }
            if (cardRailToggleLandscape != null) {
                cardRailToggleLandscape.setVisibility(View.GONE);
            }
        }
        updateStartStopButtonForFoldedState();
        
        // Refresh ModeSwitcherComponent indicator position after layout changes
        // This ensures the red pill is repositioned when rail is folded/unfolded
        if (fragmentHelper != null && fragmentHelper.getModeSwitcherComponent() != null) {
            ModeSwitcherComponent modeSwitcher = fragmentHelper.getModeSwitcherComponent();
            modeSwitcher.setActiveMode(modeSwitcher.getCurrentMode());
        }
    }

    private void applyLandscapeFoldConstraints(boolean folded) {
        if (homeRootLayout == null || leftPanel == null || rightPanel == null || cardRailToggleLandscape == null) {
            return;
        }
        ConstraintSet set = new ConstraintSet();
        set.clone(homeRootLayout);
        set.clear(R.id.leftPanel, ConstraintSet.END);
        set.clear(R.id.cardRailToggleLandscape, ConstraintSet.START);
        set.clear(R.id.cardRailToggleLandscape, ConstraintSet.END);
        set.clear(R.id.rightPanel, ConstraintSet.START);

        final int panelMargin = getResources().getDimensionPixelSize(
                R.dimen.home_land_panel_margin);
        final int panelMarginTop = getResources().getDimensionPixelSize(
                R.dimen.home_land_panel_margin_top);
        final int toggleGap = getResources().getDimensionPixelSize(
                R.dimen.home_land_gap_s);

        set.connect(R.id.leftPanel, ConstraintSet.START, ConstraintSet.PARENT_ID, ConstraintSet.START, panelMargin);
        set.connect(R.id.leftPanel, ConstraintSet.TOP, R.id.header_bar, ConstraintSet.BOTTOM, panelMarginTop);
        set.connect(R.id.leftPanel, ConstraintSet.BOTTOM, ConstraintSet.PARENT_ID, ConstraintSet.BOTTOM, 0);

        set.connect(R.id.cardRailToggleLandscape, ConstraintSet.TOP, R.id.header_bar, ConstraintSet.BOTTOM, panelMarginTop);
        set.connect(R.id.rightPanel, ConstraintSet.TOP, R.id.header_bar, ConstraintSet.BOTTOM, panelMarginTop);
        set.connect(R.id.rightPanel, ConstraintSet.BOTTOM, ConstraintSet.PARENT_ID, ConstraintSet.BOTTOM, 0);
        set.connect(R.id.rightPanel, ConstraintSet.END, ConstraintSet.PARENT_ID, ConstraintSet.END, panelMargin);

        if (folded) {
            set.connect(R.id.cardRailToggleLandscape, ConstraintSet.START, ConstraintSet.PARENT_ID, ConstraintSet.START, panelMargin);
        } else {
            set.connect(R.id.leftPanel, ConstraintSet.END, R.id.cardRailToggleLandscape, ConstraintSet.START, 0);
            set.connect(R.id.cardRailToggleLandscape, ConstraintSet.START, R.id.leftPanel, ConstraintSet.END, 0);
        }
        // The handle is the fixed link in the weighted chain, flush with the rail
        // card and the preview. The old 3dp margins on both sides made it float.
        set.connect(R.id.cardRailToggleLandscape, ConstraintSet.START, R.id.leftPanel, ConstraintSet.END, 0);
        set.connect(R.id.cardRailToggleLandscape, ConstraintSet.END, R.id.rightPanel, ConstraintSet.START, 0);
        set.connect(R.id.rightPanel, ConstraintSet.START, R.id.cardRailToggleLandscape, ConstraintSet.END, 0);
        set.applyTo(homeRootLayout);

        // Vertical position is not a constraint: the rail card lives inside a
        // NestedScrollView, so it cannot be referenced from the root ConstraintLayout.
        // Centre the arrow on the rail card's actual height instead, so on tall
        // screens it sits in the middle of the rail's side rather than hovering in
        // the empty band below it.
        centreLandscapeFoldArrow();
    }

    /**
     * Landscape only. Centres the fold arrow on the rail card's side.
     *
     * <p>The arrow is a direct child of the root ConstraintLayout (rightPanel and
     * leftPanel both chain off it, so it cannot live inside the rail card), and the
     * rail card sits inside a NestedScrollView, so no constraint can reach it. Its
     * vertical offset is therefore measured and applied as a translation, pinned to
     * the rail card's midpoint.</p>
     */
    private void centreLandscapeFoldArrow() {
        if (!isLandscapeMode() || homeRootLayout == null || cardRailToggleLandscape == null) {
            return;
        }
        final View arrow = cardRailToggleLandscape;
        final View rail = homeRootLayout.findViewById(R.id.leftRailCard);
        if (rail == null) {
            return;
        }
        arrow.post(() -> {
            if (!isAdded() || homeRootLayout == null) {
                return;
            }
            // Folded: the rail is gone, so keep the arrow where the layout put it.
            if (leftPanel != null && leftPanel.getVisibility() != View.VISIBLE) {
                arrow.setTranslationY(0f);
                return;
            }
            int railHeight = rail.getHeight();
            if (railHeight <= 0) {
                return;
            }
            // Rail card top, expressed in the arrow's own parent coordinates.
            int[] railPos = new int[2];
            int[] arrowPos = new int[2];
            rail.getLocationInWindow(railPos);
            arrow.getLocationInWindow(arrowPos);
            int railTopInParent = (railPos[1] - arrowPos[1]) + arrow.getTop();
            float target = railTopInParent + (railHeight / 2f) - (arrow.getHeight() / 2f);
            arrow.setTranslationY(target - arrow.getTop());
        });
    }

    private void showElapsedCustomizeSheet() {
        if (!isAdded() || getActivity() == null) return;

        ArrayList<com.fadcam.ui.picker.OptionItem> items = new ArrayList<>();
        items.add(new com.fadcam.ui.picker.OptionItem(
                "elapsed_display",
                getString(R.string.home_elapsed_display_option),
                getString(R.string.home_elapsed_display_option_desc),
                null, null, R.drawable.ic_arrow_right, null, null, "timer"));
        items.add(new com.fadcam.ui.picker.OptionItem(
                "elapsed_alignment",
                getString(R.string.home_elapsed_alignment_option),
                getString(R.string.home_elapsed_alignment_option_desc),
                null, null, R.drawable.ic_arrow_right, null, null, "format_align_left"));
        items.add(new com.fadcam.ui.picker.OptionItem(
                "elapsed_size",
                getString(R.string.home_elapsed_size_option),
                getString(R.string.home_elapsed_size_option_desc),
                null, null, R.drawable.ic_arrow_right, null, null, "format_size"));
        items.add(new com.fadcam.ui.picker.OptionItem(
                "elapsed_font",
                getString(R.string.home_elapsed_font_option),
                getString(R.string.home_elapsed_font_option_desc),
                null, null, R.drawable.ic_arrow_right, null, null, "font_download"));
        items.add(new com.fadcam.ui.picker.OptionItem(
                "elapsed_flag",
                getString(R.string.home_elapsed_flag_option),
                getString(R.string.home_elapsed_flag_option_desc),
                null, null, null, true,
                sharedPreferencesManager != null && sharedPreferencesManager.sharedPreferences.getBoolean(Constants.PREF_HOME_ELAPSED_SHOW_FLAG, true),
                "flag"));
        items.add(new com.fadcam.ui.picker.OptionItem(
                "elapsed_background",
                getString(R.string.home_elapsed_background_option),
                getString(R.string.home_elapsed_background_option_desc),
                null, null, R.drawable.ic_arrow_right, null, null, "crop_portrait"));

        getParentFragmentManager().setFragmentResultListener(
                ELAPSED_CUSTOMIZE_RESULT_KEY,
                getViewLifecycleOwner(),
                (key, bundle) -> {
                    if (bundle == null) return;
                    String selected = bundle.getString(
                            com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SELECTED_ID,
                            "");
                    if ("elapsed_display".equals(selected)) {
                        showElapsedDisplaySheet();
                    } else if ("elapsed_alignment".equals(selected)) {
                        showElapsedAlignmentSheet();
                    } else if ("elapsed_size".equals(selected)) {
                        showElapsedSizeSheet();
                    } else if ("elapsed_font".equals(selected)) {
                        showElapsedFontSheet();
                    } else if ("elapsed_flag".equals(selected)) {
                        boolean enabled = bundle.getBoolean(
                                com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SWITCH_STATE,
                                true);
                        if (sharedPreferencesManager != null) {
                            sharedPreferencesManager.sharedPreferences.edit()
                                    .putBoolean(Constants.PREF_HOME_ELAPSED_SHOW_FLAG, enabled)
                                    .apply();
                            sharedPreferencesManager.sharedPreferences.edit()
                                    .remove(Constants.PREF_SCREEN_RECORDING_ELAPSED_TIME_LABELS)
                                    .apply();
                        }
                        applyElapsedFlagPreference();
                    } else if ("elapsed_background".equals(selected)) {
                        showElapsedBackgroundSheet();
                    }
                });

        com.fadcam.ui.picker.PickerBottomSheetFragment sheet =
                com.fadcam.ui.picker.PickerBottomSheetFragment.newInstanceGradient(
                        getString(R.string.home_elapsed_customize_title),
                        items,
                        null,
                        ELAPSED_CUSTOMIZE_RESULT_KEY,
                        getString(R.string.home_elapsed_customize_helper),
                        true);
        Bundle args = sheet.getArguments();
        if (args != null) {
            args.putBoolean(com.fadcam.ui.picker.PickerBottomSheetFragment.ARG_HIDE_CHECK, true);
        }
        sheet.show(getParentFragmentManager(), "home_elapsed_customize_sheet");
    }

    private void showElapsedDisplaySheet() {
        if (!isAdded() || getActivity() == null) return;

        ArrayList<com.fadcam.ui.picker.OptionItem> items = new ArrayList<>();
        items.add(new com.fadcam.ui.picker.OptionItem(
                ELAPSED_DISPLAY_COMPACT_INLINE,
                getString(R.string.home_elapsed_display_compact),
                getString(R.string.home_elapsed_display_compact_desc),
                null, null, null, null, null, "timeline"));
        items.add(new com.fadcam.ui.picker.OptionItem(
                ELAPSED_DISPLAY_DIGITAL,
                getString(R.string.home_elapsed_display_digital),
                getString(R.string.home_elapsed_display_digital_desc),
                null, null, null, null, null, "schedule"));

        String selectedId = sharedPreferencesManager != null
                ? sharedPreferencesManager.sharedPreferences.getString(
                        Constants.PREF_HOME_ELAPSED_DISPLAY_MODE,
                        ELAPSED_DISPLAY_COMPACT_INLINE)
                : ELAPSED_DISPLAY_COMPACT_INLINE;

        getParentFragmentManager().setFragmentResultListener(
                ELAPSED_DISPLAY_RESULT_KEY,
                getViewLifecycleOwner(),
                (key, bundle) -> {
                    if (bundle == null) return;
                    String selected = bundle.getString(
                            com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SELECTED_ID,
                            ELAPSED_DISPLAY_COMPACT_INLINE);
                    if (sharedPreferencesManager != null) {
                        sharedPreferencesManager.sharedPreferences.edit()
                                .putString(Constants.PREF_HOME_ELAPSED_DISPLAY_MODE, selected)
                                .apply();
                    }
                    syncElapsedDisplayModeViews();
                    applyElapsedAlignmentPreference();
                    applyElapsedFontPreference();
                    applyElapsedSizePreference();
                    renderElapsedDisplay(latestElapsedDisplay, false);
                    updateStorageInfo();
                });

        com.fadcam.ui.picker.PickerBottomSheetFragment sheet =
                com.fadcam.ui.picker.PickerBottomSheetFragment.newInstanceGradient(
                        getString(R.string.home_elapsed_display_option),
                        items,
                        selectedId,
                        ELAPSED_DISPLAY_RESULT_KEY,
                        getString(R.string.home_elapsed_display_helper),
                        true);
        Bundle args = sheet.getArguments();
        if (args != null) {
            args.putBoolean(com.fadcam.ui.picker.PickerBottomSheetFragment.ARG_HIDE_CHECK, true);
        }
        sheet.show(getParentFragmentManager(), "home_elapsed_display_sheet");
    }

    private void showElapsedAlignmentSheet() {
        if (!isAdded() || getActivity() == null) return;

        ArrayList<com.fadcam.ui.picker.OptionItem> items = new ArrayList<>();
        items.add(new com.fadcam.ui.picker.OptionItem(
                ELAPSED_ALIGNMENT_CENTER,
                getString(R.string.home_elapsed_align_center),
                getString(R.string.home_elapsed_align_center_desc),
                null, null, null, null, null, "format_align_center"));
        items.add(new com.fadcam.ui.picker.OptionItem(
                ELAPSED_ALIGNMENT_START,
                getString(R.string.home_elapsed_align_left),
                getString(R.string.home_elapsed_align_left_desc),
                null, null, null, null, null, "format_align_left"));

        String selectedId = sharedPreferencesManager != null
                ? sharedPreferencesManager.sharedPreferences.getString(
                        Constants.PREF_HOME_ELAPSED_ALIGNMENT,
                        ELAPSED_ALIGNMENT_CENTER)
                : ELAPSED_ALIGNMENT_CENTER;

        getParentFragmentManager().setFragmentResultListener(
                ELAPSED_ALIGNMENT_RESULT_KEY,
                getViewLifecycleOwner(),
                (key, bundle) -> {
                    if (bundle == null) return;
                    String selected = bundle.getString(
                            com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SELECTED_ID,
                            ELAPSED_ALIGNMENT_CENTER);
                    if (sharedPreferencesManager != null) {
                        sharedPreferencesManager.sharedPreferences.edit()
                                .putString(Constants.PREF_HOME_ELAPSED_ALIGNMENT, selected)
                                .apply();
                    }
                    applyElapsedAlignmentPreference();
                });

        com.fadcam.ui.picker.PickerBottomSheetFragment sheet =
                com.fadcam.ui.picker.PickerBottomSheetFragment.newInstanceGradient(
                        getString(R.string.home_elapsed_alignment_option),
                        items,
                        selectedId,
                        ELAPSED_ALIGNMENT_RESULT_KEY,
                        getString(R.string.home_elapsed_alignment_helper),
                        true);
        Bundle args = sheet.getArguments();
        if (args != null) {
            args.putBoolean(com.fadcam.ui.picker.PickerBottomSheetFragment.ARG_HIDE_CHECK, true);
        }
        sheet.show(getParentFragmentManager(), "home_elapsed_alignment_sheet");
    }

    private void showElapsedSizeSheet() {
        if (!isAdded() || getActivity() == null) return;

        ArrayList<com.fadcam.ui.picker.OptionItem> items = new ArrayList<>();
        items.add(new com.fadcam.ui.picker.OptionItem(
                ELAPSED_SIZE_SMALL,
                getString(R.string.home_elapsed_size_small),
                getString(R.string.home_elapsed_size_small_desc),
                null, null, null, null, null, "short_text"));
        items.add(new com.fadcam.ui.picker.OptionItem(
                ELAPSED_SIZE_MEDIUM,
                getString(R.string.home_elapsed_size_medium),
                getString(R.string.home_elapsed_size_medium_desc),
                null, null, null, null, null, "format_size"));
        items.add(new com.fadcam.ui.picker.OptionItem(
                ELAPSED_SIZE_LARGE,
                getString(R.string.home_elapsed_size_large),
                getString(R.string.home_elapsed_size_large_desc),
                null, null, null, null, null, "title"));

        String selectedId = sharedPreferencesManager != null
                ? sharedPreferencesManager.sharedPreferences.getString(
                        Constants.PREF_HOME_ELAPSED_SIZE,
                        ELAPSED_SIZE_MEDIUM)
                : ELAPSED_SIZE_MEDIUM;

        getParentFragmentManager().setFragmentResultListener(
                ELAPSED_SIZE_RESULT_KEY,
                getViewLifecycleOwner(),
                (key, bundle) -> {
                    if (bundle == null) return;
                    String selected = bundle.getString(
                            com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SELECTED_ID,
                            ELAPSED_SIZE_MEDIUM);
                    if (sharedPreferencesManager != null) {
                        sharedPreferencesManager.sharedPreferences.edit()
                                .putString(Constants.PREF_HOME_ELAPSED_SIZE, selected)
                                .apply();
                    }
                    applyElapsedSizePreference();
                });

        com.fadcam.ui.picker.PickerBottomSheetFragment sheet =
                com.fadcam.ui.picker.PickerBottomSheetFragment.newInstanceGradient(
                        getString(R.string.home_elapsed_size_option),
                        items,
                        selectedId,
                        ELAPSED_SIZE_RESULT_KEY,
                        getString(R.string.home_elapsed_size_helper),
                        true);
        Bundle args = sheet.getArguments();
        if (args != null) {
            args.putBoolean(com.fadcam.ui.picker.PickerBottomSheetFragment.ARG_HIDE_CHECK, true);
        }
        sheet.show(getParentFragmentManager(), "home_elapsed_size_sheet");
    }

    private void showElapsedFontSheet() {
        if (!isAdded() || getActivity() == null) return;

        ArrayList<com.fadcam.ui.picker.OptionItem> items = new ArrayList<>();
        items.add(new com.fadcam.ui.picker.OptionItem(
                ELAPSED_FONT_UBUNTU,
                getString(R.string.home_elapsed_font_ubuntu),
                getString(R.string.home_elapsed_font_ubuntu_desc),
                null, null, null, null, null, "font_download"));
        items.add(new com.fadcam.ui.picker.OptionItem(
                ELAPSED_FONT_MONOSPACE,
                getString(R.string.home_elapsed_font_monospace),
                getString(R.string.home_elapsed_font_monospace_desc),
                null, null, null, null, null, "code"));
        items.add(new com.fadcam.ui.picker.OptionItem(
                ELAPSED_FONT_DOTO,
                getString(R.string.home_elapsed_font_doto),
                getString(R.string.home_elapsed_font_doto_desc),
                null, null, null, null, null, "auto_awesome"));

        String selectedId = sharedPreferencesManager != null
                ? sharedPreferencesManager.sharedPreferences.getString(
                        Constants.PREF_HOME_ELAPSED_FONT,
                        ELAPSED_FONT_UBUNTU)
                : ELAPSED_FONT_UBUNTU;

        getParentFragmentManager().setFragmentResultListener(
                ELAPSED_FONT_RESULT_KEY,
                getViewLifecycleOwner(),
                (key, bundle) -> {
                    if (bundle == null) return;
                    String selected = bundle.getString(
                            com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SELECTED_ID,
                            ELAPSED_FONT_UBUNTU);
                    if (sharedPreferencesManager != null) {
                        sharedPreferencesManager.sharedPreferences.edit()
                                .putString(Constants.PREF_HOME_ELAPSED_FONT, selected)
                                .apply();
                    }
                    applyElapsedFontPreference();
                });

        com.fadcam.ui.picker.PickerBottomSheetFragment sheet =
                com.fadcam.ui.picker.PickerBottomSheetFragment.newInstanceGradient(
                        getString(R.string.home_elapsed_font_option),
                        items,
                        selectedId,
                        ELAPSED_FONT_RESULT_KEY,
                        getString(R.string.home_elapsed_font_helper),
                        true);
        Bundle args = sheet.getArguments();
        if (args != null) {
            args.putBoolean(com.fadcam.ui.picker.PickerBottomSheetFragment.ARG_HIDE_CHECK, true);
        }
        sheet.show(getParentFragmentManager(), "home_elapsed_font_sheet");
    }

    private void showElapsedFlagSheet() {
        if (!isAdded() || getActivity() == null) return;

        ArrayList<com.fadcam.ui.picker.OptionItem> items = new ArrayList<>();
        items.add(new com.fadcam.ui.picker.OptionItem(
                ELAPSED_FLAG_SHOW,
                getString(R.string.home_elapsed_flag_show),
                getString(R.string.home_elapsed_flag_show_desc),
                null, null, null, null, null, "flag"));
        items.add(new com.fadcam.ui.picker.OptionItem(
                ELAPSED_FLAG_HIDE,
                getString(R.string.home_elapsed_flag_hide),
                getString(R.string.home_elapsed_flag_hide_desc),
                null, null, null, null, null, "hide_image"));

        String selectedId = sharedPreferencesManager != null
                ? (sharedPreferencesManager.sharedPreferences.getBoolean(
                        Constants.PREF_HOME_ELAPSED_SHOW_FLAG, true)
                        ? ELAPSED_FLAG_SHOW : ELAPSED_FLAG_HIDE)
                : ELAPSED_FLAG_SHOW;

        getParentFragmentManager().setFragmentResultListener(
                ELAPSED_FLAG_RESULT_KEY,
                getViewLifecycleOwner(),
                (key, bundle) -> {
                    if (bundle == null) return;
                    String selected = bundle.getString(
                            com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SELECTED_ID,
                            ELAPSED_FLAG_SHOW);
                    if (sharedPreferencesManager != null) {
                        sharedPreferencesManager.sharedPreferences.edit()
                                .putBoolean(Constants.PREF_HOME_ELAPSED_SHOW_FLAG, ELAPSED_FLAG_SHOW.equals(selected))
                                .apply();
                    }
                    applyElapsedFlagPreference();
                });

        com.fadcam.ui.picker.PickerBottomSheetFragment sheet =
                com.fadcam.ui.picker.PickerBottomSheetFragment.newInstanceGradient(
                        getString(R.string.home_elapsed_flag_option),
                        items,
                        selectedId,
                        ELAPSED_FLAG_RESULT_KEY,
                        getString(R.string.home_elapsed_flag_helper),
                        true);
        Bundle args = sheet.getArguments();
        if (args != null) {
            args.putBoolean(com.fadcam.ui.picker.PickerBottomSheetFragment.ARG_HIDE_CHECK, true);
        }
        sheet.show(getParentFragmentManager(), "home_elapsed_flag_sheet");
    }

    private void showElapsedBackgroundSheet() {
        if (!isAdded() || getActivity() == null) return;

        ArrayList<com.fadcam.ui.picker.OptionItem> items = new ArrayList<>();
        items.add(new com.fadcam.ui.picker.OptionItem(
                ELAPSED_BACKGROUND_BLACK,
                getString(R.string.home_elapsed_background_black),
                getString(R.string.home_elapsed_background_black_desc),
                null, null, null, null, null, "crop_portrait"));
        items.add(new com.fadcam.ui.picker.OptionItem(
                ELAPSED_BACKGROUND_WHITE,
                getString(R.string.home_elapsed_background_white),
                getString(R.string.home_elapsed_background_white_desc),
                null, null, null, null, null, "crop_portrait"));
        items.add(new com.fadcam.ui.picker.OptionItem(
                ELAPSED_BACKGROUND_TRANSPARENT,
                getString(R.string.home_elapsed_background_transparent),
                getString(R.string.home_elapsed_background_transparent_desc),
                null, null, null, null, null, "texture"));

        String selectedId = sharedPreferencesManager != null
                ? sharedPreferencesManager.sharedPreferences.getString(
                        Constants.PREF_HOME_ELAPSED_BACKGROUND,
                        ELAPSED_BACKGROUND_BLACK)
                : ELAPSED_BACKGROUND_BLACK;

        getParentFragmentManager().setFragmentResultListener(
                ELAPSED_BACKGROUND_RESULT_KEY,
                getViewLifecycleOwner(),
                (key, bundle) -> {
                    if (bundle == null) return;
                    String selected = bundle.getString(
                            com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SELECTED_ID,
                            ELAPSED_BACKGROUND_BLACK);
                    if (sharedPreferencesManager != null) {
                        sharedPreferencesManager.sharedPreferences.edit()
                                .putString(Constants.PREF_HOME_ELAPSED_BACKGROUND, selected)
                                .apply();
                    }
                    updateElapsedHeroAppearance();
                });

        com.fadcam.ui.picker.PickerBottomSheetFragment sheet =
                com.fadcam.ui.picker.PickerBottomSheetFragment.newInstanceGradient(
                        getString(R.string.home_elapsed_background_option),
                        items,
                        selectedId,
                        ELAPSED_BACKGROUND_RESULT_KEY,
                        getString(R.string.home_elapsed_background_helper),
                        true);
        Bundle args = sheet.getArguments();
        if (args != null) {
            args.putBoolean(com.fadcam.ui.picker.PickerBottomSheetFragment.ARG_HIDE_CHECK, true);
        }
        sheet.show(getParentFragmentManager(), "home_elapsed_background_sheet");
    }

    private void showStorageCustomizeSheet() {
        if (!isAdded() || getActivity() == null) return;

        ArrayList<com.fadcam.ui.picker.OptionItem> items = new ArrayList<>();
        items.add(new com.fadcam.ui.picker.OptionItem(
                "storage_style",
                getString(R.string.home_storage_indicator_option),
                getString(R.string.home_storage_indicator_option_desc),
                null, null, R.drawable.ic_arrow_right, null, null, "donut_large"));
        items.add(new com.fadcam.ui.picker.OptionItem(
                "storage_total",
                getString(R.string.home_storage_total_option),
                getString(R.string.home_storage_total_option_desc),
                null, null, null, true,
                sharedPreferencesManager != null && sharedPreferencesManager.sharedPreferences.getBoolean(Constants.PREF_HOME_STORAGE_SHOW_TOTAL, true),
                "storage"));

        getParentFragmentManager().setFragmentResultListener(
                STORAGE_CUSTOMIZE_RESULT_KEY,
                getViewLifecycleOwner(),
                (key, bundle) -> {
                    if (bundle == null) return;
                    String selected = bundle.getString(
                            com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SELECTED_ID,
                            "");
                    if ("storage_style".equals(selected)) {
                        showStorageIndicatorStyleSheet();
                    } else if ("storage_total".equals(selected)) {
                        boolean enabled = bundle.getBoolean(
                                com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SWITCH_STATE,
                                true);
                        if (sharedPreferencesManager != null) {
                            sharedPreferencesManager.sharedPreferences.edit()
                                    .putBoolean(Constants.PREF_HOME_STORAGE_SHOW_TOTAL, enabled)
                                    .apply();
                        }
                        applyStorageTotalVisibilityPreference();
                    }
                });

        com.fadcam.ui.picker.PickerBottomSheetFragment sheet =
                com.fadcam.ui.picker.PickerBottomSheetFragment.newInstanceGradient(
                        getString(R.string.home_storage_customize_title),
                        items,
                        null,
                        STORAGE_CUSTOMIZE_RESULT_KEY,
                        getString(R.string.home_storage_customize_helper),
                        true);
        Bundle args = sheet.getArguments();
        if (args != null) {
            args.putBoolean(com.fadcam.ui.picker.PickerBottomSheetFragment.ARG_HIDE_CHECK, true);
        }
        sheet.show(getParentFragmentManager(), "home_storage_customize_sheet");
    }

    private void showStorageIndicatorStyleSheet() {
        if (!isAdded() || getActivity() == null) return;

        ArrayList<com.fadcam.ui.picker.OptionItem> items = new ArrayList<>();
        items.add(new com.fadcam.ui.picker.OptionItem(
                STORAGE_INDICATOR_RING,
                getString(R.string.home_storage_indicator_ring),
                getString(R.string.home_storage_indicator_ring_desc),
                null, null, null, null, null, "donut_large"));
        items.add(new com.fadcam.ui.picker.OptionItem(
                STORAGE_INDICATOR_MICRO_PILL,
                getString(R.string.home_storage_indicator_bar),
                getString(R.string.home_storage_indicator_bar_desc),
                null, null, null, null, null, "view_stream"));
        items.add(new com.fadcam.ui.picker.OptionItem(
                STORAGE_INDICATOR_VERTICAL_BAR,
                getString(R.string.home_storage_indicator_vertical),
                getString(R.string.home_storage_indicator_vertical_desc),
                null, null, null, null, null, "align_vertical_bottom"));

        String selectedId = sharedPreferencesManager != null
                ? sharedPreferencesManager.sharedPreferences.getString(
                        Constants.PREF_HOME_STORAGE_INDICATOR_STYLE,
                        STORAGE_INDICATOR_RING)
                : STORAGE_INDICATOR_RING;

        getParentFragmentManager().setFragmentResultListener(
                STORAGE_INDICATOR_STYLE_RESULT_KEY,
                getViewLifecycleOwner(),
                (key, bundle) -> {
                    if (bundle == null) return;
                    String selected = bundle.getString(
                            com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SELECTED_ID,
                            STORAGE_INDICATOR_RING);
                    if (sharedPreferencesManager != null) {
                        sharedPreferencesManager.sharedPreferences.edit()
                                .putString(Constants.PREF_HOME_STORAGE_INDICATOR_STYLE, selected)
                                .apply();
                    }
                    applyStorageIndicatorStylePreference();
                });

        com.fadcam.ui.picker.PickerBottomSheetFragment sheet =
                com.fadcam.ui.picker.PickerBottomSheetFragment.newInstanceGradient(
                        getString(R.string.home_storage_indicator_option),
                        items,
                        selectedId,
                        STORAGE_INDICATOR_STYLE_RESULT_KEY,
                        getString(R.string.home_storage_indicator_helper),
                        true);
        Bundle args = sheet.getArguments();
        if (args != null) {
            args.putBoolean(com.fadcam.ui.picker.PickerBottomSheetFragment.ARG_HIDE_CHECK, true);
        }
        sheet.show(getParentFragmentManager(), "home_storage_indicator_style_sheet");
    }

    private void showStorageTotalSheet() {
        if (!isAdded() || getActivity() == null) return;

        ArrayList<com.fadcam.ui.picker.OptionItem> items = new ArrayList<>();
        items.add(new com.fadcam.ui.picker.OptionItem(
                STORAGE_TOTAL_VISIBLE,
                getString(R.string.home_storage_total_show),
                getString(R.string.home_storage_total_show_desc),
                null, null, null, null, null, "visibility"));
        items.add(new com.fadcam.ui.picker.OptionItem(
                STORAGE_TOTAL_HIDDEN,
                getString(R.string.home_storage_total_hide),
                getString(R.string.home_storage_total_hide_desc),
                null, null, null, null, null, "visibility_off"));

        String selectedId = sharedPreferencesManager != null
                ? (sharedPreferencesManager.sharedPreferences.getBoolean(
                        Constants.PREF_HOME_STORAGE_SHOW_TOTAL, true)
                        ? STORAGE_TOTAL_VISIBLE : STORAGE_TOTAL_HIDDEN)
                : STORAGE_TOTAL_VISIBLE;

        getParentFragmentManager().setFragmentResultListener(
                STORAGE_TOTAL_RESULT_KEY,
                getViewLifecycleOwner(),
                (key, bundle) -> {
                    if (bundle == null) return;
                    String selected = bundle.getString(
                            com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SELECTED_ID,
                            STORAGE_TOTAL_VISIBLE);
                    if (sharedPreferencesManager != null) {
                        sharedPreferencesManager.sharedPreferences.edit()
                                .putBoolean(Constants.PREF_HOME_STORAGE_SHOW_TOTAL, STORAGE_TOTAL_VISIBLE.equals(selected))
                                .apply();
                    }
                    applyStorageTotalVisibilityPreference();
                });

        com.fadcam.ui.picker.PickerBottomSheetFragment sheet =
                com.fadcam.ui.picker.PickerBottomSheetFragment.newInstanceGradient(
                        getString(R.string.home_storage_total_option),
                        items,
                        selectedId,
                        STORAGE_TOTAL_RESULT_KEY,
                        getString(R.string.home_storage_total_helper),
                        true);
        Bundle args = sheet.getArguments();
        if (args != null) {
            args.putBoolean(com.fadcam.ui.picker.PickerBottomSheetFragment.ARG_HIDE_CHECK, true);
        }
        sheet.show(getParentFragmentManager(), "home_storage_total_sheet");
    }

    private void showTimeLeftColorSheet() {
        if (!isAdded() || getActivity() == null) return;

        ArrayList<com.fadcam.ui.picker.OptionItem> items = new ArrayList<>();
        String currentHex = sharedPreferencesManager != null
                ? sharedPreferencesManager.sharedPreferences.getString(
                        Constants.PREF_HOME_TIME_LEFT_COLOR,
                        "#F44336")
                : "#F44336";
        String selectedId = currentHex;
        for (int i = 0; i < CLOCK_COLOR_HEX_VALUES.length; i++) {
            items.add(new com.fadcam.ui.picker.OptionItem(
                    CLOCK_COLOR_HEX_VALUES[i],
                    CLOCK_COLOR_NAMES[i],
                    getString(R.string.home_time_left_color_choice_desc, CLOCK_COLOR_HEX_VALUES[i]),
                    Color.parseColor(CLOCK_COLOR_HEX_VALUES[i]),
                    null, null, null, null, null));
        }

        getParentFragmentManager().setFragmentResultListener(
                TIME_LEFT_COLOR_RESULT_KEY,
                getViewLifecycleOwner(),
                (key, bundle) -> {
                    if (bundle == null) return;
                    String selected = bundle.getString(
                            com.fadcam.ui.picker.PickerBottomSheetFragment.BUNDLE_SELECTED_ID,
                            "#F44336");
                    if (sharedPreferencesManager != null) {
                        sharedPreferencesManager.sharedPreferences.edit()
                                .putString(Constants.PREF_HOME_TIME_LEFT_COLOR, selected)
                                .apply();
                    }
                    applyTimeLeftAccentPreference();
                });

        com.fadcam.ui.picker.PickerBottomSheetFragment sheet =
                com.fadcam.ui.picker.PickerBottomSheetFragment.newInstanceGradient(
                        getString(R.string.home_time_left_color_title),
                        items,
                        selectedId,
                        TIME_LEFT_COLOR_RESULT_KEY,
                        getString(R.string.home_time_left_color_helper),
                        true);
        Bundle args = sheet.getArguments();
        if (args != null) {
            args.putBoolean(com.fadcam.ui.picker.PickerBottomSheetFragment.ARG_HIDE_CHECK, true);
        }
        sheet.show(getParentFragmentManager(), "home_time_left_color_sheet");
    }

    private void applyElapsedAlignmentPreference() {
        if (sharedPreferencesManager == null || layoutElapsedContent == null) {
            return;
        }

        String alignment = sharedPreferencesManager.sharedPreferences.getString(
                Constants.PREF_HOME_ELAPSED_ALIGNMENT,
                ELAPSED_ALIGNMENT_CENTER);
        boolean startAligned = ELAPSED_ALIGNMENT_START.equals(alignment);
        int startInset = startAligned ? dpToPxInt(18) : 0;

        layoutElapsedContent.setGravity(startAligned ? Gravity.START : Gravity.CENTER_HORIZONTAL);
        // Only the horizontal inset is owned by the alignment preference. The vertical padding
        // belongs to the card and must keep the value declared in fragment_home.xml — zeroing it
        // here placed the content flush against the card edge and clipped the first line.
        int contentPadV = getResources().getDimensionPixelSize(R.dimen.home_hero_padding_v);
        layoutElapsedContent.setPaddingRelative(startInset, contentPadV, 0, contentPadV);

        if (layoutElapsedMetaRow != null) {
            layoutElapsedMetaRow.setGravity(startAligned
                    ? (Gravity.START | Gravity.CENTER_VERTICAL)
                    : Gravity.CENTER);
        }

        if (tvElapsedTitle != null) {
            tvElapsedTitle.setGravity(startAligned ? Gravity.START : Gravity.CENTER);
            ViewGroup.LayoutParams params = tvElapsedTitle.getLayoutParams();
            if (params instanceof LinearLayout.LayoutParams) {
                ((LinearLayout.LayoutParams) params).gravity = startAligned ? Gravity.START : Gravity.CENTER_HORIZONTAL;
                tvElapsedTitle.setLayoutParams(params);
            }
            tvElapsedTitle.setTextAlignment(startAligned ? View.TEXT_ALIGNMENT_VIEW_START : View.TEXT_ALIGNMENT_CENTER);
        }

        if (viewElapsedCompact != null) {
            viewElapsedCompact.setContentGravity(startAligned ? Gravity.START : Gravity.CENTER_HORIZONTAL);
            ViewGroup.LayoutParams params = viewElapsedCompact.getLayoutParams();
            if (params instanceof LinearLayout.LayoutParams) {
                ((LinearLayout.LayoutParams) params).gravity = startAligned ? Gravity.START : Gravity.CENTER_HORIZONTAL;
                viewElapsedCompact.setLayoutParams(params);
            }
            viewElapsedCompact.setTextAlignment(startAligned ? View.TEXT_ALIGNMENT_VIEW_START : View.TEXT_ALIGNMENT_CENTER);
        }

        if (tvElapsedSubtitle != null) {
            tvElapsedSubtitle.setTextAlignment(startAligned ? View.TEXT_ALIGNMENT_VIEW_START : View.TEXT_ALIGNMENT_CENTER);
        }
    }

    private void applyElapsedSizePreference() {
        if (sharedPreferencesManager == null || (tvElapsedTitle == null && viewElapsedCompact == null)) {
            return;
        }

        String size = sharedPreferencesManager.sharedPreferences.getString(
                Constants.PREF_HOME_ELAPSED_SIZE,
                ELAPSED_SIZE_MEDIUM);
        boolean compactElapsed = getResources().getConfiguration().smallestScreenWidthDp < 400;
        float textSizeSp;
        if (ELAPSED_SIZE_SMALL.equals(size)) {
            textSizeSp = isLandscapeMode() ? 16f : (compactElapsed ? 20f : 18f);
        } else if (ELAPSED_SIZE_LARGE.equals(size)) {
            textSizeSp = isLandscapeMode() ? 26f : 29f;
        } else {
            textSizeSp = isLandscapeMode() ? 21f : (compactElapsed ? 24f : 23f);
        }

        CharSequence currentText = isElapsedDigitalDisplayMode()
            ? (tvElapsedTitle != null ? tvElapsedTitle.getText() : null)
            : (viewElapsedCompact != null ? viewElapsedCompact.getDisplayText() : null);
        String elapsedText = currentText != null ? currentText.toString().trim() : "";
        if (!elapsedText.isEmpty()) {
            if (isElapsedDigitalDisplayMode()) {
                if (elapsedText.length() > 8) {
                    textSizeSp -= isLandscapeMode() ? 1.5f : 1.25f;
                }
                if (elapsedText.length() > 10) {
                    textSizeSp -= isLandscapeMode() ? 1.5f : 1.25f;
                }
            } else {
                int tokenCount = elapsedText.split("\\s+").length;
                if (tokenCount >= 2) {
                    textSizeSp -= isLandscapeMode() ? 1.25f : 1.5f;
                }
                if (elapsedText.length() > 10) {
                    textSizeSp -= isLandscapeMode() ? 1.5f : 2f;
                }
                if (elapsedText.length() > 14) {
                    textSizeSp -= isLandscapeMode() ? 1f : 1.5f;
                }
            }
        }
        textSizeSp = Math.max(isLandscapeMode() ? 14f : 15f, textSizeSp);
        if (tvElapsedTitle != null) {
            tvElapsedTitle.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, textSizeSp);
        }
        if (viewElapsedCompact != null) {
            viewElapsedCompact.setSegmentTextSizeSp(textSizeSp);
        }
    }

    private void applyElapsedFontPreference() {
        if (sharedPreferencesManager == null || (tvElapsedTitle == null && viewElapsedCompact == null)) {
            return;
        }
        if (isElapsedDigitalDisplayMode()) {
            // Keep digital timer spacing rigid to avoid colon-adjacent jitter.
            if (tvElapsedTitle != null) {
                tvElapsedTitle.setTypeface(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD);
                tvElapsedTitle.setLetterSpacing(0f);
                tvElapsedTitle.setFontFeatureSettings("tnum");
            }
            return;
        }
        String fontPref = sharedPreferencesManager.sharedPreferences.getString(
                Constants.PREF_HOME_ELAPSED_FONT,
                ELAPSED_FONT_UBUNTU);
        android.graphics.Typeface elapsedTypeface = null;
        if (ELAPSED_FONT_MONOSPACE.equals(fontPref)) {
            elapsedTypeface = android.graphics.Typeface.MONOSPACE;
        } else if (ELAPSED_FONT_DOTO.equals(fontPref)) {
            try {
                elapsedTypeface = android.graphics.Typeface.createFromAsset(
                        requireContext().getAssets(),
                        "doto.ttf");
            } catch (Exception e) {
                android.graphics.Typeface ubuntu = ResourcesCompat.getFont(requireContext(), R.font.ubuntu_regular);
                elapsedTypeface = ubuntu;
            }
        } else {
            elapsedTypeface = ResourcesCompat.getFont(requireContext(), R.font.ubuntu_regular);
        }
        if (tvElapsedTitle != null) {
            tvElapsedTitle.setTypeface(elapsedTypeface, android.graphics.Typeface.BOLD);
            tvElapsedTitle.setLetterSpacing(0.005f);
            tvElapsedTitle.setFontFeatureSettings("tnum");
        }
        if (viewElapsedCompact != null) {
            viewElapsedCompact.setSegmentTypeface(elapsedTypeface, android.graphics.Typeface.BOLD);
            viewElapsedCompact.setSegmentLetterSpacing(0.005f);
            viewElapsedCompact.setSegmentFontFeatureSettings("tnum");
        }
    }

    private void applyElapsedFlagPreference() {
        if (sharedPreferencesManager == null || ivElapsedAccent == null) {
            return;
        }
        boolean showFlag = sharedPreferencesManager.sharedPreferences.getBoolean(
                Constants.PREF_HOME_ELAPSED_SHOW_FLAG,
                true);
        ivElapsedAccent.setVisibility(showFlag ? View.VISIBLE : View.GONE);
        // Minimum height is owned by the card's XML/dimen (see updateElapsedHeroAppearance),
        // not by the flag preference. Setting it here duplicated that rule.
    }

    private void applyStorageIndicatorStylePreference() {
        if (sharedPreferencesManager == null || storageProgressRing == null) {
            return;
        }

        String style = sharedPreferencesManager.sharedPreferences.getString(
                Constants.PREF_HOME_STORAGE_INDICATOR_STYLE,
                STORAGE_INDICATOR_RING);
        int viewStyle;
        if (STORAGE_INDICATOR_MICRO_PILL.equals(style)) {
            viewStyle = com.fadcam.ui.utils.StorageProgressRingView.STYLE_MICRO_PILL_BAR;
        } else if (STORAGE_INDICATOR_VERTICAL_BAR.equals(style)) {
            viewStyle = com.fadcam.ui.utils.StorageProgressRingView.STYLE_VERTICAL_BAR;
        } else {
            viewStyle = com.fadcam.ui.utils.StorageProgressRingView.STYLE_RING;
        }
        storageProgressRing.setIndicatorStyle(viewStyle);
    }

    protected void applyStorageTotalVisibilityPreference() {
        if (sharedPreferencesManager == null || tvSpaceTotal == null) {
            return;
        }
        boolean showTotal = sharedPreferencesManager.sharedPreferences.getBoolean(
                Constants.PREF_HOME_STORAGE_SHOW_TOTAL,
                true);
        tvSpaceTotal.setVisibility(showTotal ? View.VISIBLE : View.GONE);
    }

    private void applyTimeLeftAccentPreference() {
        if (sharedPreferencesManager == null) {
            return;
        }
        String colorHex = sharedPreferencesManager.sharedPreferences.getString(
                Constants.PREF_HOME_TIME_LEFT_COLOR,
                "#F44336");
        int accentColor = Color.parseColor(colorHex);
        if (tvEstimateTitle != null) {
            tvEstimateTitle.setTextColor(accentColor);
        }
        // The time-left icon is full-colour artwork now, so it must not be tinted with
        // the user's accent colour: a colour filter would flatten the whole image to
        // one shade. The accent still colours the countdown text above it.
        if (ivEstimateIcon != null) {
            ivEstimateIcon.setColorFilter(null);
        }
    }

    private void updateElapsedHeroAppearance() {
        if (cardElapsedHero == null) {
            return;
        }

        String backgroundPref = sharedPreferencesManager != null
                ? sharedPreferencesManager.sharedPreferences.getString(
                        Constants.PREF_HOME_ELAPSED_BACKGROUND,
                        ELAPSED_BACKGROUND_BLACK)
                : ELAPSED_BACKGROUND_BLACK;
        boolean useBlackCard = ELAPSED_BACKGROUND_BLACK.equals(backgroundPref);
        boolean useWhiteCard = ELAPSED_BACKGROUND_WHITE.equals(backgroundPref);

        int backgroundColor;
        int strokeColor;
        int railStrokeColor = resolveThemeColor(R.attr.homeRailCardBorder);
        int titleColor;
        int subtitleColor;
        int iconColor;
        int stateIconRes;

        if (isModePausedForElapsedAppearance()) {
            backgroundColor = useBlackCard
                    ? Color.parseColor("#E6000000")
                    : useWhiteCard ? Color.parseColor("#F7F3EE") : Color.TRANSPARENT;
            strokeColor = useBlackCard || useWhiteCard ? railStrokeColor : Color.TRANSPARENT;
            titleColor = useWhiteCard ? Color.parseColor("#6C4B12") : Color.parseColor("#FFF6E2");
            subtitleColor = useWhiteCard ? Color.parseColor("#A07024") : Color.parseColor("#D8B06C");
            iconColor = useWhiteCard ? Color.parseColor("#A07024") : Color.parseColor("#C8923A");
            stateIconRes = R.drawable.pause_rounded;
        } else if (isModeRecordingForElapsedAppearance()) {
            backgroundColor = useBlackCard
                    ? Color.parseColor("#E6000000")
                    : useWhiteCard ? Color.parseColor("#F7FBF8") : Color.TRANSPARENT;
            strokeColor = useBlackCard || useWhiteCard ? railStrokeColor : Color.TRANSPARENT;
            titleColor = useWhiteCard ? Color.parseColor("#165B36") : Color.parseColor("#EDFFF4");
            subtitleColor = useWhiteCard ? Color.parseColor("#2F8A5A") : Color.parseColor("#8DE0AC");
            iconColor = useWhiteCard ? Color.parseColor("#2F8A5A") : Color.parseColor("#56C889");
            stateIconRes = R.drawable.play_button_rounded;
        } else {
            backgroundColor = useBlackCard
                    ? Color.parseColor("#E6000000")
                    : useWhiteCard ? Color.parseColor("#F4F6F8") : Color.TRANSPARENT;
            strokeColor = useBlackCard || useWhiteCard ? railStrokeColor : Color.TRANSPARENT;
            titleColor = useWhiteCard ? Color.parseColor("#33424C") : Color.parseColor("#C9D5DE");
            subtitleColor = useWhiteCard ? Color.parseColor("#667682") : Color.parseColor("#90A4AE");
            iconColor = useWhiteCard ? Color.parseColor("#667682") : Color.parseColor("#6B7C88");
            stateIconRes = R.drawable.play_button_rounded;
        }

        cardElapsedHero.setCardBackgroundColor(backgroundColor);
        cardElapsedHero.setStrokeColor(strokeColor);
        cardElapsedHero.setStrokeWidth((useBlackCard || useWhiteCard) ? dpToPxInt(1) : 0);
        cardElapsedHero.setRadius(dpToPxInt(12));
        cardElapsedHero.setCardElevation((useBlackCard || useWhiteCard) ? dpToPxInt(4) : 0);
        cardElapsedHero.setMinimumHeight(dpToPxInt(isLandscapeMode() ? 46 : 48));

        if (tvElapsedTitle != null) {
            tvElapsedTitle.setTextColor(titleColor);
        }
        if (viewElapsedCompact != null) {
            viewElapsedCompact.setSegmentTextColor(titleColor);
        }
        if (tvElapsedSubtitle != null) {
            tvElapsedSubtitle.setTextColor(subtitleColor);
        }
        if (tvElapsedStateIcon != null) {
            tvElapsedStateIcon.setImageResource(stateIconRes);
            tvElapsedStateIcon.setColorFilter(iconColor);
        }
    }

    /**
     * Helper method to make storage card text white for dark background
     */
    private void makeStorageCardTextWhite(ViewGroup viewGroup) {
        try {
            for (int i = 0; i < viewGroup.getChildCount(); i++) {
                View child = viewGroup.getChildAt(i);
                if (child instanceof TextView) {
                    TextView textView = (TextView) child;
                    String text = textView.getText().toString();

                    // Skip icon TextViews (they have their own colors)
                    if (
                        text.equals("timer") ||
                        text.equals("access_time") ||
                        text.equals("play_arrow") ||
                        text.equals("folder") ||
                        text.equals("database") ||
                        text.equals("camera_alt")
                    ) {
                        continue; // Skip icons, they're handled separately
                    }

                    // Make regular text white for dark background
                    textView.setTextColor(Color.WHITE);

                    // Handle if the text has any spans (HTML formatting)
                    CharSequence textContent = textView.getText();
                    if (textContent instanceof Spanned) {
                        // Create a new SpannableString that preserves formatting but forces white color
                        SpannableString newText = new SpannableString(
                            textContent
                        );
                        newText.setSpan(
                            new ForegroundColorSpan(Color.WHITE),
                            0,
                            newText.length(),
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                        );
                        textView.setText(newText);
                    }
                } else if (child instanceof ViewGroup) {
                    makeStorageCardTextWhite((ViewGroup) child);
                }
            }
        } catch (Exception e) {
            FLog.e(TAG, "Error making storage text white: " + e.getMessage());
        }
    }

    /**
     * Helper method to make all text in a ViewGroup black - more aggressive version
     */
    private void forceForceMakeAllTextBlack(ViewGroup viewGroup) {
        try {
            for (int i = 0; i < viewGroup.getChildCount(); i++) {
                View child = viewGroup.getChildAt(i);
                if (child instanceof TextView) {
                    TextView textView = (TextView) child;
                    textView.setTextColor(Color.BLACK);

                    // Handle if the text has any spans (HTML formatting)
                    CharSequence text = textView.getText();
                    if (text instanceof Spanned) {
                        // Create a new SpannableString that preserves formatting but forces black color
                        SpannableString newText = new SpannableString(text);
                        newText.setSpan(
                            new ForegroundColorSpan(Color.BLACK),
                            0,
                            newText.length(),
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                        );
                        textView.setText(newText);
                    }
                } else if (child instanceof ViewGroup) {
                    forceForceMakeAllTextBlack((ViewGroup) child);
                }
            }
        } catch (Exception e) {
            FLog.e(TAG, "Error making text black: " + e.getMessage());
        }
    }

    // Utility method to get the current app version (versionName)
    private String getAppVersionForUpdates() {
        try {
            android.content.pm.PackageManager pm =
                requireActivity().getPackageManager();
            android.content.pm.PackageInfo pInfo = pm.getPackageInfo(
                requireActivity().getPackageName(),
                0
            );
            return pInfo.versionName;
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            e.printStackTrace();
            return "N/A";
        }
    }

    /** Updates the hamburger menu update badge. */
    private void updateUpdateBadge(boolean show) {
        if (hamburgerBadgeDot != null) {
            hamburgerBadgeDot.setVisibility(show ? View.VISIBLE : View.GONE);
        }
    }

    /**
     * Callback interface for progressive loading operations to update UI
     * incrementally.
     */
    public interface ProgressCallback {
        void onProgress(int current, int total);
    }

    /**
     * Handle D-pad key events for Android TV navigation.
     * Delegates to system for focus navigation, handles ENTER/DPAD_CENTER for clicks.
     */
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        View view = getView();
        if (view == null) return false;
        
        // D-pad up/down: manual focus traversal with intelligent fallback
        if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
            View currentFocus = view.findFocus();
            if (currentFocus == null) {
                // No focus - request on first focusable element
                return view.requestFocus();
            }
            // Try to move focus up
            View next = currentFocus.focusSearch(View.FOCUS_UP);
            if (next != null && next != currentFocus) {
                return next.requestFocus();
            }
            return false;
        }
        
        if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
            View currentFocus = view.findFocus();
            if (currentFocus == null) {
                // No focus - request on first focusable element
                return view.requestFocus();
            }
            // Try to move focus down
            View next = currentFocus.focusSearch(View.FOCUS_DOWN);
            if (next != null && next != currentFocus) {
                return next.requestFocus();
            }
            return false;
        }
        
        // D-pad left/right: switch tabs (already handled by MainActivity, but allow fallback)
        if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
            return false; // Let MainActivity tab switching handle it
        }
        
        // D-pad center or ENTER: click focused view
        if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) {
            View focused = view.findFocus();
            if (focused != null) {
                if (focused.isClickable()) {
                    focused.performClick();
                    return true;
                } else if (focused.isFocusable()) {
                    // If not clickable but focusable (like an item), simulate click effect
                    focused.performClick();
                    return true;
                }
            }
            return false;
        }
        
        // Pass other keys to parent
        return false;
    }

}
