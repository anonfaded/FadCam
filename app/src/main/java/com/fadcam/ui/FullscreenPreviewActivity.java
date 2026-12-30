package com.fadcam.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.ActivityManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.SurfaceTexture;
import android.graphics.drawable.GradientDrawable;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Range;
import android.util.Rational;
import android.util.Size;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowCompat;

import com.fadcam.CameraType;
import com.fadcam.Constants;
import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.RecordingState;
import com.fadcam.RecordingControlIntents;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.VideoCodec;
import com.fadcam.dualcam.service.DualCameraRecordingService;
import com.fadcam.security.TabLock;
import com.fadcam.services.RecordingService;
import com.fadcam.ui.fullscreen.FullscreenGestureController;
import com.fadcam.ui.widgets.EvSliderView;
import com.fadcam.ui.widgets.PreviewAvatarController;
import com.fadcam.ui.picker.OptionItem;
import com.fadcam.ui.picker.PickerBottomSheetFragment;
import com.fadcam.ui.utils.HeaderContentMask;
import com.fadcam.ui.utils.HeaderInset;
import com.fadcam.util.RecordingPermissions;
import com.fadcam.utils.ServiceStartPolicy;
import com.fadcam.utils.camera.PreviewGeometry;
import com.fadcam.utils.camera.ZoomCapabilities;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Fullscreen camera viewfinder.
 *
 * <p>One view tree serves portrait and landscape; {@link #applyResponsiveLayout()}
 * only changes layout parameters. Camera switching, torch, focus, exposure, zoom,
 * recording, FadShot and audio all route through the same service intents and
 * preference keys as {@link HomeFragment}.</p>
 *
 * <p>Normal mode keeps the chrome visible. Immersive mode hides it and uses a
 * tap-to-reveal exit button, independently from tap-to-focus.</p>
 */
public class FullscreenPreviewActivity extends AppCompatActivity
        implements FullscreenGestureController.Listener {

    private static final String TAG = "FullscreenPreview";
    private static final int ANIM_DURATION_MS = 180;
    private static final long IMMERSIVE_HINT_MS = 2200L;
    private static final long IMMERSIVE_EXIT_TIMEOUT_MS = 3000L;
    private static final String STATE_IMMERSIVE = "fullscreen_immersive";
    private static final int FULLSCREEN_CONTROL_LIGHT = 0xFFE9E4DA;
    private static final int FULLSCREEN_CONTROL_INK = 0xFF111214;

    private static final int RES_IDLE = 0, RES_BLINK = 1, RES_WAKE = 2, RES_SLEEP = 3;
    private static final int[] FULLSCREEN_DEFAULT_DRAWABLES = {
            R.drawable.toggle_on_idle, R.drawable.toggle_on_blink,
            R.drawable.toggle_on_anim, R.drawable.toggle_off_anim
    };
    private static final java.util.Map<Integer, int[]> FULLSCREEN_EYE_COLOR_DRAWABLES;
    static {
        java.util.Map<Integer, int[]> m = new java.util.HashMap<>();
        m.put(0xFFE60012, new int[]{R.drawable.toggle_on_idle_ruby, R.drawable.toggle_on_blink_ruby, R.drawable.toggle_on_anim_ruby, R.drawable.toggle_off_anim_ruby});
        m.put(0xFF00B8D4, new int[]{R.drawable.toggle_on_idle_cyan, R.drawable.toggle_on_blink_cyan, R.drawable.toggle_on_anim_cyan, R.drawable.toggle_off_anim_cyan});
        m.put(0xFFAA00FF, new int[]{R.drawable.toggle_on_idle_violet, R.drawable.toggle_on_blink_violet, R.drawable.toggle_on_anim_violet, R.drawable.toggle_off_anim_violet});
        m.put(0xFF2962FF, new int[]{R.drawable.toggle_on_idle_cobalt, R.drawable.toggle_on_blink_cobalt, R.drawable.toggle_on_anim_cobalt, R.drawable.toggle_off_anim_cobalt});
        m.put(0xFFFFAB00, new int[]{R.drawable.toggle_on_idle_amber, R.drawable.toggle_on_blink_amber, R.drawable.toggle_on_anim_amber, R.drawable.toggle_off_anim_amber});
        m.put(0xFF00C853, new int[]{R.drawable.toggle_on_idle_lime, R.drawable.toggle_on_blink_lime, R.drawable.toggle_on_anim_lime, R.drawable.toggle_off_anim_lime});
        m.put(0xFFC51162, new int[]{R.drawable.toggle_on_idle_magenta, R.drawable.toggle_on_blink_magenta, R.drawable.toggle_on_anim_magenta, R.drawable.toggle_off_anim_magenta});
        FULLSCREEN_EYE_COLOR_DRAWABLES = java.util.Collections.unmodifiableMap(m);
    }

    // Root / preview
    private FrameLayout rootLayout;
    private TextureView textureView;
    private View previewGestureLayer;
    private Surface previewSurface;
    private int platformStatusBarHeightPx = -1;

    // Top chrome
    private View topControls;
    private View fullscreenDock;
    private View topScrim;
    private View bottomScrim;
    private LinearLayout cameraInfoPill;
    private TextView cameraInfoDot;
    private TextView textCameraInfo;
    private TextView btnImmersiveExit;
    private TextView textImmersiveHint;
    private View overlayFragmentContainer;

    // Zoom
    private com.fadcam.ui.widgets.ZoomRulerView zoomRuler;

    // Tools / actions
    private LinearLayout cameraTools;
    private View toolTorch;
    private View toolFocus;
    private View toolExposure;
    private View toolAudio;
    private View toolMirror;
    private ImageView ivToolTorch;
    private TextView ivToolFocus;
    private TextView ivToolExposure;
    private TextView ivToolAudio;
    private ImageView ivToolMirror;
    private TextView tvToolTorch;
    private TextView tvToolFocus;
    private TextView tvToolExposure;
    private TextView tvToolAudio;
    private TextView tvToolMirror;
    private LinearLayout btnFadShot;
    private ImageView ivFadShot;
    private TextView tvFadShot;
    private LinearLayout btnCameraSwitch;
    private ImageView ivCameraSwitch;
    private TextView tvCameraSwitch;
    private FrameLayout btnShutter;
    private View shutterInner;
    private View btnPauseAction;
    private TextView ivPauseIcon;
    private FrameLayout actionsRow;
    private LinearLayout evControlRow;
    private EvSliderView evSlider;
    private View btnAeLock;
    private TextView ivAeLock;

    // Avatar
    private FrameLayout flFullscreenPreviewAvatar;
    private ImageView ivFullscreenSleepAmbiance;
    private ImageView ivFullscreenWakeSun;
    private ImageView ivFullscreenPreviewAvatar;
    private View ivFullscreenPreviewEyeOverlay;
    private View zzzFullscreenBadgeGroup;
    private TextView tvFullscreenZzz1;
    private TextView tvFullscreenZzz2;
    private TextView tvFullscreenZzz3;
    private TextView textFullscreenPreviewHint;

    // State
    private SharedPreferencesManager prefs;
    private CameraManager cameraManager;
    private boolean immersiveMode;
    private boolean immersiveExitVisible;
    private boolean isTorchOn;
    private boolean isRecordingActive;
    private boolean isRecordingPaused;
    private boolean isPreviewOnlyActive;
    private boolean isPreviewAttachedInRecording = true;
    private boolean recordingRequestPending;
    private boolean tabLockPromptShowing;

    private float pinchZoomRatio = 1.0f;
    private long lastZoomDispatchMs;
    private float lastDispatchedZoomRatio = -1f;
    private float previewUiScale = 1.0f;
    private float previewUiPanX;
    private float previewUiPanY;

    private int currentEvIndex;
    private boolean aeLocked;
    private int evMinIndex = -4;
    private int evMaxIndex = 4;
    private float evStep = 1f;
    private boolean evControlVisible;
    private ValueAnimator evRowAnimator;
    private long lastEvDispatchMs;
    private int lastDispatchedEv = Integer.MIN_VALUE;
    private int afMode;
    private boolean cameraFlashAvailable;
    private boolean cameraAfAvailable;
    private boolean cameraEvAvailable;
    private boolean cameraFrontAvailable;
    private boolean cameraBackAvailable;

    private long recordingStartTime;
    private long recordingPauseStartedAt;
    private long recordingAccumulatedPausedDurationMs;

    private int insetTop;
    private int insetBottom;
    private int insetLeft;
    private int insetRight;

    private FullscreenGestureController gestureController;

    // Avatar animation state
    private boolean fullscreenAvatarLastEnabled;
    private boolean fullscreenAvatarWakingUp;
    private boolean isPreviewOpenAnimating;
    private boolean isPreviewCloseAnimating;
    private boolean fullscreenPreviewSurfaceWasShowing;
    private boolean previewHintHiddenForFrame;
    private boolean textureFrameSeen;
    private boolean previewWakeAnimationReady;
    private boolean previewWakeAnimationStarted;
    private int previewWakeGeneration;
    private PreviewAvatarController avatarController;
    private ValueAnimator shutterMorphAnimator;
    private boolean shutterRecordingState;
    private boolean shutterStateInitialized;
    private boolean shutterControlStyled;
    private boolean pauseControlStyled;
    private GradientDrawable shutterInnerDrawable;
    private Animator fullscreenIrisAnimator;
    private final java.util.Random fullscreenBlinkRandom = new java.util.Random();
    private final Handler fullscreenBlinkHandler = new Handler(Looper.getMainLooper());
    private Runnable fullscreenBlinkRunnable;
    private ValueAnimator fullscreenBreathingAnimator;
    private ObjectAnimator fullscreenAvatarFloatAnim;
    private ObjectAnimator fullscreenAmbianceTwinkleAnim;
    private ObjectAnimator fullscreenFloatingZAnim1;
    private ObjectAnimator fullscreenFloatingZAnim2;
    private ObjectAnimator fullscreenFloatingZAnim3;

    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private Runnable recordingTickRunnable;
    private Runnable immersiveHintRunnable;
    private Runnable immersiveExitRunnable;

    private boolean torchReceiverRegistered;
    private final BroadcastReceiver torchReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null || intent.getAction() == null) return;
            if (Constants.BROADCAST_ON_TORCH_STATE_CHANGED.equals(intent.getAction())) {
                isTorchOn = intent.getBooleanExtra(Constants.INTENT_EXTRA_TORCH_STATE, false);
                updateTorchUi();
            }
        }
    };

    private boolean recordingStateReceiverRegistered;
    private final BroadcastReceiver recordingStateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null || intent.getAction() == null) return;
            String action = intent.getAction();

            if (Constants.BROADCAST_ON_RECORDING_PAUSED.equals(action)
                    || Constants.BROADCAST_ON_DUAL_RECORDING_PAUSED.equals(action)) {
                isRecordingPaused = true;
                isRecordingActive = true;
                isPreviewAttachedInRecording = true;
                applyRecordingTimelineFromIntent(intent);
            } else if (Constants.BROADCAST_ON_RECORDING_RESUMED.equals(action)
                    || Constants.BROADCAST_ON_RECORDING_STARTED.equals(action)
                    || Constants.BROADCAST_ON_DUAL_RECORDING_RESUMED.equals(action)) {
                isRecordingPaused = false;
                isRecordingActive = true;
                isPreviewAttachedInRecording = true;
                applyRecordingTimelineFromIntent(intent);
                if (previewSurface != null && previewSurface.isValid()) {
                    scheduleSurfaceResendBurst();
                }
            } else if (Constants.BROADCAST_ON_RECORDING_STOPPED.equals(action)
                    || Constants.BROADCAST_ON_DUAL_RECORDING_STOPPED.equals(action)) {
                isRecordingPaused = false;
                isRecordingActive = false;
                isPreviewOnlyActive = false;
                recordingRequestPending = false;
                resetRecordingTimeline();
            } else if (Constants.BROADCAST_ON_RECORDING_STATE_CALLBACK.equals(action)) {
                try {
                    RecordingState state = com.fadcam.Utils.getSerializableExtraCompat(
                            intent, Constants.INTENT_EXTRA_RECORDING_STATE, RecordingState.class);
                    isPreviewOnlyActive = intent.getBooleanExtra(
                            Constants.EXTRA_PREVIEW_ONLY_ACTIVE, isPreviewOnlyActive);
                    applyRecordingTimelineFromIntent(intent);
                    if (state == RecordingState.PAUSED) {
                        isRecordingPaused = true;
                        isRecordingActive = true;
                        isPreviewAttachedInRecording = true;
                    } else if (state == RecordingState.IN_PROGRESS || state == RecordingState.STARTING) {
                        isRecordingPaused = false;
                        isRecordingActive = true;
                        isPreviewAttachedInRecording = true;
                    } else {
                        isRecordingPaused = false;
                        isRecordingActive = false;
                    }
                    // The preview-only broadcast can arrive while the shared
                    // wake/iris sequence is still playing. Do not force the
                    // TextureView visible or hide the avatar in that window.
                    if (isPreviewOnlyActive && textureView != null
                            && !isPreviewOpenAnimating && !fullscreenAvatarWakingUp) {
                        textureView.setAlpha(1f);
                        if (flFullscreenPreviewAvatar != null) {
                            flFullscreenPreviewAvatar.setVisibility(View.INVISIBLE);
                        }
                    }
                } catch (Exception ignored) {
                }
            } else if (Constants.BROADCAST_ON_PREVIEW_ONLY_STARTED.equals(action)) {
                isPreviewOnlyActive = true;
                if (previewSurface != null && previewSurface.isValid() && textureView != null) {
                    sendSurfaceToService(previewSurface, textureView.getWidth(), textureView.getHeight());
                    scheduleSurfaceResendBurst();
                }
                if (textureView != null
                        && !isPreviewOpenAnimating && !fullscreenAvatarWakingUp) {
                    textureView.setAlpha(1f);
                    if (flFullscreenPreviewAvatar != null) {
                        flFullscreenPreviewAvatar.setVisibility(View.INVISIBLE);
                    }
                }
            } else if (Constants.BROADCAST_ON_PREVIEW_ONLY_STOPPED.equals(action)) {
                isPreviewOnlyActive = false;
            }

            if (isRecordingActive) recordingRequestPending = false;
            updateRecordingUi();
            updatePreviewHintVisibility();
        }
    };

    // ── Lifecycle ────────────────────────────────────────────────────────────

    private void enforceTabLock() {
        if (tabLockPromptShowing) return;
        if (!TabLock.isLocked(this, TabLock.TAB_HOME)) return;
        tabLockPromptShowing = true;
        TabLock.unlockDialog(this,
                () -> {
                    tabLockPromptShowing = false;
                    TabLock.markUnlocked(this, TabLock.TAB_HOME);
                },
                () -> {
                    tabLockPromptShowing = false;
                    finish();
                }).show();
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        com.fadcam.theme.FadCamThemeRegistry.apply(this);
        super.onCreate(savedInstanceState);
        com.fadcam.ui.utils.ImmersiveDialogs.install(this);
        WindowCompat.enableEdgeToEdge(getWindow());
        setContentView(R.layout.activity_fullscreen_preview);

        prefs = SharedPreferencesManager.getInstance(this);
        cameraManager = (CameraManager) getSystemService(CAMERA_SERVICE);
        immersiveMode = savedInstanceState != null
                && savedInstanceState.getBoolean(STATE_IMMERSIVE, false);

        bindViews();
        enterSystemImmersiveMode();
        setupTextureView();
        setupTopControls();
        setupDockControls();
        setupGestureHandling();
        setupOverlayHeaderBands();
        setupSystemInsets();
        setupBackPressedHandler();
        registerResultListeners();
        currentEvIndex = prefs.getSavedExposureCompensation();
        evStep = prefs.getExposureCompensationStep();
        aeLocked = prefs.isAeLockedSaved();
        afMode = prefs.getSavedAfMode();
        restoreRecordingTimeline();
        applyFullscreenAvatarState(false, false);
        updatePreviewHintVisibility();
        updateRecordingUi();
        applyResponsiveLayout();
        registerTorchReceiver();
        registerRecordingStateReceiver();
        requestRecordingStateSync();
        scheduleZoomUiSync(false);
        if (immersiveMode) {
            applyImmersiveChrome();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        enforceTabLock();
        enterSystemImmersiveMode();
        isTorchOn = prefs.sharedPreferences.getBoolean(Constants.PREF_TORCH_STATE, false);
        updateTorchUi();
        currentEvIndex = prefs.getSavedExposureCompensation();
        evStep = prefs.getExposureCompensationStep();
        aeLocked = prefs.isAeLockedSaved();
        afMode = prefs.getSavedAfMode();
        syncZoomUiStateFromPrefs(false);
        updatePreviewHintVisibility();
        requestRecordingStateSync();
        restoreRecordingTimeline();
        refreshCapabilities();
        updateRecordingUi();
        syncPreviewWithPreference();
        if (previewSurface != null && textureView != null && textureView.isAvailable()) {
            sendSurfaceToService(previewSurface, textureView.getWidth(), textureView.getHeight());
            scheduleSurfaceResendBurst();
        }
        if (immersiveMode) applyImmersiveChrome();
    }

    @Override
    protected void onPause() {
        super.onPause();
        cancelTransientUiWork();
        fullscreenPreviewSurfaceWasShowing = false;
        isPreviewCloseAnimating = false;
        previewWakeAnimationReady = false;
        previewWakeAnimationStarted = false;
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        cancelTransientUiWork();
        if (avatarController != null) avatarController.stop();
        stopFullscreenBlinkLoop();
        stopFullscreenBreathing();
        stopFullscreenFloatingZAnims();
        if (fullscreenAmbianceTwinkleAnim != null) fullscreenAmbianceTwinkleAnim.cancel();
        if (fullscreenIrisAnimator != null) fullscreenIrisAnimator.cancel();
        if (gestureController != null) gestureController.reset();
        unregisterTorchReceiver();
        unregisterRecordingStateReceiver();
        if (previewSurface != null) {
            previewSurface.release();
            previewSurface = null;
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        // A transient system-bar reveal must not leave the bars pinned over the preview.
        if (hasFocus) enterSystemImmersiveMode();
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        applyResponsiveLayout();
        updateCameraInfoPill();
        ViewCompat.requestApplyInsets(rootLayout);
        refreshCapabilities();
        scheduleZoomUiSync(false);
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(STATE_IMMERSIVE, immersiveMode);
    }

    private void cancelTransientUiWork() {
        uiHandler.removeCallbacksAndMessages(null);
        recordingTickRunnable = null;
        immersiveHintRunnable = null;
        immersiveExitRunnable = null;
        if (btnShutter != null) btnShutter.setEnabled(true);
    }

    private void setupBackPressedHandler() {
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (overlayFragmentContainer != null
                        && overlayFragmentContainer.getVisibility() == View.VISIBLE) {
                    getSupportFragmentManager().popBackStackImmediate();
                    if (getSupportFragmentManager().getBackStackEntryCount() == 0) {
                        overlayFragmentContainer.setVisibility(View.GONE);
                    }
                    return;
                }
                if (immersiveMode) {
                    setImmersiveMode(false);
                    return;
                }
                setEnabled(false);
                getOnBackPressedDispatcher().onBackPressed();
            }
        });
    }

    // ── View binding ─────────────────────────────────────────────────────────

    private void bindViews() {
        rootLayout = findViewById(R.id.fullscreenRoot);
        textureView = findViewById(R.id.fullscreenTextureView);
        previewGestureLayer = findViewById(R.id.previewGestureLayer);

        topControls = findViewById(R.id.topControls);
        fullscreenDock = findViewById(R.id.fullscreenDock);
        topScrim = findViewById(R.id.topScrim);
        bottomScrim = findViewById(R.id.bottomScrim);
        cameraInfoPill = findViewById(R.id.cameraInfoPill);
        cameraInfoDot = findViewById(R.id.cameraInfoDot);
        textCameraInfo = findViewById(R.id.textCameraInfo);
        btnImmersiveExit = findViewById(R.id.btnImmersiveExit);
        textImmersiveHint = findViewById(R.id.textImmersiveHint);
        overlayFragmentContainer = findViewById(R.id.overlay_fragment_container);

        zoomRuler = findViewById(R.id.zoomRuler);

        cameraTools = findViewById(R.id.cameraTools);
        toolTorch = findViewById(R.id.toolTorch);
        toolFocus = findViewById(R.id.toolFocus);
        toolExposure = findViewById(R.id.toolExposure);
        toolAudio = findViewById(R.id.toolAudio);
        toolMirror = findViewById(R.id.toolMirror);
        ivToolTorch = findViewById(R.id.ivToolTorch);
        ivToolFocus = findViewById(R.id.ivToolFocus);
        ivToolExposure = findViewById(R.id.ivToolExposure);
        ivToolAudio = findViewById(R.id.ivToolAudio);
        ivToolMirror = findViewById(R.id.ivToolMirror);
        tvToolTorch = findViewById(R.id.tvToolTorch);
        tvToolFocus = findViewById(R.id.tvToolFocus);
        tvToolExposure = findViewById(R.id.tvToolExposure);
        tvToolAudio = findViewById(R.id.tvToolAudio);
        tvToolMirror = findViewById(R.id.tvToolMirror);
        btnFadShot = findViewById(R.id.btnFadShot);
        ivFadShot = findViewById(R.id.ivFadShot);
        tvFadShot = findViewById(R.id.tvFadShot);
        btnCameraSwitch = findViewById(R.id.btnCameraSwitch);
        ivCameraSwitch = findViewById(R.id.ivCameraSwitch);
        tvCameraSwitch = findViewById(R.id.tvCameraSwitch);
        btnShutter = findViewById(R.id.btnShutter);
        shutterInner = findViewById(R.id.shutterInner);
        btnPauseAction = findViewById(R.id.btnPauseAction);
        ivPauseIcon = findViewById(R.id.ivPauseIcon);
        actionsRow = findViewById(R.id.actionsRow);
        evControlRow = findViewById(R.id.evControlRow);
        evSlider = findViewById(R.id.evSlider);
        btnAeLock = findViewById(R.id.btnAeLock);
        ivAeLock = findViewById(R.id.ivAeLock);

        textFullscreenPreviewHint = findViewById(R.id.textFullscreenPreviewHint);
        flFullscreenPreviewAvatar = findViewById(R.id.fl_fullscreen_preview_avatar);
        ivFullscreenSleepAmbiance = findViewById(R.id.iv_fullscreen_sleep_ambiance);
        ivFullscreenWakeSun = findViewById(R.id.iv_fullscreen_wake_sun);
        ivFullscreenPreviewAvatar = findViewById(R.id.iv_fullscreen_preview_avatar);
        ivFullscreenPreviewEyeOverlay = findViewById(R.id.iv_fullscreen_preview_eye_overlay);
        zzzFullscreenBadgeGroup = findViewById(R.id.zzz_fullscreen_badge_group);
        tvFullscreenZzz1 = findViewById(R.id.tv_fullscreen_zzz_1);
        tvFullscreenZzz2 = findViewById(R.id.tv_fullscreen_zzz_2);
        tvFullscreenZzz3 = findViewById(R.id.tv_fullscreen_zzz_3);
        avatarController = new PreviewAvatarController(
                ivFullscreenPreviewAvatar,
                ivFullscreenSleepAmbiance,
                ivFullscreenWakeSun,
                zzzFullscreenBadgeGroup,
                tvFullscreenZzz1, tvFullscreenZzz2, tvFullscreenZzz3,
                this::resolveFullscreenDrawable);
    }

    private void setupTopControls() {
        View back = findViewById(R.id.btnExitFullscreen);
        if (back != null) back.setOnClickListener(v -> finish());
        View immersive = findViewById(R.id.btnImmersive);
        if (immersive != null) immersive.setOnClickListener(v -> setImmersiveMode(true));
        btnImmersiveExit.setOnClickListener(v -> setImmersiveMode(false));
        // Same destination as tapping the camera widget on Home.
        cameraInfoPill.setOnClickListener(v -> {
            try {
                if (com.fadcam.Utils.hapticsAllowedForUi(this)) {
                    v.performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK);
                }
            } catch (Exception ignored) {
            }
            OverlayNavUtil.show(this,
                    new VideoSettingsFragment(), "VideoSettingsFragment");
        });
        // Consume taps on the bar's own surface so they never reach the focus layer.
        topControls.setClickable(true);
        topControls.setOnClickListener(v -> { });
    }

    private void setupDockControls() {
        fullscreenDock.setClickable(true);
        fullscreenDock.setOnClickListener(v -> { });
        toolTorch.setOnClickListener(v -> {
            hideEvControl();
            toggleTorch();
        });
        toolFocus.setOnClickListener(v -> {
            hideEvControl();
            showFocusSheet();
        });
        toolExposure.setOnClickListener(v -> toggleEvControl());
        toolAudio.setOnClickListener(v -> {
            hideEvControl();
            toggleAudioMute();
        });
        toolMirror.setOnClickListener(v -> {
            hideEvControl();
            toggleFrontMirror();
        });
        zoomRuler.setListener(new com.fadcam.ui.widgets.ZoomRulerView.Listener() {
            @Override
            public void onZoomChanged(float zoom, boolean fromUser) {
                applyZoomValue(zoom, !fromUser);
            }

            @Override
            public void onZoomSettled(float zoom) {
                applyZoomValue(zoom, true);
            }
        });
        if (evSlider != null) {
            evSlider.setListener(new EvSliderView.Listener() {
                @Override
                public void onEvChanged(int index, boolean fromUser) {
                    applyEvIndex(index, false);
                }

                @Override
                public void onEvSettled(int index) {
                    applyEvIndex(index, true);
                }
            });
        }
        if (btnAeLock != null) {
            btnAeLock.setOnClickListener(v -> toggleAeLock());
        }
        btnFadShot.setOnClickListener(v -> captureFadShot());
        btnCameraSwitch.setOnClickListener(v -> switchCamera());
        btnShutter.setOnClickListener(v -> {
            if (isRecordingActive || isRecordingPaused) {
                stopRecordingFromFullscreen();
            } else {
                startRecordingFromFullscreen();
            }
        });
        btnPauseAction.setOnClickListener(v -> togglePauseResumeRecording());
        applyShutterControl();
    }

    private void setupGestureHandling() {
        gestureController = new FullscreenGestureController(previewGestureLayer, this);
    }

    // ── Responsive layout ────────────────────────────────────────────────────

    /**
     * The settings screens normally live inside MainActivity's overlay container,
     * which receives the status-bar band from MainActivity.applyBandToCurrentFragment().
     * Fullscreen hosts the exact same fragment in its own container, so it must run
     * the same HeaderInset + HeaderContentMask contract or the header starts under
     * the status bar and loses the Settings rounded-top treatment.
     */
    private void setupOverlayHeaderBands() {
        getSupportFragmentManager().registerFragmentLifecycleCallbacks(
                new androidx.fragment.app.FragmentManager.FragmentLifecycleCallbacks() {
                    @Override
                    public void onFragmentViewCreated(
                            @NonNull androidx.fragment.app.FragmentManager fm,
                            @NonNull androidx.fragment.app.Fragment f,
                            @NonNull View v,
                            @Nullable Bundle savedInstanceState) {
                        if (overlayFragmentContainer != null
                                && v.getParent() == overlayFragmentContainer) {
                            v.post(() -> applyOverlayBand(v));
                        }
                    }
                }, true);
    }

    private void applyOverlayBandToTopFragment() {
        if (overlayFragmentContainer == null
                || overlayFragmentContainer.getVisibility() != View.VISIBLE) return;
        androidx.fragment.app.Fragment f = getSupportFragmentManager()
                .findFragmentById(R.id.overlay_fragment_container);
        if (f != null && f.getView() != null) applyOverlayBand(f.getView());
    }

    private void applyOverlayBand(View root) {
        if (root == null) return;
        View header = root.findViewById(R.id.header_bar);
        if (header == null) header = root.findViewById(R.id.fixed_header);
        int band = Math.max(insetTop, getPlatformStatusBarHeight());
        if (header != null) {
            HeaderInset.applyBand(header, band);
            HeaderContentMask.install(root, header);
            return;
        }
        View scroll = root.findViewById(R.id.screen_scroll);
        if (scroll != null) {
            HeaderInset.applyScrollBand(scroll, band);
            return;
        }
        HeaderInset.applyBand(root, band);
    }

    private void setupSystemInsets() {
        if (rootLayout == null) return;
        ViewCompat.setOnApplyWindowInsetsListener(rootLayout, (v, insets) -> {
            androidx.core.graphics.Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            androidx.core.graphics.Insets cutout = insets.getInsets(
                    WindowInsetsCompat.Type.displayCutout());
            insetTop = Math.max(getPlatformStatusBarHeight(), Math.max(bars.top, cutout.top));
            insetBottom = Math.max(bars.bottom, cutout.bottom);
            insetLeft = Math.max(bars.left, cutout.left);
            insetRight = Math.max(bars.right, cutout.right);
            applyResponsiveLayout();
            applyOverlayBandToTopFragment();
            return insets;
        });
        ViewCompat.requestApplyInsets(rootLayout);
    }

    private void applyResponsiveLayout() {
        if (rootLayout == null) return;
        boolean landscape = getResources().getConfiguration().orientation
                == Configuration.ORIENTATION_LANDSCAPE;
        boolean compact = getResources().getConfiguration().screenHeightDp < 360;
        boolean narrow = getResources().getConfiguration().screenWidthDp < 320;

        if (topControls != null) {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) topControls.getLayoutParams();
            lp.topMargin = insetTop + dp(landscape ? 6 : 10);
            topControls.setPadding(insetLeft, 0, insetRight, 0);
            topControls.setLayoutParams(lp);
        }
        if (btnImmersiveExit != null) {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) btnImmersiveExit.getLayoutParams();
            lp.topMargin = insetTop + dp(8);
            lp.setMarginEnd(insetRight + dp(12));
            btnImmersiveExit.setLayoutParams(lp);
        }
        if (textImmersiveHint != null) {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) textImmersiveHint.getLayoutParams();
            lp.bottomMargin = insetBottom + dp(landscape ? 24 : 96);
            textImmersiveHint.setLayoutParams(lp);
        }
        if (textFullscreenPreviewHint != null) {
            FrameLayout.LayoutParams lp =
                    (FrameLayout.LayoutParams) textFullscreenPreviewHint.getLayoutParams();
            lp.topMargin = dp(landscape ? 56 : 160);
            textFullscreenPreviewHint.setLayoutParams(lp);
        }

        if (fullscreenDock == null) return;

        if (topScrim != null) {
            topScrim.getLayoutParams().height = dp(landscape ? 110 : 140);
            topScrim.requestLayout();
        }
        if (bottomScrim != null) {
            bottomScrim.getLayoutParams().height = dp(landscape ? 300 : 380);
            bottomScrim.requestLayout();
        }

        // One professional overlay in both orientations: the same centered
        // controls on the bottom gradient. No rail, no boxed dock.
        FrameLayout.LayoutParams dockLp = (FrameLayout.LayoutParams) fullscreenDock.getLayoutParams();
        dockLp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        dockLp.width = ViewGroup.LayoutParams.MATCH_PARENT;
        dockLp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
        dockLp.topMargin = 0;
        dockLp.bottomMargin = insetBottom + dp(landscape ? 4 : 8);
        dockLp.setMarginStart(insetLeft + dp(16));
        dockLp.setMarginEnd(insetRight + dp(16));
        // The top inset is a deliberate touch guard: a near-miss above the zoom
        // row is consumed by the clickable dock instead of starting a preview
        // long-press behind the controls.
        fullscreenDock.setPadding(0, dp(6), 0, 0);
        fullscreenDock.setLayoutParams(dockLp);

        setControlSizes(landscape, compact, narrow);
        if (evControlVisible) updateEvRowHeight(evRowHeightPx());
    }

    private void setControlSizes(boolean landscape, boolean compact, boolean narrow) {
        int toolWidth = landscape ? 52 : (narrow ? 52 : 56);
        int toolHeight = landscape ? 50 : (narrow ? 52 : 54);
        cameraTools.getLayoutParams().height = dp(toolHeight);
        cameraTools.requestLayout();
        for (int i = 0; i < cameraTools.getChildCount(); i++) {
            View child = cameraTools.getChildAt(i);
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) child.getLayoutParams();
            lp.width = dp(toolWidth);
            lp.height = dp(toolHeight);
            child.setLayoutParams(lp);
            child.setPadding(0, 0, 0, 0);
        }

        zoomRuler.getLayoutParams().height = dp(landscape ? 70 : 84);
        zoomRuler.requestLayout();
        if (evSlider != null) {
            evSlider.getLayoutParams().height = dp(landscape ? 40 : 48);
            evSlider.requestLayout();
        }

        int pauseSize = landscape ? 36 : 40;
        FrameLayout.LayoutParams pauseBtnLp =
                (FrameLayout.LayoutParams) btnPauseAction.getLayoutParams();
        pauseBtnLp.width = dp(pauseSize);
        pauseBtnLp.height = dp(pauseSize);
        pauseBtnLp.gravity = Gravity.CENTER;
        btnPauseAction.setLayoutParams(pauseBtnLp);
        ivPauseIcon.setTextSize(TypedValue.COMPLEX_UNIT_SP, landscape ? 18 : 20);

        LinearLayout.LayoutParams actionsLp =
                (LinearLayout.LayoutParams) actionsRow.getLayoutParams();
        actionsLp.height = dp(landscape ? 66 : 76);
        actionsRow.setLayoutParams(actionsLp);

        int sideW = landscape ? 50 : 56;
        int sideH = landscape ? 60 : 70;
        FrameLayout.LayoutParams switchLp =
                (FrameLayout.LayoutParams) btnCameraSwitch.getLayoutParams();
        switchLp.width = dp(sideW);
        switchLp.height = dp(sideH);
        switchLp.setMarginStart(dp(8));
        switchLp.setMarginEnd(0);
        btnCameraSwitch.setLayoutParams(switchLp);

        FrameLayout.LayoutParams fadLp = (FrameLayout.LayoutParams) btnFadShot.getLayoutParams();
        fadLp.width = dp(sideW);
        fadLp.height = dp(sideH);
        fadLp.setMarginStart(0);
        fadLp.setMarginEnd(dp(8));
        btnFadShot.setLayoutParams(fadLp);

        int shutter = landscape ? 56 : (narrow ? 58 : 64);
        FrameLayout.LayoutParams shutterLp =
                (FrameLayout.LayoutParams) btnShutter.getLayoutParams();
        shutterLp.width = dp(shutter);
        shutterLp.height = dp(shutter);
        shutterLp.gravity = Gravity.CENTER;
        btnShutter.setLayoutParams(shutterLp);
        if (shutterInner != null) {
            int inner = Math.round(shutter * 0.78f);
            shutterInner.getLayoutParams().width = dp(inner);
            shutterInner.getLayoutParams().height = dp(inner);
            shutterInner.requestLayout();
        }

        // Pause is a sibling drawn to the left of a pinned shutter. It must never
        // participate in the shutter's centring, so Start/Stop can't move when the
        // pause control appears.
        btnPauseAction.setTranslationX(
                -dp((shutter + pauseSize) / 2 + 8));
    }

    // ── Insets / system bars ─────────────────────────────────────────────────

    private int getPlatformStatusBarHeight() {
        if (platformStatusBarHeightPx < 0) {
            int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
            platformStatusBarHeightPx = id > 0 ? getResources().getDimensionPixelSize(id) : 0;
        }
        return platformStatusBarHeightPx;
    }

    private void enterSystemImmersiveMode() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WindowInsetsController wic = getWindow().getInsetsController();
            if (wic != null) {
                wic.hide(WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars());
                wic.setSystemBarsBehavior(
                        WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } else {
            com.fadcam.util.SystemBarUtil.hideSystemBars(getWindow().getDecorView());
        }
    }

    // ── Immersive UI (independent from tap-to-focus) ────────────────────────

    private void setImmersiveMode(boolean enter) {
        if (immersiveMode == enter) return;
        immersiveMode = enter;
        if (enter) {
            hideImmersiveExit(false);
            animateChrome(false);
            showImmersiveHint();
            stopRecordingTicker();
        } else {
            cancelImmersiveHint();
            hideImmersiveExit(true);
            textImmersiveHint.setVisibility(View.GONE);
            animateChrome(true);
            if (isRecordingActive || isRecordingPaused) startRecordingTicker();
        }
    }

    /** Immediate state application for activity restore/resume, not a transition. */
    private void applyImmersiveChrome() {
        if (topControls == null || fullscreenDock == null) return;
        topControls.animate().cancel();
        fullscreenDock.animate().cancel();
        topControls.setVisibility(immersiveMode ? View.GONE : View.VISIBLE);
        fullscreenDock.setVisibility(immersiveMode ? View.GONE : View.VISIBLE);
        topControls.setAlpha(immersiveMode ? 0f : 1f);
        fullscreenDock.setAlpha(immersiveMode ? 0f : 1f);
        topControls.setTranslationY(immersiveMode ? -dp(8) : 0f);
        fullscreenDock.setTranslationY(immersiveMode ? dp(14) : 0f);
        if (topScrim != null) {
            topScrim.setVisibility(immersiveMode ? View.GONE : View.VISIBLE);
            topScrim.setAlpha(immersiveMode ? 0f : 1f);
        }
        if (bottomScrim != null) {
            bottomScrim.setVisibility(immersiveMode ? View.GONE : View.VISIBLE);
            bottomScrim.setAlpha(immersiveMode ? 0f : 1f);
        }
        textImmersiveHint.setVisibility(View.GONE);
        hideImmersiveExit(false);
        if (immersiveMode) stopRecordingTicker();
        else if (isRecordingActive || isRecordingPaused) startRecordingTicker();
    }

    private void animateChrome(boolean show) {
        if (show) {
            topControls.setVisibility(View.VISIBLE);
            fullscreenDock.setVisibility(View.VISIBLE);
            topControls.setAlpha(0f);
            fullscreenDock.setAlpha(0f);
            topControls.setTranslationY(-dp(8));
            fullscreenDock.setTranslationY(dp(14));
            topScrim.setVisibility(View.VISIBLE);
            bottomScrim.setVisibility(View.VISIBLE);
            topScrim.setAlpha(0f);
            bottomScrim.setAlpha(0f);
        }
        topScrim.animate()
                .alpha(show ? 1f : 0f)
                .setDuration(animDuration())
                .withEndAction(() -> {
                    if (!show && immersiveMode) topScrim.setVisibility(View.GONE);
                }).start();
        bottomScrim.animate()
                .alpha(show ? 1f : 0f)
                .setDuration(animDuration())
                .withEndAction(() -> {
                    if (!show && immersiveMode) bottomScrim.setVisibility(View.GONE);
                }).start();
        topControls.animate()
                .alpha(show ? 1f : 0f)
                .translationY(show ? 0f : -dp(8))
                .setDuration(animDuration())
                .setInterpolator(new AccelerateDecelerateInterpolator())
                .withEndAction(() -> {
                    if (!show && immersiveMode) topControls.setVisibility(View.GONE);
                }).start();
        fullscreenDock.animate()
                .alpha(show ? 1f : 0f)
                .translationY(show ? 0f : dp(14))
                .setDuration(animDuration())
                .setInterpolator(new AccelerateDecelerateInterpolator())
                .withEndAction(() -> {
                    if (!show && immersiveMode) fullscreenDock.setVisibility(View.GONE);
                }).start();
    }

    private void showImmersiveHint() {
        cancelImmersiveHint();
        textImmersiveHint.setVisibility(View.VISIBLE);
        textImmersiveHint.setAlpha(0f);
        textImmersiveHint.animate().alpha(1f).setDuration(animDuration()).start();
        immersiveHintRunnable = this::hideImmersiveHintAnimated;
        uiHandler.postDelayed(immersiveHintRunnable, IMMERSIVE_HINT_MS);
    }

    private void hideImmersiveHintAnimated() {
        if (textImmersiveHint == null || textImmersiveHint.getVisibility() != View.VISIBLE) return;
        textImmersiveHint.animate().alpha(0f).setDuration(animDuration())
                .withEndAction(() -> textImmersiveHint.setVisibility(View.GONE)).start();
    }

    private void cancelImmersiveHint() {
        if (immersiveHintRunnable != null) {
            uiHandler.removeCallbacks(immersiveHintRunnable);
            immersiveHintRunnable = null;
        }
        if (textImmersiveHint != null) textImmersiveHint.animate().cancel();
    }

    private void revealImmersiveExit() {
        if (!immersiveMode) return;
        if (!immersiveExitVisible) {
            immersiveExitVisible = true;
            btnImmersiveExit.bringToFront();
            btnImmersiveExit.setVisibility(View.VISIBLE);
            btnImmersiveExit.setAlpha(0f);
            btnImmersiveExit.animate().alpha(1f).setDuration(animDuration()).start();
        }
        scheduleImmersiveExitHide();
    }

    private void scheduleImmersiveExitHide() {
        if (immersiveExitRunnable != null) uiHandler.removeCallbacks(immersiveExitRunnable);
        immersiveExitRunnable = () -> {
            if (immersiveMode && immersiveExitVisible) hideImmersiveExit(true);
        };
        uiHandler.postDelayed(immersiveExitRunnable, IMMERSIVE_EXIT_TIMEOUT_MS);
    }

    private void hideImmersiveExit(boolean animate) {
        if (immersiveExitRunnable != null) {
            uiHandler.removeCallbacks(immersiveExitRunnable);
            immersiveExitRunnable = null;
        }
        immersiveExitVisible = false;
        if (btnImmersiveExit == null) return;
        if (animate && btnImmersiveExit.getVisibility() == View.VISIBLE) {
            btnImmersiveExit.animate().alpha(0f).setDuration(animDuration())
                    .withEndAction(() -> btnImmersiveExit.setVisibility(View.GONE)).start();
        } else {
            btnImmersiveExit.animate().cancel();
            btnImmersiveExit.setVisibility(View.GONE);
            btnImmersiveExit.setAlpha(1f);
        }
    }

    // ── Gestures ─────────────────────────────────────────────────────────────

    @Override
    public void onTap(float x, float y) {
        if (immersiveMode) {
            revealImmersiveExit();
        }
        performTapToFocus(x, y);
    }

    @Override
    public void onLongPress() {
        handlePreviewLongPress();
    }

    @Override
    public void onScale(float scaleFactor) {
        applyPinchZoom(scaleFactor);
    }

    @Override
    public void onPan(float dx, float dy) {
        if (previewUiScale <= 1.001f) return;
        previewUiPanX += dx;
        previewUiPanY += dy;
        applyPreviewTransform();
    }

    @Override
    public boolean isPanEnabled() {
        return previewUiScale > 1.001f;
    }

    private void performTapToFocus(float x, float y) {
        if (!(isRecordingActive || isPreviewOnlyActive)) return;
        if (previewGestureLayer == null) return;
        PreviewGeometry.Tap tap = PreviewGeometry.mapTap(this, x, y,
                previewGestureLayer.getWidth(), previewGestureLayer.getHeight());
        if (tap == null) return;
        try {
            Intent intent = RecordingControlIntents.tapToFocus(this, tap.nx, tap.ny);
            intent.setClass(this, getTargetServiceClass());
            startService(intent);
            showFocusIndicator(x, y);
        } catch (Exception e) {
            FLog.w(TAG, "Tap-to-focus failed: " + e.getMessage());
        }
    }

    private void handlePreviewLongPress() {
        // Long-press is the only wake/sleep gesture, even while the preview is
        // digitally zoomed. Panning still wins because any movement cancels the
        // long-press timer inside FullscreenGestureController.
        if (textureView != null && com.fadcam.Utils.hapticsAllowedForUi(textureView.getContext())) {
            textureView.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
        }

        if (isRecordingActive || isRecordingPaused) {
            // Derive "is it showing?" from what the user can actually see. The
            // service can report recording as active before its first frame, and
            // the old boolean then made the first long-press a no-op detach.
            boolean previewVisible = textureView != null
                    && textureView.getAlpha() > 0.35f
                    && !fullscreenAvatarWakingUp
                    && !isPreviewOpenAnimating;
            isPreviewAttachedInRecording = !previewVisible;
            if (isPreviewAttachedInRecording) {
                if (textureView != null && textureView.isAvailable()) {
                    SurfaceTexture st = textureView.getSurfaceTexture();
                    if (st != null && (previewSurface == null || !previewSurface.isValid())) {
                        previewSurface = new Surface(st);
                    }
                }
                // Freeze the TextureView and start the avatar wake before handing
                // the surface back, otherwise an early frame can flash before the
                // avatar animation becomes visible.
                startPreviewWakeAnimation();
                if (previewSurface != null && previewSurface.isValid()) {
                    sendSurfaceToService(previewSurface,
                            textureView != null ? textureView.getWidth() : -1,
                            textureView != null ? textureView.getHeight() : -1);
                }
            } else {
                // Release the preview surface so the service can fall back to its
                // dummy surface while the recording keeps running.
                sendSurfaceToService(null, 0, 0);
                updatePreviewHintVisibility();
            }
            return;
        }

        Intent intent = new Intent(this, RecordingService.class);
        if (isPreviewOnlyActive) {
            prefs.setPreviewEnabled(false);
            intent.setAction(Constants.INTENT_ACTION_STOP_PREVIEW_ONLY);
            ServiceStartPolicy.startRecordingAction(this, intent);
        } else {
            prefs.setPreviewEnabled(true);
            if (prefs.getCameraSelection() != CameraType.BACK
                    && prefs.getCameraSelection() != CameraType.FRONT) {
                Toast.makeText(this, R.string.preview_dual_not_supported, Toast.LENGTH_SHORT).show();
                return;
            }
            intent.setAction(Constants.INTENT_ACTION_START_PREVIEW_ONLY);
            if ((previewSurface == null || !previewSurface.isValid())
                    && textureView != null && textureView.isAvailable()) {
                SurfaceTexture st = textureView.getSurfaceTexture();
                if (st != null) previewSurface = new Surface(st);
            }
            if (previewSurface != null && previewSurface.isValid()) {
                intent.putExtra("SURFACE", previewSurface);
                intent.putExtra("SURFACE_WIDTH", textureView != null ? textureView.getWidth() : -1);
                intent.putExtra("SURFACE_HEIGHT", textureView != null ? textureView.getHeight() : -1);
            }
            startPreviewWakeAnimation();
            ServiceStartPolicy.startRecordingAction(this, intent);
        }
    }

    // ── Recording actions ────────────────────────────────────────────────────

    private void startRecordingFromFullscreen() {
        if (recordingRequestPending) return;
        if (!RecordingPermissions.has(this)) {
            RecordingPermissions.showDialog(this);
            return;
        }
        CameraType selected = prefs.getCameraSelection();
        boolean dual = selected != null && selected.isDual();
        Intent intent = new Intent(this, dual
                ? DualCameraRecordingService.class : RecordingService.class);
        intent.setAction(dual
                ? Constants.INTENT_ACTION_START_DUAL_RECORDING
                : Constants.INTENT_ACTION_START_RECORDING);
        if (!dual) {
            intent.putExtra(Constants.INTENT_EXTRA_INITIAL_TORCH_STATE, isTorchOn);
            if (previewSurface != null && previewSurface.isValid()) {
                intent.putExtra("SURFACE", previewSurface);
                intent.putExtra("SURFACE_WIDTH", textureView != null ? textureView.getWidth() : -1);
                intent.putExtra("SURFACE_HEIGHT", textureView != null ? textureView.getHeight() : -1);
            }
        }
        recordingRequestPending = true;
        btnShutter.setEnabled(false);
        uiHandler.postDelayed(() -> {
            recordingRequestPending = false;
            if (btnShutter != null) btnShutter.setEnabled(true);
        }, 2500L);
        ServiceStartPolicy.startRecordingAction(this, intent);
    }

    private void togglePauseResumeRecording() {
        if (!isRecordingActive) return;
        Intent intent = new Intent(this, getTargetServiceClass());
        if (isDualRecordingRunning()) {
            intent.setAction(isRecordingPaused
                    ? Constants.INTENT_ACTION_RESUME_DUAL_RECORDING
                    : Constants.INTENT_ACTION_PAUSE_DUAL_RECORDING);
            startService(intent);
            if (!isRecordingPaused) scheduleSurfaceResendBurst();
        } else {
            intent.setAction(isRecordingPaused
                    ? Constants.INTENT_ACTION_RESUME_RECORDING
                    : Constants.INTENT_ACTION_PAUSE_RECORDING);
            if (isRecordingPaused && textureView != null && textureView.isAvailable()) {
                SurfaceTexture st = textureView.getSurfaceTexture();
                if (st != null) {
                    intent.putExtra("SURFACE", new Surface(st));
                    intent.putExtra("SURFACE_WIDTH", textureView.getWidth());
                    intent.putExtra("SURFACE_HEIGHT", textureView.getHeight());
                }
            }
            startService(intent);
            if (isRecordingPaused) scheduleSurfaceResendBurst();
        }
        btnPauseAction.setEnabled(false);
        uiHandler.postDelayed(() -> {
            if (btnPauseAction != null) btnPauseAction.setEnabled(true);
        }, 400L);
    }

    private void stopRecordingFromFullscreen() {
        btnShutter.setEnabled(false);
        uiHandler.postDelayed(() -> {
            if (btnShutter != null) btnShutter.setEnabled(true);
        }, 1500L);
        if (isDualRecordingRunning()) {
            Intent intent = new Intent(this, DualCameraRecordingService.class);
            intent.setAction(Constants.INTENT_ACTION_STOP_DUAL_RECORDING);
            startService(intent);
            return;
        }
        Intent stopIntent = new Intent(this, RecordingService.class);
        if (isRecordingActive || isRecordingPaused) {
            stopIntent.setAction(Constants.INTENT_ACTION_STOP_RECORDING);
        } else if (isPreviewOnlyActive) {
            prefs.setPreviewEnabled(false);
            stopIntent.setAction(Constants.INTENT_ACTION_STOP_PREVIEW_ONLY);
        } else {
            return;
        }
        ServiceStartPolicy.startRecordingAction(this, stopIntent);
    }

    private void updateRecordingUi() {
        if (btnShutter == null) return;
        boolean active = isRecordingActive || isRecordingPaused;
        btnShutter.setEnabled(!recordingRequestPending);
        setShutterRecording(active, true);
        btnShutter.setContentDescription(getString(
                active ? R.string.button_stop : R.string.button_start));

        btnPauseAction.setVisibility(active ? View.VISIBLE : View.GONE);
        if (active) {
            applyPauseControl();
            ivPauseIcon.setText(isRecordingPaused ? "play_arrow" : "pause");
            ivPauseIcon.setTextColor(FULLSCREEN_CONTROL_INK);
            ivPauseIcon.setTranslationX(isRecordingPaused ? -dp(4) : 0f);
            btnPauseAction.setContentDescription(getString(
                    isRecordingPaused ? R.string.button_resume : R.string.button_pause));
        }

        updateCameraInfoPill();
        updateFadShotState();
        updateFocusToolState();
        if (active && !immersiveMode) startRecordingTicker(); else stopRecordingTicker();
        if (rootLayout != null) rootLayout.postDelayed(this::enterSystemImmersiveMode, 80L);
    }

    private void updateCameraInfoPill() {
        if (textCameraInfo == null) return;
        if (isRecordingActive || isRecordingPaused) {
            cameraInfoDot.setVisibility(View.VISIBLE);
            cameraInfoDot.setTextColor(ContextCompat.getColor(this, isRecordingPaused
                    ? R.color.fad_action_pause : R.color.fad_action_stop));
            textCameraInfo.setText(recordingStatusLine());
            textCameraInfo.setTextColor(isRecordingPaused
                    ? ContextCompat.getColor(this, R.color.fad_action_pause)
                    : ContextCompat.getColor(this, R.color.fad_on_media));
            textCameraInfo.setContentDescription(recordingStatusLine());
        } else {
            cameraInfoDot.setVisibility(View.GONE);
            String info = buildCameraInfo();
            textCameraInfo.setText(info);
            textCameraInfo.setTextColor(ContextCompat.getColor(this, R.color.fad_on_media));
            textCameraInfo.setContentDescription(
                    getString(R.string.fullscreen_camera_details, info));
        }
        cameraInfoPill.setContentDescription(textCameraInfo.getContentDescription());
    }

    private String recordingStatusLine() {
        String state = getString(isRecordingPaused
                ? R.string.fullscreen_paused_badge : R.string.fullscreen_record_badge);
        return state + " " + formatElapsed(elapsedRecordingMs());
    }

    private void startRecordingTicker() {
        stopRecordingTicker();
        recordingTickRunnable = new Runnable() {
            @Override
            public void run() {
                updateCameraInfoPill();
                uiHandler.postDelayed(this, 1000L);
            }
        };
        uiHandler.post(recordingTickRunnable);
    }

    private void stopRecordingTicker() {
        if (recordingTickRunnable != null) {
            uiHandler.removeCallbacks(recordingTickRunnable);
            recordingTickRunnable = null;
        }
    }

    private long elapsedRecordingMs() {
        if (recordingStartTime <= 0L) {
            // The service persists the authoritative anchor before it broadcasts;
            // recover it if this process missed the extra during a slow start.
            restoreRecordingTimeline();
        }
        if (recordingStartTime <= 0L) return 0L;
        long anchor = (isRecordingPaused && recordingPauseStartedAt > 0L)
                ? recordingPauseStartedAt : SystemClock.elapsedRealtime();
        return Math.max(0L, anchor - recordingStartTime - recordingAccumulatedPausedDurationMs);
    }

    private String formatElapsed(long millis) {
        long totalSeconds = Math.max(0L, millis) / 1000L;
        long hours = totalSeconds / 3600L;
        long minutes = (totalSeconds % 3600L) / 60L;
        long seconds = totalSeconds % 60L;
        if (hours > 0L) {
            return String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds);
        }
        return String.format(Locale.US, "%02d:%02d", minutes, seconds);
    }

    private void applyRecordingTimelineFromIntent(@Nullable Intent intent) {
        if (intent == null) return;
        long start = intent.getLongExtra(Constants.INTENT_EXTRA_RECORDING_START_TIME, 0L);
        long pause = intent.getLongExtra(Constants.INTENT_EXTRA_RECORDING_PAUSE_STARTED_AT, 0L);
        long accumulated = intent.getLongExtra(
                Constants.INTENT_EXTRA_RECORDING_ACCUMULATED_PAUSED_DURATION, 0L);
        if (start > 0L) recordingStartTime = start;
        recordingPauseStartedAt = pause;
        recordingAccumulatedPausedDurationMs = Math.max(0L, accumulated);
        if (recordingStartTime <= 0L) restoreRecordingTimeline();
    }

    private void restoreRecordingTimeline() {
        android.content.SharedPreferences sp = prefs.sharedPreferences;
        long start = sp.getLong(Constants.PREF_RECORDING_START_TIME, 0L);
        if (start > 0L) recordingStartTime = start;
        recordingPauseStartedAt = sp.getLong(Constants.PREF_RECORDING_PAUSE_STARTED_AT, 0L);
        recordingAccumulatedPausedDurationMs = sp.getLong(
                Constants.PREF_RECORDING_ACCUMULATED_PAUSED_DURATION, 0L);
    }

    private void resetRecordingTimeline() {
        recordingStartTime = 0L;
        recordingPauseStartedAt = 0L;
        recordingAccumulatedPausedDurationMs = 0L;
    }

    /**
     * Neutral viewfinder shutter: a translucent dark disc inside a white ring.
     * Start and Stop share the same ring, so the control never changes shape or
     * position when recording starts; only the inner glyph changes.
     */
    private void applyShutterControl() {
        if (shutterControlStyled) return;
        shutterControlStyled = true;
        GradientDrawable ring = new GradientDrawable();
        ring.setShape(GradientDrawable.OVAL);
        ring.setColor(0x66121417);
        ring.setStroke(dp(3), 0xFFF2F2F2);
        btnShutter.setBackground(new android.graphics.drawable.RippleDrawable(
                ColorStateList.valueOf(0x33FFFFFF), ring, null));
        btnShutter.setElevation(dp(6));
    }

    /**
     * Idle is a filled off-white disc inside the outer ring (a camera field
     * button, not a media play glyph). Recording morphs the same disc into the
     * smaller red rounded square in place, then back again on stop.
     */
    private void setShutterRecording(boolean recording, boolean animate) {
        boolean changed = shutterRecordingState != recording;
        shutterRecordingState = recording;
        float target = recording ? 1f : 0f;
        if (!changed && shutterMorphAnimator != null && shutterMorphAnimator.isRunning()) {
            return;
        }
        if (shutterMorphAnimator != null) {
            shutterMorphAnimator.cancel();
            shutterMorphAnimator = null;
        }
        if (shutterInner == null) return;
        if (shutterInnerDrawable == null) {
            shutterInnerDrawable = new GradientDrawable();
            shutterInnerDrawable.setShape(GradientDrawable.RECTANGLE);
            shutterInner.setBackground(shutterInnerDrawable);
        }
        if (!shutterStateInitialized || !changed || !animate
                || (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                && !ValueAnimator.areAnimatorsEnabled())) {
            shutterStateInitialized = true;
            applyShutterMorph(target);
            return;
        }
        float start = recording ? 0f : 1f;
        shutterMorphAnimator = ValueAnimator.ofFloat(start, target);
        shutterMorphAnimator.setDuration(220L);
        shutterMorphAnimator.setInterpolator(recording
                ? new android.view.animation.DecelerateInterpolator(1.4f)
                : new android.view.animation.AccelerateDecelerateInterpolator());
        shutterMorphAnimator.addUpdateListener(animator ->
                applyShutterMorph((float) animator.getAnimatedValue()));
        shutterMorphAnimator.start();
    }

    private void applyShutterMorph(float t) {
        if (shutterInner == null || shutterInnerDrawable == null) return;
        t = Math.max(0f, Math.min(1f, t));
        int light = FULLSCREEN_CONTROL_LIGHT;
        int red = ContextCompat.getColor(this, R.color.fad_action_stop);
        int color = android.graphics.Color.rgb(
                Math.round(android.graphics.Color.red(light)
                        + (android.graphics.Color.red(red) - android.graphics.Color.red(light)) * t),
                Math.round(android.graphics.Color.green(light)
                        + (android.graphics.Color.green(red) - android.graphics.Color.green(light)) * t),
                Math.round(android.graphics.Color.blue(light)
                        + (android.graphics.Color.blue(red) - android.graphics.Color.blue(light)) * t));
        // 50 dp circle -> 28 dp rounded square after scaling. The unscaled
        // corner radius morphs from 25 dp (circle) to 12.5 dp, which becomes
        // 7 dp once the 0.56 scale is applied.
        shutterInnerDrawable.setShape(GradientDrawable.RECTANGLE);
        shutterInnerDrawable.setColor(color);
        float density = getResources().getDisplayMetrics().density;
        shutterInnerDrawable.setCornerRadius((25f - 12.5f * t) * density);
        float scale = 1f - 0.44f * t;
        shutterInner.setScaleX(scale);
        shutterInner.setScaleY(scale);
        shutterInner.invalidate();
    }

    /** Pause/Resume mirrors the zoom capsule's light selection surface. */
    private void applyPauseControl() {
        if (pauseControlStyled) return;
        pauseControlStyled = true;
        GradientDrawable disc = new GradientDrawable();
        disc.setShape(GradientDrawable.OVAL);
        disc.setColor(FULLSCREEN_CONTROL_LIGHT);
        btnPauseAction.setBackground(new android.graphics.drawable.RippleDrawable(
                ColorStateList.valueOf(0x33111214), disc, null));
        btnPauseAction.setElevation(dp(4));
    }

    private void updateFadShotState() {
        if (btnFadShot != null) {
            btnFadShot.setAlpha(1f);
            btnFadShot.setContentDescription(getString(R.string.shortcut_take_photo));
        }
    }

    // ── Camera info / capabilities ───────────────────────────────────────────

    private String buildCameraInfo() {
        CameraType type = prefs.getCameraSelection();
        CameraType timerType = (type == null || type.isDual()) ? CameraType.BACK : type;
        Size res = prefs.getCameraResolution();
        int fps = prefs.getSpecificVideoFrameRate(timerType);
        String resolution = resolutionLabel(res);
        String codec = prefs.getVideoCodec() == VideoCodec.HEVC ? "HEVC" : "AVC";
        String prefix = (type != null && type.isDual()) ? "DUAL · " : "";
        boolean narrow = getResources().getConfiguration().screenWidthDp < 370;
        String info = prefix + resolution + " · " + fps + " FPS";
        return narrow ? info : info + " · " + codec;
    }

    private String resolutionLabel(Size size) {
        if (size == null) return "HD";
        int longSide = Math.max(size.getWidth(), size.getHeight());
        int shortSide = Math.min(size.getWidth(), size.getHeight());
        int height = longSide >= 3840 ? 2160 : (longSide >= 2500 ? 1440
                : (longSide >= 1900 ? 1080 : (longSide >= 1200 ? 720 : shortSide)));
        if (longSide >= 3800) return "4K";
        if (longSide >= 2500) return "QHD";
        if (longSide >= 1900) return "FHD";
        if (longSide >= 1200) return "HD";
        return shortSide + "P";
    }

    private void refreshCapabilities() {
        CameraType cam = prefs.getCameraSelection();
        String id = getCameraIdForType(cam);
        cameraFrontAvailable = hasCameraFacing(CameraCharacteristics.LENS_FACING_FRONT);
        cameraBackAvailable = hasCameraFacing(CameraCharacteristics.LENS_FACING_BACK);
        boolean dual = cam != null && cam.isDual();
        boolean switchAvailable = dual || (cameraFrontAvailable && cameraBackAvailable);
        setToolAvailable(btnCameraSwitch, switchAvailable, getString(R.string.shortcut_camera_switch_long));

        cameraFlashAvailable = findFlashCameraId() != null;
        cameraAfAvailable = false;
        cameraEvAvailable = false;
        int[] afModes = null;
        try {
            if (id != null && cameraManager != null) {
                CameraCharacteristics chars = cameraManager.getCameraCharacteristics(id);
                afModes = chars.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES);
                cameraEvAvailable = chars.get(
                        CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE) != null;
            }
        } catch (Exception ignored) {
        }
        cameraAfAvailable = afModes != null && afModes.length > 0;
        setToolAvailable(toolTorch, cameraFlashAvailable, getString(R.string.torch_unavailable));
        setToolAvailable(toolFocus, cameraAfAvailable, getString(R.string.fullscreen_label_focus));
        setToolAvailable(toolExposure, cameraEvAvailable, getString(R.string.fullscreen_label_exposure));
        boolean audioEnabled = prefs.isRecordAudioEnabled();
        setToolAvailable(toolAudio, audioEnabled, getString(R.string.fullscreen_audio_unavailable));
        if (!cameraEvAvailable && evControlVisible) {
            hideEvControl();
        }
        boolean front = cam == CameraType.FRONT;
        toolMirror.setVisibility(front ? View.VISIBLE : View.GONE);

        CameraType zoomCam = resolveZoomControlCameraType(cam);
        float zoomMin = ZoomCapabilities.quickZoomMin(this, zoomCam);
        float zoomMax = ZoomCapabilities.maxZoom(this, zoomCam);
        if (zoomMax - zoomMin <= 0.01f) {
            // A fixed lens still gets a visible 1x preset instead of an empty row.
            zoomMin = Math.min(1.0f, zoomMin);
            zoomMax = zoomMin + 0.01f;
        }
        zoomRuler.setVisibility(View.VISIBLE);
        boolean landscape = getResources().getConfiguration().orientation
                == Configuration.ORIENTATION_LANDSCAPE;
        boolean compactWidth = getResources().getConfiguration().screenWidthDp < 360;
        List<Float> presets = ZoomCapabilities.buildQuickZoomPresets(
                zoomMin, zoomMax, landscape || compactWidth);
        zoomRuler.setRange(zoomMin, zoomMax, presets);
        zoomRuler.setZoomRatio(prefs.getSpecificZoomRatio(zoomCam));
        updateTorchUi();
        updateAudioUi();
        updateFocusToolState();
        updateExposureToolState();
        updateMirrorUi();
    }

    private void updateMirrorUi() {
        boolean front = prefs.getCameraSelection() == CameraType.FRONT;
        boolean enabled = prefs.isFrontVideoMirrorEnabled();
        tvToolMirror.setTextColor(ContextCompat.getColor(this, enabled
                ? R.color.fad_pro_gold : R.color.fad_on_media_secondary));
        toolMirror.setContentDescription(getString(enabled
                ? R.string.front_video_mirror_disable
                : R.string.front_video_mirror_enable));
        toolMirror.setContentDescription(getString(enabled
                ? R.string.front_video_mirror_disable : R.string.front_video_mirror_enable));
        toolMirror.setVisibility(front ? View.VISIBLE : View.GONE);
    }

    private boolean hasCameraFacing(int facing) {
        try {
            if (cameraManager == null) return false;
            for (String id : cameraManager.getCameraIdList()) {
                Integer f = cameraManager.getCameraCharacteristics(id)
                        .get(CameraCharacteristics.LENS_FACING);
                if (f != null && f == facing) return true;
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    private void setToolAvailable(View tool, boolean available, String description) {
        if (tool == null) return;
        tool.setAlpha(available ? 1f : 0.42f);
        tool.setContentDescription(description);
    }

    // ── Zoom ─────────────────────────────────────────────────────────────────

    private CameraType resolveZoomControlCameraType(CameraType selectedCam) {
        if (selectedCam != null && selectedCam.isDual() && prefs != null) {
            com.fadcam.dualcam.DualCameraConfig dualConfig = prefs.getDualCameraConfig();
            return (dualConfig.getPrimaryCamera()
                    == com.fadcam.dualcam.DualCameraConfig.PrimaryCamera.FRONT)
                    ? CameraType.FRONT
                    : CameraType.BACK;
        }
        return selectedCam;
    }

    private void applyZoomValue(float zoom, boolean forceDispatch) {
        CameraType cam = resolveZoomControlCameraType(prefs.getCameraSelection());
        if (cam == null) return;
        float minZoom = ZoomCapabilities.quickZoomMin(this, cam);
        float maxZoom = ZoomCapabilities.maxZoom(this, cam);
        float next = Math.max(minZoom, Math.min(maxZoom, zoom));
        pinchZoomRatio = next;
        previewUiScale = Math.max(1.0f, Math.min(4.0f, next));
        if (previewUiScale <= 1.001f) {
            previewUiPanX = 0f;
            previewUiPanY = 0f;
        }
        prefs.setSpecificZoomRatio(cam, next);
        applyPreviewTransform();

        long now = System.currentTimeMillis();
        if (!forceDispatch && now - lastZoomDispatchMs < 66) return;
        if (!forceDispatch && lastDispatchedZoomRatio > 0f
                && Math.abs(next - lastDispatchedZoomRatio) < 0.01f) return;
        lastZoomDispatchMs = now;
        lastDispatchedZoomRatio = next;
        Intent intent = RecordingControlIntents.setZoomRatio(this, next);
        intent.setClass(this, getTargetServiceClass());
        startService(intent);
    }

    private void applyPinchZoom(float scaleFactor) {
        CameraType cam = resolveZoomControlCameraType(prefs.getCameraSelection());
        if (cam == null) return;
        float minZoom = ZoomCapabilities.quickZoomMin(this, cam);
        float maxZoom = ZoomCapabilities.maxZoom(this, cam);
        float base = pinchZoomRatio > 0f ? pinchZoomRatio : prefs.getSpecificZoomRatio(cam);
        float next = Math.max(minZoom, Math.min(maxZoom, base * scaleFactor));
        applyZoomValue(next, false);
        if (zoomRuler != null) zoomRuler.setZoomRatio(next);
    }

    private void applyPreviewTransform() {
        if (textureView == null) return;
        float w = textureView.getWidth();
        float h = textureView.getHeight();
        if (w <= 0 || h <= 0) return;
        float maxPanX = (w * (previewUiScale - 1f)) / 2f;
        float maxPanY = (h * (previewUiScale - 1f)) / 2f;
        previewUiPanX = Math.max(-maxPanX, Math.min(maxPanX, previewUiPanX));
        previewUiPanY = Math.max(-maxPanY, Math.min(maxPanY, previewUiPanY));
        android.graphics.Matrix m = new android.graphics.Matrix();
        m.postScale(previewUiScale, previewUiScale, w / 2f, h / 2f);
        m.postTranslate(previewUiPanX, previewUiPanY);
        textureView.setTransform(m);
    }

    private void syncZoomUiStateFromPrefs(boolean forceResetPan) {
        CameraType cam = resolveZoomControlCameraType(prefs.getCameraSelection());
        if (cam == null) return;
        float minZoom = ZoomCapabilities.quickZoomMin(this, cam);
        float maxZoom = ZoomCapabilities.maxZoom(this, cam);
        float savedZoom = prefs.getSpecificZoomRatio(cam);
        if (savedZoom < minZoom - 0.001f || savedZoom > maxZoom + 0.001f) {
            savedZoom = Math.max(minZoom, Math.min(maxZoom, savedZoom));
            prefs.setSpecificZoomRatio(cam, savedZoom);
        }
        pinchZoomRatio = savedZoom;
        previewUiScale = Math.max(1.0f, Math.min(4.0f, savedZoom));
        if (forceResetPan || previewUiScale <= 1.001f) {
            previewUiPanX = 0f;
            previewUiPanY = 0f;
        }
        applyPreviewTransform();
        if (zoomRuler != null) zoomRuler.setZoomRatio(savedZoom);
    }

    private void scheduleZoomUiSync(boolean forceResetPan) {
        if (rootLayout == null) return;
        rootLayout.post(() -> syncZoomUiStateFromPrefs(forceResetPan));
    }

    // ── Sheets / controls ────────────────────────────────────────────────────

    private void showFocusSheet() {
        if (!cameraAfAvailable) {
            Toast.makeText(this, R.string.fullscreen_feature_unavailable, Toast.LENGTH_SHORT).show();
            return;
        }
        // Exactly the Home AF sheet: continuous autofocus vs locked focus.
        ArrayList<OptionItem> items = new ArrayList<>();
        items.add(new OptionItem(
                String.valueOf(CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO),
                getString(R.string.af_continuous_title),
                getString(R.string.af_continuous_description),
                null, null, null, null, null, "center_focus_strong"));
        items.add(new OptionItem(
                String.valueOf(CaptureRequest.CONTROL_AF_MODE_OFF),
                getString(R.string.af_manual_title),
                getString(R.string.af_manual_description),
                null, null, null, null, null, "lock"));
        PickerBottomSheetFragment sheet = PickerBottomSheetFragment.newInstance(
                getString(R.string.af_mode_title), items, String.valueOf(afMode),
                Constants.RK_AF_MODE, getString(R.string.af_picker_helper));
        sheet.show(getSupportFragmentManager(), "fullscreen_focus_sheet");
    }

    private void captureFadShot() {
        try {
            if (isRecordingActive || isRecordingPaused || isPreviewOnlyActive) {
                Intent intent = new Intent(this, getTargetServiceClass());
                intent.setAction(Constants.INTENT_ACTION_CAPTURE_PHOTO);
                startService(intent);
            } else {
                // Same idle path as Home: the dedicated photo capture screen.
                Intent intent = new Intent(this, com.fadcam.PhotoCaptureActivity.class);
                intent.addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION);
                startActivity(intent);
            }
        } catch (Exception e) {
            FLog.w(TAG, "FadShot failed: " + e.getMessage());
            Toast.makeText(this, R.string.photo_capture_failed, Toast.LENGTH_SHORT).show();
        }
    }

    private void toggleAudioMute() {
        if (!prefs.isRecordAudioEnabled()) {
            Toast.makeText(this, R.string.fullscreen_audio_unavailable, Toast.LENGTH_SHORT).show();
            return;
        }
        boolean muted = !prefs.isAudioMuted();
        prefs.setAudioMuted(muted);
        try {
            Intent i = new Intent(this, getTargetServiceClass());
            i.setAction(Constants.INTENT_ACTION_SET_AUDIO_MUTED);
            i.putExtra(Constants.EXTRA_AUDIO_MUTED, muted);
            startService(i);
        } catch (Exception e) {
            FLog.w(TAG, "Audio mute dispatch failed: " + e.getMessage());
        }
        updateAudioUi();
    }

    private void updateAudioUi() {
        boolean muted = prefs.isAudioMuted();
        boolean enabled = prefs.isRecordAudioEnabled();
        ivToolAudio.setText(muted ? "mic_off" : "mic");
        int color = ContextCompat.getColor(this, !enabled
                ? R.color.fad_on_media_disabled
                : (muted ? R.color.fad_action_stop : R.color.fad_on_media));
        ivToolAudio.setTextColor(color);
        tvToolAudio.setText(getString(muted
                ? R.string.quick_unmute_label : R.string.quick_mute_label));
        tvToolAudio.setTextColor(ContextCompat.getColor(this, muted
                ? R.color.fad_action_stop : R.color.fad_on_media_secondary));
        toolAudio.setContentDescription(getString(muted
                ? R.string.quick_unmute_label : R.string.quick_mute_label));
    }

    private void updateFocusToolState() {
        boolean locked = afMode != CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO;
        int color = ContextCompat.getColor(this, locked
                ? R.color.fad_pro_gold : R.color.fad_on_media);
        ivToolFocus.setTextColor(color);
        tvToolFocus.setTextColor(ContextCompat.getColor(this, locked
                ? R.color.fad_pro_gold : R.color.fad_on_media_secondary));
        toolFocus.setContentDescription(getString(R.string.af_mode_title)
                + (locked ? ", " + getString(R.string.af_manual_title)
                : ", " + getString(R.string.af_continuous_title)));
    }

    private void updateExposureToolState() {
        boolean modified = currentEvIndex != 0 || aeLocked || evControlVisible;
        ivToolExposure.setTextColor(ContextCompat.getColor(this, modified
                ? R.color.fad_pro_gold : R.color.fad_on_media));
        tvToolExposure.setTextColor(ContextCompat.getColor(this, modified
                ? R.color.fad_pro_gold : R.color.fad_on_media_secondary));
        String label;
        if (aeLocked && currentEvIndex == 0) {
            label = "AE-L";
        } else if (currentEvIndex == 0) {
            label = getString(R.string.fullscreen_label_exposure);
        } else {
            label = formatEvLabel(currentEvIndex * evStep);
        }
        tvToolExposure.setText(label);
    }

    // ── Inline exposure compensation ─────────────────────────────────────────

    private void toggleEvControl() {
        if (!cameraEvAvailable) {
            Toast.makeText(this, R.string.fullscreen_feature_unavailable, Toast.LENGTH_SHORT).show();
            return;
        }
        if (evControlVisible) {
            hideEvControl();
        } else {
            showEvControl();
        }
    }

    private void showEvControl() {
        if (evControlVisible || evControlRow == null || evSlider == null) return;
        refreshExposureRange();
        aeLocked = prefs.isAeLockedSaved();
        evSlider.setRange(evMinIndex, evMaxIndex, evStep, currentEvIndex);
        evSlider.setEvIndex(currentEvIndex);
        updateAeLockUi();
        evControlVisible = true;
        animateEvRow(true);
        updateExposureToolState();
    }

    private void hideEvControl() {
        if (!evControlVisible) return;
        evControlVisible = false;
        animateEvRow(false);
        updateExposureToolState();
    }

    private void animateEvRow(boolean show) {
        if (evControlRow == null) return;
        if (evRowAnimator != null) {
            evRowAnimator.cancel();
            evRowAnimator = null;
        }
        final int rowHeight = evRowHeightPx();
        final int target = show ? rowHeight : 0;
        if (show) {
            evControlRow.setVisibility(View.VISIBLE);
            evControlRow.setAlpha(0f);
        }
        int start = evControlRow.getHeight();
        if (start <= 0 && !show) {
            evControlRow.setVisibility(View.GONE);
            evControlRow.setAlpha(1f);
            updateEvRowHeight(0);
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                && !ValueAnimator.areAnimatorsEnabled()) {
            updateEvRowHeight(target);
            evControlRow.setAlpha(show ? 1f : 0f);
            if (!show) evControlRow.setVisibility(View.GONE);
            return;
        }
        evRowAnimator = ValueAnimator.ofInt(start, target);
        evRowAnimator.setDuration(170L);
        evRowAnimator.setInterpolator(new android.view.animation.DecelerateInterpolator(1.5f));
        evRowAnimator.addUpdateListener(animator -> {
            int height = (int) animator.getAnimatedValue();
            updateEvRowHeight(height);
            float fraction = target <= 0
                    ? 1f - Math.min(1f, height / (float) Math.max(1, rowHeight))
                    : Math.min(1f, height / (float) Math.max(1, rowHeight));
            evControlRow.setAlpha(show ? fraction : 1f - fraction);
        });
        evRowAnimator.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                evRowAnimator = null;
                if (!show) {
                    evControlRow.setVisibility(View.GONE);
                    evControlRow.setAlpha(1f);
                    updateEvRowHeight(0);
                } else {
                    evControlRow.setAlpha(1f);
                }
            }
        });
        evRowAnimator.start();
    }

    private int evRowHeightPx() {
        boolean landscape = getResources().getConfiguration().orientation
                == Configuration.ORIENTATION_LANDSCAPE;
        return dp(landscape ? 48 : 56);
    }

    private void updateEvRowHeight(int height) {
        if (evControlRow == null) return;
        ViewGroup.LayoutParams lp = evControlRow.getLayoutParams();
        if (lp == null) return;
        lp.height = height;
        evControlRow.setLayoutParams(lp);
    }

    private void refreshExposureRange() {
        int min = -4, max = 4;
        float step = 1f;
        try {
            CameraType camType = prefs.getCameraSelection();
            String camId = getCameraIdForType(camType);
            if (cameraManager != null && camId != null) {
                CameraCharacteristics chars = cameraManager.getCameraCharacteristics(camId);
                Range<Integer> range = chars.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE);
                if (range != null) {
                    min = range.getLower();
                    max = range.getUpper();
                }
                Rational stepRat = chars.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_STEP);
                if (stepRat != null && stepRat.floatValue() > 0f) step = stepRat.floatValue();
                prefs.setExposureCompensationRange(min, max);
                prefs.setExposureCompensationStep(step);
            }
        } catch (Exception ignored) {
        }
        evMinIndex = min;
        evMaxIndex = Math.max(min, max);
        evStep = step;
        currentEvIndex = Math.max(evMinIndex,
                Math.min(evMaxIndex, prefs.getSavedExposureCompensation()));
    }

    private void applyEvIndex(int index, boolean settled) {
        int next = Math.max(evMinIndex, Math.min(evMaxIndex, index));
        currentEvIndex = next;
        prefs.setSavedExposureCompensation(next);
        updateExposureToolState();
        long now = SystemClock.elapsedRealtime();
        if (!settled && now - lastEvDispatchMs < 50 && next == lastDispatchedEv) return;
        lastEvDispatchMs = now;
        lastDispatchedEv = next;
        try {
            Intent intent = RecordingControlIntents.setExposureCompensation(this, next);
            intent.setClass(this, getTargetServiceClass());
            startService(intent);
        } catch (Exception e) {
            FLog.w(TAG, "EV update failed: " + e.getMessage());
        }
    }

    private void toggleAeLock() {
        aeLocked = !aeLocked;
        prefs.setSavedAeLock(aeLocked);
        try {
            Intent intent = RecordingControlIntents.toggleAeLock(this, aeLocked);
            intent.setClass(this, getTargetServiceClass());
            startService(intent);
        } catch (Exception e) {
            FLog.w(TAG, "AE lock update failed: " + e.getMessage());
        }
        updateAeLockUi();
        updateExposureToolState();
    }

    private void updateAeLockUi() {
        if (ivAeLock == null) return;
        ivAeLock.setText(aeLocked ? "lock" : "lock_open");
        ivAeLock.setTextColor(ContextCompat.getColor(this, aeLocked
                ? R.color.fad_pro_gold : R.color.fad_on_media));
        if (btnAeLock != null) {
            btnAeLock.setContentDescription(getString(R.string.ae_lock_switch_label));
        }
    }

    private String formatEvLabel(float ev) {
        if (Math.abs(ev) < 0.001f) return "0.0";
        return String.format(Locale.US, "%+.1f", ev);
    }

    // ── Result listeners ─────────────────────────────────────────────────────

    private void registerResultListeners() {
        getSupportFragmentManager().setFragmentResultListener(
                Constants.RK_EXPOSURE_COMPENSATION, this, (key, result) -> {
                    if (aeLocked) return;
                    if (result.containsKey(PickerBottomSheetFragment.BUNDLE_SLIDER_VALUE)) {
                        currentEvIndex = result.getInt(PickerBottomSheetFragment.BUNDLE_SLIDER_VALUE);
                    } else if (result.containsKey(PickerBottomSheetFragment.BUNDLE_SELECTED_ID)) {
                        try {
                            currentEvIndex = Integer.parseInt(result.getString(
                                    PickerBottomSheetFragment.BUNDLE_SELECTED_ID, "0"));
                        } catch (NumberFormatException ignored) {
                        }
                    }
                    prefs.setSavedExposureCompensation(currentEvIndex);
                    Intent intent = RecordingControlIntents.setExposureCompensation(this, currentEvIndex);
                    intent.setClass(this, getTargetServiceClass());
                    startService(intent);
                    updateExposureToolState();
                });

        getSupportFragmentManager().setFragmentResultListener(
                Constants.RK_AE_LOCK, this, (key, result) -> {
                    aeLocked = result.getBoolean(PickerBottomSheetFragment.BUNDLE_SWITCH_STATE, false);
                    prefs.setSavedAeLock(aeLocked);
                    Intent intent = RecordingControlIntents.toggleAeLock(this, aeLocked);
                    intent.setClass(this, getTargetServiceClass());
                    startService(intent);
                    updateExposureToolState();
                });

        getSupportFragmentManager().setFragmentResultListener(
                Constants.RK_AF_MODE, this, (key, result) -> {
                    String selectedId = result.getString(PickerBottomSheetFragment.BUNDLE_SELECTED_ID);
                    if (selectedId != null) {
                        try {
                            afMode = Integer.parseInt(selectedId);
                        } catch (NumberFormatException ignored) {
                            return;
                        }
                        prefs.setSavedAfMode(afMode);
                        Intent intent = RecordingControlIntents.setAfMode(this, afMode);
                        intent.setClass(this, getTargetServiceClass());
                        startService(intent);
                        updateFocusToolState();
                    }
                });

    }

    private void toggleFrontMirror() {
        if (prefs.getCameraSelection() != CameraType.FRONT) return;
        boolean enabled = !prefs.isFrontVideoMirrorEnabled();
        prefs.setFrontVideoMirrorEnabled(enabled);
        Intent intent = new Intent(this, RecordingService.class);
        intent.setAction(Constants.INTENT_ACTION_SET_FRONT_VIDEO_MIRROR);
        intent.putExtra(Constants.EXTRA_FRONT_VIDEO_MIRROR_ENABLED, enabled);
        startService(intent);
        updateMirrorUi();
    }

    // ── Torch ────────────────────────────────────────────────────────────────

    /**
     * Home's torch control is deliberately camera-agnostic: it finds any camera
     * with a flash, so the front-camera screen can still use the phone's LED.
     * Reuse that behavior instead of disabling the tool on a flashless lens.
     */
    private String findFlashCameraId() {
        if (cameraManager == null) return null;
        try {
            for (String cameraId : cameraManager.getCameraIdList()) {
                CameraCharacteristics chars = cameraManager.getCameraCharacteristics(cameraId);
                Boolean flash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                if (flash != null && flash) return cameraId;
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private void toggleTorch() {
        CameraType selected = prefs.getCameraSelection();
        String torchCameraId = findFlashCameraId();
        if (cameraManager == null || torchCameraId == null) {
            Toast.makeText(this, R.string.torch_unavailable, Toast.LENGTH_SHORT).show();
            return;
        }

        // While recording on the back camera the service owns the flash. On the
        // front camera the rear LED is independent, so drive it directly.
        boolean serviceOwnsTorch = (isRecordingActive || isRecordingPaused
                || isPreviewOnlyActive) && selected != CameraType.FRONT;
        if (serviceOwnsTorch) {
            Intent intent = new Intent(this, getTargetServiceClass());
            intent.setAction(Constants.INTENT_ACTION_TOGGLE_RECORDING_TORCH);
            try {
                startService(intent);
            } catch (Exception e) {
                FLog.e(TAG, "Torch toggle failed", e);
            }
            return;
        }

        try {
            isTorchOn = !isTorchOn;
            cameraManager.setTorchMode(torchCameraId, isTorchOn);
            prefs.sharedPreferences.edit()
                    .putBoolean(Constants.PREF_TORCH_STATE, isTorchOn)
                    .apply();
            Intent stateIntent = new Intent(Constants.BROADCAST_ON_TORCH_STATE_CHANGED);
            stateIntent.putExtra(Constants.INTENT_EXTRA_TORCH_STATE, isTorchOn);
            stateIntent.setPackage(getPackageName());
            sendBroadcast(stateIntent);
            updateTorchUi();
        } catch (Exception e) {
            FLog.e(TAG, "Torch toggle failed", e);
            Toast.makeText(this, R.string.torch_unavailable, Toast.LENGTH_SHORT).show();
        }
    }

    private void updateTorchUi() {
        int color = ContextCompat.getColor(this, isTorchOn
                ? R.color.fad_pro_gold : R.color.fad_on_media);
        ivToolTorch.setColorFilter(color);
        tvToolTorch.setTextColor(ContextCompat.getColor(this, isTorchOn
                ? R.color.fad_pro_gold : R.color.fad_on_media_secondary));
        toolTorch.setContentDescription(getString(R.string.torch_shortcut_short_label)
                + (isTorchOn ? ", on" : ", off"));
    }

    private void registerTorchReceiver() {
        if (torchReceiverRegistered) return;
        IntentFilter filter = new IntentFilter(Constants.BROADCAST_ON_TORCH_STATE_CHANGED);
        try {
            ContextCompat.registerReceiver(this, torchReceiver, filter,
                    ContextCompat.RECEIVER_NOT_EXPORTED);
            torchReceiverRegistered = true;
        } catch (Exception e) {
            FLog.e(TAG, "Error registering torch receiver", e);
        }
    }

    private void unregisterTorchReceiver() {
        if (!torchReceiverRegistered) return;
        try {
            unregisterReceiver(torchReceiver);
        } catch (Exception ignored) {
        }
        torchReceiverRegistered = false;
    }

    private void registerRecordingStateReceiver() {
        if (recordingStateReceiverRegistered) return;
        IntentFilter filter = new IntentFilter();
        filter.addAction(Constants.BROADCAST_ON_RECORDING_STARTED);
        filter.addAction(Constants.BROADCAST_ON_RECORDING_RESUMED);
        filter.addAction(Constants.BROADCAST_ON_RECORDING_PAUSED);
        filter.addAction(Constants.BROADCAST_ON_RECORDING_STOPPED);
        filter.addAction(Constants.BROADCAST_ON_RECORDING_STATE_CALLBACK);
        filter.addAction(Constants.BROADCAST_ON_PREVIEW_ONLY_STARTED);
        filter.addAction(Constants.BROADCAST_ON_PREVIEW_ONLY_STOPPED);
        filter.addAction(Constants.BROADCAST_ON_DUAL_RECORDING_RESUMED);
        filter.addAction(Constants.BROADCAST_ON_DUAL_RECORDING_PAUSED);
        filter.addAction(Constants.BROADCAST_ON_DUAL_RECORDING_STOPPED);
        try {
            ContextCompat.registerReceiver(this, recordingStateReceiver, filter,
                    ContextCompat.RECEIVER_NOT_EXPORTED);
            recordingStateReceiverRegistered = true;
        } catch (Exception e) {
            FLog.e(TAG, "Error registering recording-state receiver", e);
        }
    }

    private void unregisterRecordingStateReceiver() {
        if (!recordingStateReceiverRegistered) return;
        try {
            unregisterReceiver(recordingStateReceiver);
        } catch (Exception ignored) {
        }
        recordingStateReceiverRegistered = false;
    }

    private void requestRecordingStateSync() {
        try {
            Intent i = new Intent(this, RecordingService.class);
            i.setAction(Constants.BROADCAST_ON_RECORDING_STATE_REQUEST);
            startService(i);
        } catch (Exception e) {
            FLog.w(TAG, "Failed to request recording state", e);
        }
    }

    // ── Camera switch ────────────────────────────────────────────────────────

    private void switchCamera() {
        hideEvControl();
        CameraType currentType = prefs.getCameraSelection();
        if (isDualRecordingRunning()) {
            Intent intent = new Intent(this, DualCameraRecordingService.class);
            intent.setAction(Constants.INTENT_ACTION_SWAP_DUAL_CAMERAS);
            startService(intent);
            Toast.makeText(this, getString(R.string.dual_cameras_swapped),
                    Toast.LENGTH_SHORT).show();
            return;
        }
        CameraType targetType = (currentType == CameraType.BACK)
                ? CameraType.FRONT : CameraType.BACK;
        boolean targetAvailable = targetType == CameraType.FRONT
                ? cameraFrontAvailable : cameraBackAvailable;
        if (!targetAvailable) {
            Toast.makeText(this, R.string.fullscreen_feature_unavailable,
                    Toast.LENGTH_SHORT).show();
            return;
        }
        if (!isRecordingActive && !isRecordingPaused && !isPreviewOnlyActive) {
            prefs.sharedPreferences.edit()
                    .putString(Constants.PREF_CAMERA_SELECTION, targetType.toString())
                    .apply();
            pinchZoomRatio = prefs.getSpecificZoomRatio(targetType);
            updateCameraInfoPill();
            refreshCapabilities();
            scheduleZoomUiSync(false);
            Toast.makeText(this, targetType == CameraType.FRONT
                    ? getString(R.string.home_switching_to_camera,
                    getString(R.string.camera_front))
                    : getString(R.string.home_switching_to_camera,
                    getString(R.string.camera_rear)), Toast.LENGTH_SHORT).show();
            return;
        }
        Intent switchIntent = new Intent(this, RecordingService.class);
        switchIntent.setAction(Constants.INTENT_ACTION_SWITCH_CAMERA);
        switchIntent.putExtra(Constants.INTENT_EXTRA_CAMERA_TYPE_SWITCH, targetType.toString());
        startService(switchIntent);
        Toast.makeText(this, getString(R.string.home_switching_to_camera,
                        getString(targetType == CameraType.FRONT
                                ? R.string.camera_front : R.string.camera_rear)),
                Toast.LENGTH_SHORT).show();
        rootLayout.postDelayed(() -> {
            updateCameraInfoPill();
            refreshCapabilities();
            scheduleZoomUiSync(false);
        }, 700);
    }

    // ── Camera utilities ─────────────────────────────────────────────────────

    @Nullable
    private String getCameraIdForType(@Nullable CameraType type) {
        if (type != null && type.isDual()) type = CameraType.BACK;
        try {
            if (cameraManager == null) return null;
            if (type == CameraType.FRONT) {
                for (String id : cameraManager.getCameraIdList()) {
                    CameraCharacteristics c = cameraManager.getCameraCharacteristics(id);
                    Integer facing = c.get(CameraCharacteristics.LENS_FACING);
                    if (facing != null && facing == CameraCharacteristics.LENS_FACING_FRONT)
                        return id;
                }
            } else {
                String selected = prefs.getSelectedBackCameraId();
                if (selected != null) return selected;
                for (String id : cameraManager.getCameraIdList()) {
                    CameraCharacteristics c = cameraManager.getCameraCharacteristics(id);
                    Integer facing = c.get(CameraCharacteristics.LENS_FACING);
                    if (facing != null && facing == CameraCharacteristics.LENS_FACING_BACK)
                        return id;
                }
            }
        } catch (Exception e) {
            FLog.w(TAG, "getCameraIdForType: " + e.getMessage());
        }
        return null;
    }

    private Class<?> getTargetServiceClass() {
        return isDualRecordingRunning()
                ? DualCameraRecordingService.class : RecordingService.class;
    }

    private boolean isDualRecordingRunning() {
        return isServiceRunning(DualCameraRecordingService.class);
    }

    @SuppressWarnings("deprecation")
    private boolean isServiceRunning(Class<?> cls) {
        try {
            ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
            if (am == null) return false;
            for (ActivityManager.RunningServiceInfo info : am.getRunningServices(Integer.MAX_VALUE)) {
                if (cls.getName().equals(info.service.getClassName())) return true;
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    // ── Preview surface ──────────────────────────────────────────────────────

    /**
     * Shared open sequence for both "wake from avatar" and "start preview".
     * The avatar wake plays first. The avatar only shrinks once a real camera
     * frame has arrived (or a long fallback expires), so a slow first frame can
     * never reveal a black TextureView or make the preview snap in.
     */
    private void startPreviewWakeAnimation() {
        if (flFullscreenPreviewAvatar == null || textureView == null) {
            if (textureView != null) textureView.setAlpha(1f);
            fullscreenAvatarWakingUp = false;
            isPreviewOpenAnimating = false;
            updatePreviewHintVisibility();
            return;
        }
        final int generation = ++previewWakeGeneration;
        fullscreenAvatarWakingUp = true;
        isPreviewOpenAnimating = true;
        previewWakeAnimationReady = false;
        previewWakeAnimationStarted = false;
        textureFrameSeen = false;
        fullscreenPreviewSurfaceWasShowing = false;
        previewHintHiddenForFrame = false;
        textureView.setAlpha(0f);
        flFullscreenPreviewAvatar.animate().cancel();
        flFullscreenPreviewAvatar.setVisibility(View.VISIBLE);
        flFullscreenPreviewAvatar.setEnabled(true);
        flFullscreenPreviewAvatar.setAlpha(1f);
        flFullscreenPreviewAvatar.setScaleX(1f);
        flFullscreenPreviewAvatar.setScaleY(1f);
        applyFullscreenAvatarState(true, true);
        fullscreenBlinkHandler.postDelayed(() -> {
            if (generation != previewWakeGeneration) return;
            previewWakeAnimationReady = true;
            revealPreviewWhenReady(false);
        }, 480L);
        fullscreenBlinkHandler.postDelayed(() -> {
            if (generation != previewWakeGeneration) return;
            revealPreviewWhenReady(true);
        }, 2800L);
    }

    private void revealPreviewWhenReady(boolean force) {
        if (!previewWakeAnimationReady || previewWakeAnimationStarted) return;
        if (!force && !textureFrameSeen) return;
        if (force && !textureFrameSeen) {
            // No frame ever arrived. Return to the sleeping avatar instead of
            // revealing a black surface.
            previewWakeAnimationStarted = true;
            isPreviewOpenAnimating = false;
            fullscreenAvatarWakingUp = false;
            if (textureView != null) textureView.setAlpha(0f);
            if (flFullscreenPreviewAvatar != null) {
                flFullscreenPreviewAvatar.setVisibility(View.VISIBLE);
                flFullscreenPreviewAvatar.setAlpha(1f);
                flFullscreenPreviewAvatar.setScaleX(1f);
                flFullscreenPreviewAvatar.setScaleY(1f);
            }
            applyFullscreenAvatarState(false, false);
            updatePreviewHintVisibility();
            return;
        }

        previewWakeAnimationStarted = true;
        if (flFullscreenPreviewAvatar != null) {
            flFullscreenPreviewAvatar.animate().cancel();
            flFullscreenPreviewAvatar.animate()
                    .alpha(0f).scaleX(0.72f).scaleY(0.72f)
                    .setDuration(280)
                    .setInterpolator(new android.view.animation.AccelerateInterpolator())
                    .withEndAction(() -> {
                        if (flFullscreenPreviewAvatar != null) {
                            flFullscreenPreviewAvatar.setVisibility(View.INVISIBLE);
                            flFullscreenPreviewAvatar.setAlpha(1f);
                            flFullscreenPreviewAvatar.setScaleX(1f);
                            flFullscreenPreviewAvatar.setScaleY(1f);
                        }
                        fullscreenAvatarWakingUp = false;
                    }).start();
        } else {
            fullscreenAvatarWakingUp = false;
        }
        if (textureView != null && textureView.isAvailable()) {
            textureView.post(this::performIrisOpenReveal);
        } else {
            isPreviewOpenAnimating = false;
            if (textureView != null) textureView.setAlpha(1f);
        }
    }

    private void performIrisOpenReveal() {
        if (textureView == null || !textureView.isAvailable()) {
            isPreviewOpenAnimating = false;
            fullscreenAvatarWakingUp = false;
            return;
        }
        textureView.setAlpha(0f);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            final int cx = Math.max(0, textureView.getWidth() / 2);
            final int cy = Math.max(0, textureView.getHeight() / 2);
            final float maxR = (float) Math.hypot(cx, cy);
            if (maxR > 0f) {
                Animator reveal = android.view.ViewAnimationUtils.createCircularReveal(
                        textureView, cx, cy, 0f, maxR);
                reveal.setDuration(500);
                reveal.setInterpolator(new android.view.animation.DecelerateInterpolator(1.5f));
                reveal.addListener(new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationStart(Animator a) {
                        isPreviewOpenAnimating = false;
                        fullscreenAvatarWakingUp = false;
                        if (textureView != null) textureView.setAlpha(1f);
                    }
                });
                reveal.start();
                return;
            }
        }
        isPreviewOpenAnimating = false;
        fullscreenAvatarWakingUp = false;
        textureView.animate().alpha(1f).setDuration(300).start();
    }

    private void setupTextureView() {
        textureView.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override
            public void onSurfaceTextureAvailable(@NonNull SurfaceTexture st, int w, int h) {
                previewHintHiddenForFrame = false;
                textureFrameSeen = false;
                previewSurface = new Surface(st);
                sendSurfaceToService(previewSurface, w, h);
                scheduleSurfaceResendBurst();
                syncPreviewWithPreference();
            }

            @Override
            public void onSurfaceTextureSizeChanged(@NonNull SurfaceTexture st, int w, int h) {
                sendSurfaceToService(previewSurface, w, h);
            }

            @Override
            public boolean onSurfaceTextureDestroyed(@NonNull SurfaceTexture st) {
                previewSurface = null;
                previewHintHiddenForFrame = false;
                textureFrameSeen = false;
                        return true;
            }

            @Override
            public void onSurfaceTextureUpdated(@NonNull SurfaceTexture st) {
                textureFrameSeen = true;
                if (!previewHintHiddenForFrame && textureView != null
                        && textureView.getAlpha() >= 0.99f
                        && textFullscreenPreviewHint != null
                        && textFullscreenPreviewHint.getVisibility() == View.VISIBLE
                        && !isPreviewOpenAnimating && !isPreviewCloseAnimating) {
                    previewHintHiddenForFrame = true;
                    updatePreviewHintVisibility();
                }
                if (previewWakeAnimationReady) {
                    revealPreviewWhenReady(false);
                }
            }
        });

        if (textureView.isAvailable()) {
            SurfaceTexture st = textureView.getSurfaceTexture();
            if (st != null) {
                previewSurface = new Surface(st);
                sendSurfaceToService(previewSurface, textureView.getWidth(), textureView.getHeight());
                scheduleSurfaceResendBurst();
            }
        }
    }

    private void scheduleSurfaceResendBurst() {
        if (previewSurface == null || !previewSurface.isValid() || textureView == null) return;
        final int w = textureView.getWidth();
        final int h = textureView.getHeight();
        textureView.post(() -> sendSurfaceToService(previewSurface, w, h));
        textureView.postDelayed(() -> sendSurfaceToService(previewSurface, w, h), 100L);
        textureView.postDelayed(() -> sendSurfaceToService(previewSurface, w, h), 300L);
    }

    private void sendSurfaceToService(@Nullable Surface surface, int w, int h) {
        if (isFinishing() || isDestroyed()) return;
        Class<?> svc = getTargetServiceClass();
        boolean shouldSync = isRecordingActive || isRecordingPaused || isPreviewOnlyActive
                || isServiceRunning(svc);
        if (!shouldSync && svc == RecordingService.class) return;
        if (!isServiceRunning(svc) && svc == DualCameraRecordingService.class) return;
        Intent intent = new Intent(this, svc);
        intent.setAction(Constants.INTENT_ACTION_CHANGE_SURFACE);
        // Always include SURFACE so a null value explicitly detaches the preview
        // (the service treats a missing extra as "no change").
        intent.putExtra("SURFACE", surface);
        if (surface != null) {
            intent.putExtra("SURFACE_WIDTH", w);
            intent.putExtra("SURFACE_HEIGHT", h);
            intent.putExtra("IS_FULLSCREEN_TRANSITION", true);
        }
        startService(intent);
    }

    private void syncPreviewWithPreference() {
        if (isRecordingActive || isRecordingPaused || isPreviewOnlyActive) return;
        if (!prefs.isPreviewEnabled()) return;
        CameraType cam = prefs.getCameraSelection();
        if (cam == null || cam.isDual()) return;
        // Home may already own a preview-only session. Adopt that session by
        // handing it this TextureView instead of starting a second one, which was
        // the source of the brief wake->sleep flicker on entry.
        if (isServiceRunning(RecordingService.class)) {
            if (previewSurface != null && previewSurface.isValid()
                    && textureView != null && textureView.isAvailable()) {
                sendSurfaceToService(previewSurface,
                        textureView.getWidth(), textureView.getHeight());
            }
            requestRecordingStateSync();
            return;
        }
        Intent intent = new Intent(this, RecordingService.class);
        intent.setAction(Constants.INTENT_ACTION_START_PREVIEW_ONLY);
        if ((previewSurface == null || !previewSurface.isValid())
                && textureView != null && textureView.isAvailable()) {
            SurfaceTexture st = textureView.getSurfaceTexture();
            if (st != null) previewSurface = new Surface(st);
        }
        if (previewSurface != null && previewSurface.isValid()) {
            intent.putExtra("SURFACE", previewSurface);
            intent.putExtra("SURFACE_WIDTH", textureView != null ? textureView.getWidth() : -1);
            intent.putExtra("SURFACE_HEIGHT", textureView != null ? textureView.getHeight() : -1);
            if (textureView != null) textureView.setAlpha(1f);
            if (flFullscreenPreviewAvatar != null) {
                flFullscreenPreviewAvatar.setVisibility(View.INVISIBLE);
            }
            ServiceStartPolicy.startRecordingAction(this, intent);
        }
    }

    // ── Preview/avatar state (preserved from the previous implementation) ────

    private void updatePreviewHintVisibility() {
        if (textFullscreenPreviewHint == null) return;
        boolean previewActive = isPreviewOnlyActive
                || ((isRecordingActive || isRecordingPaused) && isPreviewAttachedInRecording);
        // State can say "preview active" before the TextureView has produced a
        // frame (or after a service restart). The hold-to-wake hint belongs to
        // the avatar, so key it off what is actually visible on screen.
        boolean textureShowing = textureView != null && textureView.getAlpha() > 0.35f;
        boolean showPreviewSurface = previewActive && textureShowing;
        boolean showIdlePlaceholder = !showPreviewSurface && !fullscreenAvatarWakingUp;
        if (showIdlePlaceholder) previewHintHiddenForFrame = false;
        boolean wasShowing = fullscreenPreviewSurfaceWasShowing;
        boolean transition = wasShowing && !showPreviewSurface;
        fullscreenPreviewSurfaceWasShowing = showPreviewSurface;

        if (isPreviewOpenAnimating) {
            setFullscreenHintVisibilityAnimated(false);
            return;
        }
        if (isPreviewCloseAnimating) return;

        setFullscreenHintVisibilityAnimated(showIdlePlaceholder);

        if (showIdlePlaceholder) {
            if (transition && !isPreviewCloseAnimating && !fullscreenAvatarWakingUp
                    && textureView != null && textureView.getAlpha() > 0.1f) {
                isPreviewCloseAnimating = true;
                if (flFullscreenPreviewAvatar != null) {
                    flFullscreenPreviewAvatar.setEnabled(true);
                    flFullscreenPreviewAvatar.setAlpha(1f);
                    flFullscreenPreviewAvatar.setScaleX(1f);
                    flFullscreenPreviewAvatar.setScaleY(1f);
                    flFullscreenPreviewAvatar.setVisibility(View.VISIBLE);
                }
                applyFullscreenAvatarState(true, false);
                textureView.setAlpha(1f);
                if (textureView.getWidth() > 0
                        && Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                    final int cx = textureView.getWidth() / 2;
                    final int cy = textureView.getHeight() / 2;
                    final float maxR = (float) Math.hypot(cx, cy);
                    Animator irisClose = android.view.ViewAnimationUtils.createCircularReveal(
                            textureView, cx, cy, maxR, 0f);
                    irisClose.setDuration(480);
                    irisClose.setInterpolator(
                            new android.view.animation.AccelerateInterpolator(1.3f));
                    irisClose.addListener(new AnimatorListenerAdapter() {
                        @Override
                        public void onAnimationEnd(Animator a) {
                            isPreviewCloseAnimating = false;
                                                if (textureView != null) textureView.setAlpha(0f);
                            final View anchor = ivFullscreenPreviewAvatar;
                            if (anchor != null) {
                                anchor.postDelayed(() -> applyFullscreenAvatarState(false, true), 650);
                            } else {
                                applyFullscreenAvatarState(false, true);
                            }
                        }
                    });
                    irisClose.start();
                } else {
                    textureView.animate().alpha(0f).setDuration(340).withEndAction(() -> {
                        isPreviewCloseAnimating = false;
                        applyFullscreenAvatarState(false, true);
                    }).start();
                }
            } else if (!isPreviewCloseAnimating && !fullscreenAvatarWakingUp) {
                if (flFullscreenPreviewAvatar != null) {
                    flFullscreenPreviewAvatar.setVisibility(View.VISIBLE);
                    flFullscreenPreviewAvatar.setEnabled(true);
                }
                if (textureView != null) textureView.setAlpha(0f);
                if (fullscreenAvatarLastEnabled) {
                    applyFullscreenAvatarState(false, false);
                }
            }
        } else {
            if (!fullscreenAvatarWakingUp && !isPreviewCloseAnimating) {
                if (flFullscreenPreviewAvatar != null) {
                    flFullscreenPreviewAvatar.setVisibility(View.INVISIBLE);
                }
                if (textureView != null) textureView.setAlpha(1f);
            }
        }
    }

    private void setFullscreenHintVisibilityAnimated(boolean show) {
        if (textFullscreenPreviewHint == null) return;
        if (show) {
            if (textFullscreenPreviewHint.getVisibility() == View.VISIBLE
                    && textFullscreenPreviewHint.getAlpha() >= 0.99f) return;
            textFullscreenPreviewHint.animate().cancel();
            textFullscreenPreviewHint.setAlpha(0f);
            textFullscreenPreviewHint.setScaleX(0.88f);
            textFullscreenPreviewHint.setScaleY(0.88f);
            textFullscreenPreviewHint.setVisibility(View.VISIBLE);
            textFullscreenPreviewHint.animate()
                    .alpha(1f).scaleX(1f).scaleY(1f)
                    .setDuration(380)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator(1.5f))
                    .start();
        } else {
            if (textFullscreenPreviewHint.getVisibility() != View.VISIBLE) return;
            textFullscreenPreviewHint.animate().cancel();
            textFullscreenPreviewHint.animate()
                    .alpha(0f).scaleX(0.88f).scaleY(0.88f)
                    .setDuration(260)
                    .setInterpolator(new android.view.animation.AccelerateInterpolator())
                    .withEndAction(() -> {
                        if (textFullscreenPreviewHint != null) {
                            textFullscreenPreviewHint.setVisibility(View.GONE);
                            textFullscreenPreviewHint.setAlpha(1f);
                            textFullscreenPreviewHint.setScaleX(1f);
                            textFullscreenPreviewHint.setScaleY(1f);
                        }
                    }).start();
        }
    }

    private void applyFullscreenAvatarState(boolean enabled, boolean animate) {
        if (avatarController != null) avatarController.applyState(enabled, animate);
        fullscreenAvatarLastEnabled = enabled;
    }

    private void showFullscreenZzzLetters(boolean animate) {
        if (zzzFullscreenBadgeGroup == null) return;
        stopFullscreenFloatingZAnims();
        if (animate) {
            resetFullscreenZLetters();
            for (View z : new View[]{tvFullscreenZzz1, tvFullscreenZzz2, tvFullscreenZzz3}) {
                if (z == null) continue;
                z.setAlpha(0f);
                z.setScaleX(0.1f);
                z.setScaleY(0.1f);
                z.setTranslationY(8f);
            }
            zzzFullscreenBadgeGroup.setAlpha(1f);
            zzzFullscreenBadgeGroup.setVisibility(View.VISIBLE);
            long delay = 130;
            for (View z : new View[]{tvFullscreenZzz1, tvFullscreenZzz2, tvFullscreenZzz3}) {
                if (z == null) continue;
                z.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0f)
                        .setStartDelay(delay).setDuration(290)
                        .setInterpolator(new android.view.animation.OvershootInterpolator(2.5f)).start();
                delay += 115;
            }
            zzzFullscreenBadgeGroup.postDelayed(this::startFullscreenFloatingZAnims, 700);
        } else {
            zzzFullscreenBadgeGroup.setAlpha(1f);
            zzzFullscreenBadgeGroup.setVisibility(View.VISIBLE);
            resetFullscreenZLetters();
            zzzFullscreenBadgeGroup.postDelayed(this::startFullscreenFloatingZAnims, 100);
        }
    }

    private void resetFullscreenZLetters() {
        for (View z : new View[]{tvFullscreenZzz1, tvFullscreenZzz2, tvFullscreenZzz3}) {
            if (z == null) continue;
            z.setAlpha(1f);
            z.setScaleX(1f);
            z.setScaleY(1f);
            z.setTranslationY(0f);
        }
    }

    private void startFullscreenFloatingZAnims() {
        stopFullscreenFloatingZAnims();
        View[] zs = {tvFullscreenZzz1, tvFullscreenZzz2, tvFullscreenZzz3};
        long[] durations = {1600, 1900, 2200};
        float[] amps = {5f, 6f, 7f};
        for (int i = 0; i < zs.length; i++) {
            final View z = zs[i];
            if (z == null) continue;
            final int idx = i;
            ObjectAnimator anim = ObjectAnimator.ofFloat(z, "translationY", 0f, -amps[i]);
            anim.setDuration(durations[i]);
            anim.setRepeatCount(ObjectAnimator.INFINITE);
            anim.setRepeatMode(ObjectAnimator.REVERSE);
            anim.setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator());
            anim.start();
            if (idx == 0) fullscreenFloatingZAnim1 = anim;
            else if (idx == 1) fullscreenFloatingZAnim2 = anim;
            else fullscreenFloatingZAnim3 = anim;
        }
    }

    private void stopFullscreenFloatingZAnims() {
        if (fullscreenFloatingZAnim1 != null) { fullscreenFloatingZAnim1.cancel(); fullscreenFloatingZAnim1 = null; }
        if (fullscreenFloatingZAnim2 != null) { fullscreenFloatingZAnim2.cancel(); fullscreenFloatingZAnim2 = null; }
        if (fullscreenFloatingZAnim3 != null) { fullscreenFloatingZAnim3.cancel(); fullscreenFloatingZAnim3 = null; }
    }

    private void startFullscreenBlinkLoop() {
        stopFullscreenBlinkLoop();
        scheduleNextFullscreenBlink(2500 + fullscreenBlinkRandom.nextInt(2000));
    }

    private void scheduleNextFullscreenBlink(long delayMs) {
        fullscreenBlinkRunnable = () -> {
            if (ivFullscreenPreviewAvatar == null
                    || !ivFullscreenPreviewAvatar.isAttachedToWindow()
                    || !fullscreenAvatarLastEnabled) return;
            ivFullscreenPreviewAvatar.setImageResource(resolveFullscreenDrawable(RES_BLINK));
            android.graphics.drawable.Drawable d = ivFullscreenPreviewAvatar.getDrawable();
            if (d instanceof android.graphics.drawable.Animatable2) {
                android.graphics.drawable.Animatable2 avd2 =
                        (android.graphics.drawable.Animatable2) d;
                avd2.clearAnimationCallbacks();
                avd2.registerAnimationCallback(
                        new android.graphics.drawable.Animatable2.AnimationCallback() {
                            @Override
                            public void onAnimationEnd(android.graphics.drawable.Drawable drawable) {
                                if (ivFullscreenPreviewAvatar != null
                                        && ivFullscreenPreviewAvatar.isAttachedToWindow()
                                        && fullscreenAvatarLastEnabled) {
                                    ivFullscreenPreviewAvatar.setImageResource(
                                            resolveFullscreenDrawable(RES_IDLE));
                                    scheduleNextFullscreenBlink(3000 + fullscreenBlinkRandom.nextInt(2500));
                                }
                            }
                        });
                avd2.start();
            } else if (d instanceof android.graphics.drawable.Animatable) {
                ((android.graphics.drawable.Animatable) d).start();
                fullscreenBlinkHandler.postDelayed(() -> {
                    if (ivFullscreenPreviewAvatar != null
                            && ivFullscreenPreviewAvatar.isAttachedToWindow()
                            && fullscreenAvatarLastEnabled) {
                        ivFullscreenPreviewAvatar.setImageResource(
                                resolveFullscreenDrawable(RES_IDLE));
                        scheduleNextFullscreenBlink(3000 + fullscreenBlinkRandom.nextInt(2500));
                    }
                }, 260);
            }
        };
        fullscreenBlinkHandler.postDelayed(fullscreenBlinkRunnable, delayMs);
    }

    private void stopFullscreenBlinkLoop() {
        if (fullscreenBlinkRunnable != null) {
            fullscreenBlinkHandler.removeCallbacks(fullscreenBlinkRunnable);
            fullscreenBlinkRunnable = null;
        }
    }

    private void startFullscreenBreathing() {
        if (fullscreenBreathingAnimator != null) fullscreenBreathingAnimator.cancel();
        if (ivFullscreenPreviewAvatar == null) return;
        fullscreenBreathingAnimator = ValueAnimator.ofFloat(0.0f, 1.0f);
        fullscreenBreathingAnimator.setDuration(2600);
        fullscreenBreathingAnimator.setRepeatCount(ValueAnimator.INFINITE);
        fullscreenBreathingAnimator.setRepeatMode(ValueAnimator.REVERSE);
        fullscreenBreathingAnimator.setInterpolator(
                new android.view.animation.AccelerateDecelerateInterpolator());
        fullscreenBreathingAnimator.addUpdateListener(a -> {
            if (ivFullscreenPreviewAvatar == null
                    || !ivFullscreenPreviewAvatar.isAttachedToWindow()) return;
            float t = (float) a.getAnimatedValue();
            float alpha = 0.62f + 0.30f * t;
            float scale = 0.96f + 0.04f * t;
            ivFullscreenPreviewAvatar.setAlpha(alpha);
            ivFullscreenPreviewAvatar.setScaleX(scale);
            ivFullscreenPreviewAvatar.setScaleY(scale);
        });
        fullscreenBreathingAnimator.start();
        if (fullscreenAvatarFloatAnim != null) fullscreenAvatarFloatAnim.cancel();
        fullscreenAvatarFloatAnim = ObjectAnimator.ofFloat(ivFullscreenPreviewAvatar,
                "translationY", 0f, -9f);
        fullscreenAvatarFloatAnim.setDuration(3400);
        fullscreenAvatarFloatAnim.setRepeatCount(ObjectAnimator.INFINITE);
        fullscreenAvatarFloatAnim.setRepeatMode(ObjectAnimator.REVERSE);
        fullscreenAvatarFloatAnim.setInterpolator(
                new android.view.animation.AccelerateDecelerateInterpolator());
        fullscreenAvatarFloatAnim.start();
    }

    private void stopFullscreenBreathing() {
        if (fullscreenBreathingAnimator != null) {
            fullscreenBreathingAnimator.cancel();
            fullscreenBreathingAnimator = null;
        }
        if (fullscreenAvatarFloatAnim != null) {
            fullscreenAvatarFloatAnim.cancel();
            fullscreenAvatarFloatAnim = null;
        }
        if (ivFullscreenPreviewAvatar != null) {
            ivFullscreenPreviewAvatar.setAlpha(1.0f);
            ivFullscreenPreviewAvatar.setScaleX(1.0f);
            ivFullscreenPreviewAvatar.setScaleY(1.0f);
            ivFullscreenPreviewAvatar.setTranslationY(0f);
        }
    }

    private int resolveFullscreenDrawable(int resIndex) {
        if (prefs == null) return FULLSCREEN_DEFAULT_DRAWABLES[resIndex];
        int eyeColor = prefs.sharedPreferences.getInt(
                Constants.PREF_AVATAR_EYE_COLOR, Constants.DEFAULT_AVATAR_EYE_COLOR);
        int[] res = FULLSCREEN_EYE_COLOR_DRAWABLES.get(eyeColor);
        return res != null ? res[resIndex] : FULLSCREEN_DEFAULT_DRAWABLES[resIndex];
    }

    // ── Focus feedback ───────────────────────────────────────────────────────

    private void showFocusIndicator(float x, float y) {
        try {
            if (rootLayout == null) return;
            View focusView = new View(this);
            int size = getResources().getDimensionPixelSize(R.dimen.home_focus_indicator_size);
            FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(size, size);
            params.leftMargin = (int) (x - size / 2f);
            params.topMargin = (int) (y - size / 2f);
            // Same red focus ring as the Home preview.
            GradientDrawable drawable = new GradientDrawable();
            drawable.setShape(GradientDrawable.OVAL);
            drawable.setStroke(8, 0xFFFF0000);
            drawable.setColor(0x44FF0000);
            focusView.setBackground(drawable);
            focusView.setLayoutParams(params);
            focusView.setAlpha(0f);
            focusView.setElevation(20f);
            rootLayout.addView(focusView);

            ObjectAnimator fadeIn = ObjectAnimator.ofFloat(focusView, "alpha", 0f, 1f);
            ObjectAnimator scaleXIn = ObjectAnimator.ofFloat(focusView, "scaleX", 1.5f, 1f);
            ObjectAnimator scaleYIn = ObjectAnimator.ofFloat(focusView, "scaleY", 1.5f, 1f);
            ObjectAnimator scaleXOut = ObjectAnimator.ofFloat(focusView, "scaleX", 1f, 0.8f);
            ObjectAnimator scaleYOut = ObjectAnimator.ofFloat(focusView, "scaleY", 1f, 0.8f);
            ObjectAnimator fadeOut = ObjectAnimator.ofFloat(focusView, "alpha", 1f, 0f);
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
            animSet.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    try {
                        rootLayout.removeView(focusView);
                    } catch (Exception ignored) {
                    }
                }
            });
            animSet.start();
        } catch (Exception e) {
            FLog.e(TAG, "Error showing focus indicator: " + e.getMessage(), e);
        }
    }

    // ── Motion helpers ───────────────────────────────────────────────────────

    private boolean animationsEnabled() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            return ValueAnimator.areAnimatorsEnabled();
        }
        try {
            float scale = Settings.Global.getFloat(getContentResolver(),
                    Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
            return scale > 0f;
        } catch (Exception e) {
            return true;
        }
    }

    private long animDuration() {
        return animationsEnabled() ? ANIM_DURATION_MS : 0L;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
