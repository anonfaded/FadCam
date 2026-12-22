package com.fadcam.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.ViewConfiguration;
import android.widget.ScrollView;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatDialog;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.interpolator.view.animation.FastOutSlowInInterpolator;

import com.fadcam.R;
import com.fadcam.ui.utils.ImmersiveMode;
import com.fadcam.ui.widgets.BottomRoundedFrameLayout;
import com.fadcam.ui.widgets.AppSurfaceLayout;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;

/**
 * Window-level side-sheet adapter.
 *
 * <p>Landscape bottom sheets keep their existing trailing panel behaviour. The
 * Home / Records / Lab sidebars use {@link DrawerSideSheetDialog}: a full-screen
 * transparent dialog that reproduces the drawer motion used by the reference
 * DeepSeek app — the sidebar panel slides in from its edge while the whole app
 * surface shifts the opposite way and scales to 95% as one rounded card, with a
 * dim scrim fading over the exposed app card. All motion is driven by one
 * ValueAnimator so open, close, outside tap, back and interrupt all stay in
 * lockstep without a final snap.</p>
 */
public final class SideSheet {

    /** Fraction of the screen width the side sheet may take in landscape. */
    private static final float WIDTH_FRACTION = 0.46f;
    private static final int MAX_WIDTH_DP = 440;
    private static final int MIN_WIDTH_DP = 320;

    /** Drawer motion: same visual grammar as the reference app on the Pixel. */
    private static final long DRAWER_OPEN_MS = 400L;
    private static final long DRAWER_CLOSE_MS = 340L;
    private static final float DRAWER_FINAL_SCALE = 0.95f;
    private static final float DRAWER_SCRIM_ALPHA = 0.36f;
    private static final float DRAWER_MAX_WIDTH_DP = 320f;
    private static final float DRAWER_MIN_WIDTH_DP = 240f;
    private static final float DRAWER_WIDTH_FRACTION = 0.65f;

    private static DrawerSideSheetDialog sActiveDrawer;
    private static Activity sActiveDrawerActivity;
    /** True from the moment MainActivity claims a horizontal edge-sidebar drag until release. */
    private static boolean sInteractiveGesture;
    private static boolean sPendingInteractiveOpen;
    private static float sPendingInteractiveProgress;

    private SideSheet() {
    }

    /**
     * Installs the side-sheet behaviour for every bottom sheet shown by a fragment
     * manager. One call per activity is enough; sheets created later inherit it.
     */
    public static void install(@NonNull androidx.fragment.app.FragmentManager fm) {
        fm.registerFragmentLifecycleCallbacks(
                new androidx.fragment.app.FragmentManager.FragmentLifecycleCallbacks() {
                    @Override
                    public void onFragmentCreated(
                            @NonNull androidx.fragment.app.FragmentManager manager,
                            @NonNull androidx.fragment.app.Fragment f,
                            android.os.Bundle savedInstanceState) {
                        applyFor(f);
                    }

                    @Override
                    public void onFragmentViewCreated(
                            @NonNull androidx.fragment.app.FragmentManager manager,
                            @NonNull androidx.fragment.app.Fragment f,
                            @NonNull View v,
                            android.os.Bundle savedInstanceState) {
                        applyFor(f);
                    }

                    @Override
                    public void onFragmentStarted(
                            @NonNull androidx.fragment.app.FragmentManager manager,
                            @NonNull androidx.fragment.app.Fragment f) {
                        applyFor(f);
                    }
                }, true);
    }

    private static void applyFor(@NonNull androidx.fragment.app.Fragment f) {
        if (f instanceof com.google.android.material.bottomsheet.BottomSheetDialogFragment) {
            applyIfLandscape(
                    ((com.google.android.material.bottomsheet.BottomSheetDialogFragment) f)
                            .getDialog());
        }
    }

    /* ---------------------------------------------------------------------
     * Drawer sidebars (Home / Records / Lab)
     * ------------------------------------------------------------------- */

    /** Creates the custom full-screen drawer dialog used by sidebar fragments. */
    @NonNull
    public static DrawerSideSheetDialog createDrawerDialog(@NonNull Context context,
                                                           boolean startEdge) {
        boolean watchOnly = sPendingInteractiveOpen && sInteractiveGesture;
        return new DrawerSideSheetDialog(context, startEdge, watchOnly);
    }

    /** Width in pixels of the drawer panel for this screen (shared by auto + live drag). */
    public static int resolveDrawerPanelWidth(@NonNull Context context) {
        DisplayMetrics dm = context.getResources().getDisplayMetrics();
        int maxWidth = dp(context, DRAWER_MAX_WIDTH_DP);
        int minWidth = dp(context, DRAWER_MIN_WIDTH_DP);
        int fractionWidth = Math.round(dm.widthPixels * DRAWER_WIDTH_FRACTION);
        int width = Math.max(minWidth, Math.min(fractionWidth, maxWidth));
        return Math.max(1, Math.min(width, dm.widthPixels));
    }

    /** True while the drag-driven sidebar dialog is waiting for its onStart. */
    public static boolean isInteractiveOpenPending() {
        return sPendingInteractiveOpen && sInteractiveGesture;
    }

    /** Prepares a live drag-driven open before synchronously showing the sidebar fragment. */
    public static void prepareInteractiveOpen(float initialProgress) {
        sInteractiveGesture = true;
        sPendingInteractiveOpen = true;
        sPendingInteractiveProgress = clamp01(initialProgress);
    }

    /** Updates the live drag target while the finger is still down. */
    public static void updateInteractiveProgress(@Nullable Activity activity, float progress) {
        float p = clamp01(progress);
        sPendingInteractiveProgress = p;
        if (sPendingInteractiveOpen) return;
        if (sInteractiveGesture && sActiveDrawer != null) {
            sActiveDrawer.setInteractiveProgress(p);
        }
    }

    /** Finger released past the commit threshold: settle to open and become a normal drawer. */
    public static void commitInteractiveOpen(@Nullable Activity activity) {
        sPendingInteractiveOpen = false;
        sInteractiveGesture = false;
        if (sActiveDrawer != null) sActiveDrawer.commitInteractive(activity);
    }

    /** Finger released before the commit threshold: animate back and dismiss. */
    public static void cancelInteractiveOpen() {
        sPendingInteractiveOpen = false;
        sInteractiveGesture = false;
        if (sActiveDrawer != null) sActiveDrawer.cancelInteractive();
    }

    /** Starts the synchronized drawer open motion once the dialog is showing. */
    public static void openDrawer(@Nullable Activity activity, @Nullable Dialog dialog) {
        if (activity == null || !(dialog instanceof DrawerSideSheetDialog)) return;
        DrawerSideSheetDialog drawer = (DrawerSideSheetDialog) dialog;
        if (sPendingInteractiveOpen && sInteractiveGesture) {
            float p = sPendingInteractiveProgress;
            sPendingInteractiveOpen = false;
            drawer.startInteractive(activity, p);
        } else {
            drawer.startOpen(activity);
        }
    }

    /**
     * Runs the synchronized close motion and invokes {@code dismissAction} only when
     * the drawer + app surface have finished returning to rest. Returns false when
     * the dialog is not a drawer (caller can dismiss directly).
     */
    public static boolean closeDrawerAnimated(@Nullable Dialog dialog,
                                              @NonNull Runnable dismissAction) {
        if (!(dialog instanceof DrawerSideSheetDialog)) return false;
        DrawerSideSheetDialog drawer = (DrawerSideSheetDialog) dialog;
        if (!drawer.isShowing() || drawer.hasFinishedClosing()) return false;
        return drawer.beginClose(dismissAction);
    }

    public static boolean consumeSuppressedCloseHaptic(@Nullable Dialog dialog) {
        return dialog instanceof DrawerSideSheetDialog
                && ((DrawerSideSheetDialog) dialog).consumeSuppressCloseHaptic();
    }

    /** Resets the app card if a drawer fragment is torn down without a normal close. */
    public static void onDrawerDismissed(@Nullable Dialog dialog) {
        if (dialog instanceof DrawerSideSheetDialog) {
            ((DrawerSideSheetDialog) dialog).ensureSurfaceReset();
        }
        if (dialog == sActiveDrawer) {
            sActiveDrawer = null;
            sActiveDrawerActivity = null;
        }
    }

    /**
     * Wires the sidebar's sticky header, full-height scroll view, theme pill scroller and
     * system-bar insets. Only the top/cutout inset is applied to the sticky header; the
     * bottom inset is deliberately ignored so content travels into the system nav area.
     */
    public static void configureSidebarContent(@NonNull View root) {
        try {
            if (root.getTag(R.id.sidebar_base_padding) != null) return;
            root.setTag(R.id.sidebar_base_padding, Boolean.TRUE);

            final View header = root.findViewById(R.id.sidebar_header);
            final View scroll = root.findViewById(R.id.sidebar_scroll);
            final View content = root.findViewById(R.id.sidebar_content);
            final View fastScrollerView = root.findViewById(R.id.sidebar_fast_scroller);
            final GalleryFastScroller fastScroller =
                    fastScrollerView instanceof GalleryFastScroller
                            ? (GalleryFastScroller) fastScrollerView : null;
            if (fastScroller != null && scroll instanceof ScrollView) {
                fastScroller.attachTo((ScrollView) scroll);
            }
            if (fastScroller != null) {
                root.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                    @Override
                    public void onViewAttachedToWindow(@NonNull View v) {
                    }

                    @Override
                    public void onViewDetachedFromWindow(@NonNull View v) {
                        fastScroller.detach();
                    }
                });
            }

            if (header == null || scroll == null || content == null) {
                // Fallback for any legacy sidebar layout still rooted at a ScrollView.
                applyLegacySidebarInsets(root);
                return;
            }

            final int headerBaseL = header.getPaddingLeft();
            final int headerBaseT = header.getPaddingTop();
            final int headerBaseR = header.getPaddingRight();
            final int headerBaseB = header.getPaddingBottom();
            final int contentBaseL = content.getPaddingLeft();
            final int contentBaseR = content.getPaddingRight();

            final Runnable syncHeader = new Runnable() {
                @Override
                public void run() {
                    int headerHeight = header.getHeight();
                    if (headerHeight <= 0) return;
                    if (content.getPaddingTop() != headerHeight) {
                        content.setPadding(content.getPaddingLeft(), headerHeight,
                                content.getPaddingRight(), 0);
                    }
                    if (fastScrollerView != null
                            && fastScrollerView.getLayoutParams()
                            instanceof FrameLayout.LayoutParams) {
                        FrameLayout.LayoutParams lp =
                                (FrameLayout.LayoutParams) fastScrollerView.getLayoutParams();
                        if (lp.topMargin != headerHeight) {
                            lp.topMargin = headerHeight;
                            fastScrollerView.setLayoutParams(lp);
                        }
                    }
                }
            };
            header.addOnLayoutChangeListener(
                    (v, l, t, r, b, ol, ot, or, ob) -> syncHeader.run());
            root.post(syncHeader);

            ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
                Insets bars = insets.getInsetsIgnoringVisibility(
                        WindowInsetsCompat.Type.systemBars()
                                | WindowInsetsCompat.Type.displayCutout());
                header.setPadding(headerBaseL + bars.left, headerBaseT + bars.top,
                        headerBaseR + bars.right, headerBaseB);
                content.setPadding(contentBaseL + bars.left, content.getPaddingTop(),
                        contentBaseR + bars.right, 0);
                root.post(syncHeader);
                return insets;
            });
            ViewCompat.requestApplyInsets(root);
        } catch (Throwable ignored) {
        }
    }

    private static void applyLegacySidebarInsets(@NonNull View rootScroll) {
        ViewCompat.setOnApplyWindowInsetsListener(rootScroll, (v, insets) -> {
            Insets bars = insets.getInsetsIgnoringVisibility(
                    WindowInsetsCompat.Type.systemBars()
                            | WindowInsetsCompat.Type.displayCutout());
            int[] base = v.getTag(R.id.sidebar_base_padding) instanceof int[]
                    ? (int[]) v.getTag(R.id.sidebar_base_padding) : null;
            if (base == null) {
                base = new int[]{v.getPaddingLeft(), v.getPaddingTop(),
                        v.getPaddingRight(), v.getPaddingBottom()};
                v.setTag(R.id.sidebar_base_padding, base);
            }
            v.setPadding(base[0] + bars.left, base[1] + bars.top,
                    base[2] + bars.right, base[3]);
            return insets;
        });
        ViewCompat.requestApplyInsets(rootScroll);
    }

    /** Applies the drawer transform to the single app surface card in an activity. */
    public static void applyDrawerProgress(@Nullable Activity activity, float progress,
                                           boolean sheetAtLeft, int sheetWidth,
                                           float cornerRadiusPx) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        float p = Math.max(0f, Math.min(1f, progress));
        View surface = activity.findViewById(R.id.app_surface);
        if (surface != null) {
            int w = surface.getWidth();
            int h = surface.getHeight();
            if (w <= 0 || h <= 0) return;
            float scale = 1f - (1f - DRAWER_FINAL_SCALE) * p;
            surface.setPivotX(sheetAtLeft ? 0f : w);
            surface.setPivotY(h * 0.5f);
            surface.setScaleX(scale);
            surface.setScaleY(scale);
            float direction = sheetAtLeft ? 1f : -1f;
            surface.setTranslationX(direction * sheetWidth * p);
            if (surface instanceof AppSurfaceLayout) {
                // Once the drawer starts moving, the app card is already rounded (no
                // progressive corner morph). Compensate for scale so the visible radius
                // stays constant at cornerRadiusPx in screen pixels.
                float corner = p > 0.0001f ? cornerRadiusPx : 0f;
                ((AppSurfaceLayout) surface).setCornerRadiusPx(
                        corner / Math.max(0.001f, scale));
            }
            return;
        }
        // Fallback for hosts without the wrapped app surface (e.g. Wear).
        View fragmentContainer = activity.findViewById(R.id.fragment_container);
        View navContainer = activity.findViewById(R.id.nav_container);
        float direction = sheetAtLeft ? 1f : -1f;
        float tx = direction * sheetWidth * p;
        if (fragmentContainer != null) fragmentContainer.setTranslationX(tx);
        if (navContainer != null) navContainer.setTranslationX(tx);
    }

    private static void applyDrawerProgressFor(DrawerSideSheetDialog drawer,
                                               Activity activity, float progress) {
        if (drawer != sActiveDrawer) return;
        applyDrawerProgress(activity, progress, drawer.isSheetAtLeft(),
                drawer.getPanelWidth(), drawer.getCornerRadiusPx());
    }

    private static void activateDrawer(DrawerSideSheetDialog drawer, Activity activity) {
        if (sActiveDrawer != null && sActiveDrawer != drawer) {
            sActiveDrawer.ensureSurfaceReset();
        }
        sActiveDrawer = drawer;
        sActiveDrawerActivity = activity;
    }

    private static void deactivateDrawer(DrawerSideSheetDialog drawer) {
        if (drawer == sActiveDrawer) {
            applyDrawerProgress(sActiveDrawerActivity, 0f, drawer.isSheetAtLeft(),
                    drawer.getPanelWidth(), drawer.getCornerRadiusPx());
            sActiveDrawer = null;
            sActiveDrawerActivity = null;
        }
    }

    /**
     * Full-screen transparent AppCompat dialog that hosts a sidebar fragment view.
     * Draws its own animated scrim + sliding rounded panel and coordinates the app
     * surface underneath through {@link SideSheet#applyDrawerProgress}.
     */
    public static final class DrawerSideSheetDialog extends AppCompatDialog {

        private final boolean sheetAtLeft;
        private final int panelWidth;
        private final float cornerRadiusPx;

        private FrameLayout drawerRoot;
        private BackdropView backdrop;
        private FrameLayout panel;
        private View content;

        private Runnable closeRequest;
        private ValueAnimator animator;
        private Activity activity;
        private float progress = 0f;
        private boolean openingStarted = false;
        private boolean closing = false;
        private boolean finishedClosing = false;
        private boolean interactiveMode = false;
        private boolean watchOnlyWindow = false;
        private boolean suppressCloseHaptic = false;
        // Smoothed live follower for swipe-open: receives the finger's target progress
        // and glides toward it frame-by-frame (skipping the first frame so the panel
        // always enters from the edge instead of popping in at a percentage).
        private float interactiveTarget = 0f;
        private boolean followerRunning = false;
        private boolean followerSkipFirstFrame = false;

        // Finger-driven horizontal close gesture while the drawer is open. Only horizontal
        // drags toward the closed edge scrub the drawer; vertical swipes never close it.
        private final int closeTouchSlop;
        private boolean closeGestureCandidate = false;
        private boolean closeGestureActive = false;
        private boolean closeGestureFromPanel = false;
        private boolean closeGestureRejected = false;
        private float closeGestureDownX = 0f;
        private float closeGestureDownY = 0f;
        private VelocityTracker closeGestureVelocity;

        private final Choreographer.FrameCallback interactiveFollowerCallback =
                new Choreographer.FrameCallback() {
                    @Override
                    public void doFrame(long frameTimeNanos) {
                        if (!interactiveMode || closing || finishedClosing) {
                            followerRunning = false;
                            return;
                        }
                        if (followerSkipFirstFrame) {
                            // Let the first drawn frame land at the edge (progress 0);
                            // start gliding on the next frame so inflation/layout lag can
                            // never appear as an instantaneous jump to a percentage.
                            followerSkipFirstFrame = false;
                            Choreographer.getInstance().postFrameCallback(this);
                            return;
                        }
                        float target = clamp01(interactiveTarget);
                        float diff = target - progress;
                        if (Math.abs(diff) < 0.0005f) {
                            setProgress(target);
                            followerRunning = false;
                            return;
                        }
                        float step = diff * 0.42f;
                        float maxStep = 0.06f;
                        if (step > maxStep) step = maxStep;
                        else if (step < -maxStep) step = -maxStep;
                        setProgress(progress + step);
                        Choreographer.getInstance().postFrameCallback(this);
                    }
                };

        DrawerSideSheetDialog(@NonNull Context context, boolean startEdge, boolean watchOnly) {
            super(context, R.style.FadCamDrawerDialogTheme);
            this.activity = findActivity(context);
            this.watchOnlyWindow = watchOnly;
            boolean rtl = context.getResources().getConfiguration().getLayoutDirection()
                    == View.LAYOUT_DIRECTION_RTL;
            this.sheetAtLeft = startEdge ? !rtl : rtl;
            this.panelWidth = resolveDrawerPanelWidth(context);
            this.cornerRadiusPx = context.getResources().getDimension(R.dimen.fad_corner_radius);
            this.closeTouchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
            supportRequestWindowFeature(Window.FEATURE_NO_TITLE);
            configureWindow(getWindow());
            getOnBackPressedDispatcher().addCallback(
                    new OnBackPressedCallback(true) {
                        @Override
                        public void handleOnBackPressed() {
                            requestCloseFromOutside();
                        }
                    });
        }

        public boolean isSheetAtLeft() {
            return sheetAtLeft;
        }

        public int getPanelWidth() {
            return panelWidth;
        }

        public float getCornerRadiusPx() {
            return cornerRadiusPx;
        }

        public void setCloseRequest(@Nullable Runnable closeRequest) {
            this.closeRequest = closeRequest;
        }

        boolean hasFinishedClosing() {
            return finishedClosing;
        }

        public boolean isInteractiveMode() {
            return interactiveMode;
        }

        boolean consumeSuppressCloseHaptic() {
            boolean suppress = suppressCloseHaptic;
            suppressCloseHaptic = false;
            return suppress;
        }

        @Override
        public void setContentView(View view) {
            if (drawerRoot != null) {
                super.setContentView(view);
                return;
            }
            content = view;
            Context context = getContext();
            drawerRoot = new FrameLayout(context);
            drawerRoot.setLayoutParams(new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
            drawerRoot.setClipChildren(false);
            drawerRoot.setBackgroundColor(Color.TRANSPARENT);

            backdrop = new BackdropView(context);
            backdrop.setClickable(true);
            drawerRoot.addView(backdrop, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
            backdrop.setOnClickListener(v -> requestCloseFromOutside());

            // Full-height rectangular sidebar (no rounded corners): the backdrop
            // paints the same surface colour across the top/bottom margins around
            // the scaled app card so the whole drawer reads as one part.
            panel = new FrameLayout(context);
            panel.setClickable(true);
            panel.setFocusable(false);
            panel.setBackgroundColor(Color.TRANSPARENT);
            FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(
                    panelWidth, ViewGroup.LayoutParams.MATCH_PARENT);
            plp.gravity = Gravity.TOP | (sheetAtLeft ? Gravity.LEFT : Gravity.RIGHT);
            drawerRoot.addView(panel, plp);

            panel.addView(content, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
            panel.setTranslationX(panelTranslationFor(0f));
            super.setContentView(drawerRoot);
        }

        public void startOpen(@NonNull Activity host) {
            if (openingStarted) return;
            stopInteractiveFollower();
            openingStarted = true;
            closing = false;
            finishedClosing = false;
            interactiveMode = false;
            suppressCloseHaptic = false;
            setWatchOnlyWindow(false);
            activity = host;
            activateDrawer(this, host);
            setProgress(0f);
            animateProgress(0f, 1f, DRAWER_OPEN_MS, null);
        }

        /** Begins a live finger-driven open from the edge. */
        public void startInteractive(@NonNull Activity host, float initialProgress) {
            if (openingStarted) {
                setInteractiveProgress(initialProgress);
                return;
            }
            openingStarted = true;
            closing = false;
            finishedClosing = false;
            interactiveMode = true;
            suppressCloseHaptic = false;
            activity = host;
            activateDrawer(this, host);
            interactiveTarget = clamp01(initialProgress);
            // Always start graphically at the edge; the follower glides to the target.
            setProgress(0f);
            startInteractiveFollower(true);
        }

        /** Sets the finger target; the frame follower smoothly tracks it 1:1. */
        public void setInteractiveProgress(float progressTarget) {
            if (!interactiveMode || closing || finishedClosing) return;
            interactiveTarget = clamp01(progressTarget);
            startInteractiveFollower(false);
        }

        public void commitInteractive(@Nullable Activity host) {
            if (!interactiveMode) return;
            interactiveMode = false;
            stopInteractiveFollower();
            suppressCloseHaptic = false;
            if (host != null) {
                try {
                    com.fadcam.Utils.vibrateSidebarOpenClose(host);
                } catch (Throwable ignored) {
                }
            }
            float from = progress;
            if (from >= 0.999f) {
                setProgress(1f);
                setWatchOnlyWindow(false);
                return;
            }
            long duration = Math.max(240L,
                    Math.round(DRAWER_OPEN_MS * Math.max(0.35f, 1f - from)));
            animateProgress(from, 1f, duration, () -> {
                if (!closing) {
                    setProgress(1f);
                    setWatchOnlyWindow(false);
                }
            });
        }

        public void cancelInteractive() {
            if (!interactiveMode || closing || finishedClosing) return;
            interactiveMode = false;
            stopInteractiveFollower();
            suppressCloseHaptic = true;
            if (closeRequest != null) {
                closeRequest.run();
            } else if (!beginClose(this::dismissDirect)) {
                dismissDirect();
            }
        }

        private void startInteractiveFollower(boolean skipFirstFrame) {
            if (skipFirstFrame) followerSkipFirstFrame = true;
            if (followerRunning) return;
            followerRunning = true;
            Choreographer.getInstance().postFrameCallback(interactiveFollowerCallback);
        }

        private void stopInteractiveFollower() {
            followerRunning = false;
            followerSkipFirstFrame = false;
            try {
                Choreographer.getInstance().removeFrameCallback(interactiveFollowerCallback);
            } catch (Throwable ignored) {
            }
        }

        @Override
        public boolean dispatchTouchEvent(@NonNull MotionEvent ev) {
            final int action = ev.getActionMasked();
            if (closeGestureActive) {
                handleCloseGesture(ev, action);
                return true;
            }
            if (!openingStarted || closing || finishedClosing || interactiveMode
                    || watchOnlyWindow || animator != null || progress < 0.995f) {
                return super.dispatchTouchEvent(ev);
            }
            if (action == MotionEvent.ACTION_DOWN) {
                resetCloseGestureCandidate();
                if (ev.getPointerCount() != 1) {
                    return super.dispatchTouchEvent(ev);
                }
                closeGestureDownX = ev.getRawX();
                closeGestureDownY = ev.getRawY();
                closeGestureFromPanel = isPointInsidePanel(closeGestureDownX, closeGestureDownY);
                closeGestureCandidate = true;
                closeGestureVelocity = VelocityTracker.obtain();
                closeGestureVelocity.addMovement(ev);
                // Touches inside the panel go to the content immediately (taps, scrolling);
                // touches outside are handled here so a swipe can never fire the backdrop
                // click on release.
                return closeGestureFromPanel ? super.dispatchTouchEvent(ev) : true;
            }
            if (!closeGestureCandidate) {
                return super.dispatchTouchEvent(ev);
            }
            if (closeGestureRejected) {
                if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    resetCloseGestureCandidate();
                }
                return true;
            }
            if (closeGestureVelocity != null) closeGestureVelocity.addMovement(ev);
            switch (action) {
                case MotionEvent.ACTION_MOVE: {
                    if (ev.getPointerCount() > 1) {
                        resetCloseGestureCandidate();
                        return closeGestureFromPanel ? super.dispatchTouchEvent(ev) : true;
                    }
                    float dx = ev.getRawX() - closeGestureDownX;
                    float dy = ev.getRawY() - closeGestureDownY;
                    float adx = Math.abs(dx);
                    float ady = Math.abs(dy);
                    if (adx <= closeTouchSlop && ady <= closeTouchSlop) {
                        return closeGestureFromPanel ? super.dispatchTouchEvent(ev) : true;
                    }
                    boolean horizontal = adx > ady;
                    if (horizontal) {
                        float closeDir = sheetAtLeft ? -1f : 1f;
                        if (dx * closeDir > 0f) {
                            claimCloseGesture(ev);
                            return true;
                        }
                    }
                    // Vertical swipes (and horizontal drags away from the closed edge)
                    // never close the drawer. Inside the panel they belong to the content
                    // (scroll/tap); outside they are ignored without triggering a tap.
                    if (closeGestureFromPanel) {
                        resetCloseGestureCandidate();
                        return super.dispatchTouchEvent(ev);
                    }
                    closeGestureRejected = true;
                    recycleCloseGestureVelocity();
                    return true;
                }
                case MotionEvent.ACTION_UP: {
                    boolean fromPanel = closeGestureFromPanel;
                    boolean tap = !fromPanel
                            && Math.abs(ev.getRawX() - closeGestureDownX) <= closeTouchSlop
                            && Math.abs(ev.getRawY() - closeGestureDownY) <= closeTouchSlop;
                    resetCloseGestureCandidate();
                    if (fromPanel) return super.dispatchTouchEvent(ev);
                    if (tap) requestCloseFromOutside();
                    return true;
                }
                case MotionEvent.ACTION_CANCEL:
                    resetCloseGestureCandidate();
                    return closeGestureFromPanel ? super.dispatchTouchEvent(ev) : true;
                default:
                    return true;
            }
        }

        private void claimCloseGesture(@NonNull MotionEvent ev) {
            closeGestureCandidate = false;
            closeGestureActive = true;
            cancelAnimator();
            stopInteractiveFollower();
            interactiveMode = false;
            suppressCloseHaptic = false;
            if (closeGestureFromPanel) {
                View target = content != null ? content : panel;
                if (target != null) {
                    try {
                        MotionEvent cancel = MotionEvent.obtain(ev);
                        cancel.setAction(MotionEvent.ACTION_CANCEL);
                        target.dispatchTouchEvent(cancel);
                        cancel.recycle();
                    } catch (Throwable ignored) {
                    }
                }
            }
            updateCloseGestureProgress(ev);
        }

        private void handleCloseGesture(@NonNull MotionEvent ev, int action) {
            if (closeGestureVelocity != null) closeGestureVelocity.addMovement(ev);
            switch (action) {
                case MotionEvent.ACTION_MOVE: {
                    if (ev.getPointerCount() > 1) {
                        settleCloseGestureOpen();
                        return;
                    }
                    updateCloseGestureProgress(ev);
                    break;
                }
                case MotionEvent.ACTION_UP: {
                    float dx = ev.getRawX() - closeGestureDownX;
                    float closeDir = sheetAtLeft ? -1f : 1f;
                    float dragFraction = clamp01(Math.max(0f, dx * closeDir - closeTouchSlop)
                            / Math.max(1f, panelWidth));
                    float signedVelocity = 0f;
                    if (closeGestureVelocity != null) {
                        closeGestureVelocity.addMovement(ev);
                        closeGestureVelocity.computeCurrentVelocity(1000);
                        float vx = closeGestureVelocity.getXVelocity();
                        if (!Float.isNaN(vx)) signedVelocity = closeDir * vx;
                    }
                    boolean commit = dragFraction >= 0.30f
                            || (signedVelocity > 900f && dragFraction > 0.04f);
                    if (commit) {
                        commitCloseGesture();
                    } else {
                        settleCloseGestureOpen();
                    }
                    break;
                }
                case MotionEvent.ACTION_CANCEL:
                    settleCloseGestureOpen();
                    break;
                default:
                    break;
            }
        }

        private void updateCloseGestureProgress(@NonNull MotionEvent ev) {
            float dx = ev.getRawX() - closeGestureDownX;
            float closeDir = sheetAtLeft ? -1f : 1f;
            float dragFraction = clamp01(Math.max(0f, dx * closeDir - closeTouchSlop)
                    / Math.max(1f, panelWidth));
            setProgress(1f - dragFraction);
        }

        private void commitCloseGesture() {
            closeGestureActive = false;
            recycleCloseGestureVelocity();
            if (closeRequest != null) {
                closeRequest.run();
            } else if (!beginClose(this::dismissDirect)) {
                dismissDirect();
            }
        }

        private void settleCloseGestureOpen() {
            closeGestureActive = false;
            recycleCloseGestureVelocity();
            float from = progress;
            if (from >= 0.999f) {
                setProgress(1f);
                return;
            }
            long duration = Math.max(180L, Math.round(260f * (1f - from)));
            animateProgress(from, 1f, duration, () -> {
                if (!closing) setProgress(1f);
            });
        }

        private void resetCloseGestureCandidate() {
            closeGestureCandidate = false;
            closeGestureRejected = false;
            recycleCloseGestureVelocity();
        }

        private void recycleCloseGestureVelocity() {
            if (closeGestureVelocity != null) {
                closeGestureVelocity.recycle();
                closeGestureVelocity = null;
            }
        }

        private boolean isPointInsidePanel(float rawX, float rawY) {
            if (panel == null) return false;
            int[] loc = new int[2];
            panel.getLocationOnScreen(loc);
            return rawX >= loc[0] && rawX <= loc[0] + panel.getWidth()
                    && rawY >= loc[1] && rawY <= loc[1] + panel.getHeight();
        }

        private void setWatchOnlyWindow(boolean watchOnly) {
            if (watchOnlyWindow == watchOnly) return;
            watchOnlyWindow = watchOnly;
            Window window = getWindow();
            if (window == null) return;
            try {
                WindowManager.LayoutParams lp = window.getAttributes();
                if (watchOnly) {
                    lp.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
                } else {
                    lp.flags &= ~(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
                }
                window.setAttributes(lp);
            } catch (Throwable ignored) {
            }
        }

        public boolean beginClose(@NonNull Runnable dismissAction) {
            if (closing) return true;
            if (activity == null) activity = findActivity(getContext());
            if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
                deactivateDrawer(this);
                return false;
            }
            closing = true;
            cancelAnimator();
            stopInteractiveFollower();
            interactiveMode = false;
            float from = progress;
            if (from <= 0.001f) {
                setProgress(0f);
                deactivateDrawer(this);
                dismissAction.run();
                return true;
            }
            long duration = Math.max(240L, Math.round(DRAWER_CLOSE_MS * Math.max(0.45f, from)));
            animateProgress(from, 0f, duration, () -> {
                closing = false;
                finishedClosing = true;
                setProgress(0f);
                deactivateDrawer(this);
                dismissAction.run();
            });
            return true;
        }

        private void requestCloseFromOutside() {
            if (closing || finishedClosing) return;
            if (closeRequest != null) {
                closeRequest.run();
            } else {
                if (!beginClose(this::dismissDirect)) {
                    dismissDirect();
                }
            }
        }

        private void dismissDirect() {
            super.dismiss();
        }

        private void cancelDirect() {
            super.cancel();
        }

        @Override
        public void cancel() {
            if (closing) return;
            if (closeRequest != null) {
                closeRequest.run();
            } else if (!beginClose(this::cancelDirect)) {
                super.cancel();
            }
        }

        @Override
        public void onBackPressed() {
            requestCloseFromOutside();
        }

        @Override
        public void dismiss() {
            cancelAnimator();
            stopInteractiveFollower();
            interactiveMode = false;
            ensureSurfaceResetInternal();
            super.dismiss();
        }

        void ensureSurfaceReset() {
            cancelAnimator();
            stopInteractiveFollower();
            interactiveMode = false;
            ensureSurfaceResetInternal();
        }

        private void ensureSurfaceResetInternal() {
            // Only reset the activity surface while this dialog owns it; a newer drawer
            // may already have taken over the transform.
            if (activity != null && this == sActiveDrawer) {
                setProgress(0f);
            }
            if (this == sActiveDrawer || sActiveDrawer == null) {
                deactivateDrawer(this);
            }
            closing = false;
            finishedClosing = true;
        }

        private void animateProgress(float from, float to, long duration,
                                     @Nullable Runnable endAction) {
            cancelAnimator();
            ValueAnimator anim = ValueAnimator.ofFloat(from, to);
            anim.setDuration(duration);
            anim.setInterpolator(new FastOutSlowInInterpolator());
            anim.addUpdateListener(a -> setProgress((float) a.getAnimatedValue()));
            anim.addListener(new AnimatorListenerAdapter() {
                private boolean cancelled;
                @Override
                public void onAnimationCancel(Animator animation) {
                    cancelled = true;
                }
                @Override
                public void onAnimationEnd(Animator animation) {
                    if (animator != animation) return;
                    animator = null;
                    if (cancelled) return;
                    if (endAction != null) endAction.run();
                }
            });
            animator = anim;
            anim.start();
        }

        private void cancelAnimator() {
            if (animator != null) {
                ValueAnimator running = animator;
                animator = null;
                running.cancel();
            }
        }

        private void setProgress(float p) {
            progress = Math.max(0f, Math.min(1f, p));
            if (panel != null) {
                panel.setTranslationX(panelTranslationFor(progress));
            }
            if (backdrop != null) {
                backdrop.setDrawerState(progress, sheetAtLeft, panelWidth, cornerRadiusPx);
            }
            if (activity != null) {
                applyDrawerProgressFor(this, activity, progress);
            }
        }

        private float panelTranslationFor(float p) {
            float hidden = panelWidth * (1f - p);
            return sheetAtLeft ? -hidden : hidden;
        }

        @Override
        public void onAttachedToWindow() {
            super.onAttachedToWindow();
            configureWindow(getWindow());
            Window window = getWindow();
            if (window != null) {
                try {
                    ImmersiveMode.applyToWindow(window);
                } catch (Throwable ignored) {
                }
                View decor = window.getDecorView();
                if (decor != null) {
                    decor.post(() -> configureWindow(getWindow()));
                }
            }
        }

        /**
         * Full-screen translucent backdrop: paints the sidebar surface colour everywhere
         * outside the scaled app-card cut-out (so top/bottom margins and the sidebar panel
         * are one continuous surface) and a soft black scrim only inside the cut-out so
         * the app card remains visible underneath, dimmed.
         */
        private static final class BackdropView extends View {
            private static final int SURFACE_COLOR = Color.rgb(15, 15, 15);

            private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Path holePath = new Path();
            private final Path outsidePath = new Path();
            private float progress;
            private boolean sheetAtLeft;
            private int panelWidth;
            private float cornerRadiusPx;

            BackdropView(@NonNull Context context) {
                super(context);
                setWillNotDraw(false);
            }

            void setDrawerState(float progress, boolean sheetAtLeft,
                                int panelWidth, float cornerRadiusPx) {
                this.progress = clamp01(progress);
                this.sheetAtLeft = sheetAtLeft;
                this.panelWidth = panelWidth;
                this.cornerRadiusPx = cornerRadiusPx;
                invalidate();
            }

            @Override
            protected void onDraw(@NonNull Canvas canvas) {
                float p = progress;
                if (p <= 0.001f) return;
                int w = getWidth();
                int h = getHeight();
                if (w <= 0 || h <= 0) return;
                float scale = 1f - (1f - DRAWER_FINAL_SCALE) * p;
                float radius = Math.max(0f, cornerRadiusPx);
                float top = h * (1f - scale) * 0.5f;
                float bottom = h - top;
                float left;
                float right;
                if (sheetAtLeft) {
                    left = panelWidth * p;
                    right = w + radius * 2f + 2f;
                } else {
                    left = -radius * 2f - 2f;
                    right = w - panelWidth * p;
                }
                holePath.reset();
                holePath.addRoundRect(left, top, right, bottom,
                        radius, radius, Path.Direction.CW);

                outsidePath.reset();
                outsidePath.setFillType(Path.FillType.EVEN_ODD);
                outsidePath.addRect(0f, 0f, w, h, Path.Direction.CW);
                outsidePath.addRoundRect(left, top, right, bottom,
                        radius, radius, Path.Direction.CW);
                paint.setColor(SURFACE_COLOR);
                paint.setAlpha(255);
                int save = canvas.save();
                canvas.clipPath(outsidePath);
                canvas.drawRect(0f, 0f, w, h, paint);
                canvas.restoreToCount(save);

                float scrimAlpha = DRAWER_SCRIM_ALPHA * p;
                if (scrimAlpha > 0f) {
                    paint.setColor(Color.BLACK);
                    paint.setAlpha(Math.round(255f * scrimAlpha));
                    save = canvas.save();
                    canvas.clipPath(holePath);
                    canvas.drawRect(0f, 0f, w, h, paint);
                    canvas.restoreToCount(save);
                }
            }
        }

        private void configureWindow(@Nullable Window window) {
            if (window == null) return;
            try {
                window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
                window.setDimAmount(0f);
                window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
                window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
                if (watchOnlyWindow) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
                }
                window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT);
                window.setGravity(Gravity.CENTER);
                WindowCompat.setDecorFitsSystemWindows(window, false);
                View decor = window.getDecorView();
                if (decor != null) decor.setPadding(0, 0, 0, 0);
                com.fadcam.util.SystemBarUtil.setStatusBarColor(window, Color.TRANSPARENT);
                com.fadcam.util.SystemBarUtil.setNavigationBarColor(window, Color.TRANSPARENT);
                boolean lightTheme = false;
                try {
                    lightTheme = com.fadcam.theme.FadCamThemeRegistry
                            .current(window.getContext()).isLightTheme();
                } catch (Throwable ignored) {
                }
                com.fadcam.util.SystemBarUtil.setStatusBarIconsLight(window, false);
                com.fadcam.util.SystemBarUtil.setNavigationBarIconsLight(window, lightTheme);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    window.setNavigationBarContrastEnforced(false);
                    window.setStatusBarContrastEnforced(false);
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private static Activity findActivity(@Nullable Context context) {
        Context c = context;
        while (c instanceof ContextWrapper) {
            if (c instanceof Activity) return (Activity) c;
            c = ((ContextWrapper) c).getBaseContext();
        }
        return null;
    }

    /* ---------------------------------------------------------------------
     * Landscape bottom-sheet side panels (existing behaviour)
     * ------------------------------------------------------------------- */

    public static boolean isLandscape(Context context) {
        return context != null
                && context.getResources().getConfiguration().orientation
                == Configuration.ORIENTATION_LANDSCAPE;
    }

    /**
     * Applies the side-sheet window to a dialog when the device is in landscape.
     * Safe to call for any dialog; only {@link BottomSheetDialog} instances are changed.
     */
    public static void applyIfLandscape(@Nullable Dialog dialog) {
        if (!(dialog instanceof BottomSheetDialog)) return;
        if (dialog.getWindow() == null) return;
        if (!isLandscape(dialog.getContext())) return;
        if (!dialog.isShowing()) {
            apply((BottomSheetDialog) dialog, false);
            return;
        }
        final View decor = dialog.getWindow().getDecorView();
        if (decor == null) return;
        decor.post(() -> apply((BottomSheetDialog) dialog, true));
    }

    private static void apply(BottomSheetDialog dialog, boolean animateIn) {
        Window window = dialog.getWindow();
        if (window == null) return;
        Context context = dialog.getContext();
        if (!isLandscape(context)) return;

        DisplayMetrics dm = context.getResources().getDisplayMetrics();
        int desired = Math.round(dm.widthPixels * WIDTH_FRACTION);
        int width = Math.max(dp(context, MIN_WIDTH_DP),
                Math.min(desired, dp(context, MAX_WIDTH_DP)));

        window.setGravity(Gravity.END);
        window.setLayout(width, ViewGroup.LayoutParams.MATCH_PARENT);
        window.setDimAmount(0.45f);
        window.setWindowAnimations(R.style.FadCamSideSheetAnimation);

        View sheet = dialog.findViewById(
                com.google.android.material.R.id.design_bottom_sheet);
        if (sheet == null) return;

        ViewGroup.LayoutParams lp = sheet.getLayoutParams();
        lp.width = ViewGroup.LayoutParams.MATCH_PARENT;
        lp.height = ViewGroup.LayoutParams.MATCH_PARENT;
        if (lp instanceof FrameLayout.LayoutParams) {
            ((FrameLayout.LayoutParams) lp).gravity = Gravity.END;
        }
        sheet.setLayoutParams(lp);

        BottomSheetBehavior<View> behavior = BottomSheetBehavior.from(sheet);
        behavior.setFitToContents(false);
        behavior.setSkipCollapsed(true);
        behavior.setExpandedOffset(0);
        behavior.setPeekHeight(dm.heightPixels, true);
        behavior.setDraggable(false);
        behavior.setHideable(false);
        behavior.setState(BottomSheetBehavior.STATE_EXPANDED);

        ViewCompat.setOnApplyWindowInsetsListener(sheet, (v, insets) -> {
            Insets bars = insets.getInsets(
                    WindowInsetsCompat.Type.systemBars()
                            | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(v.getPaddingLeft(), v.getPaddingTop(), 0, bars.bottom);
            return insets;
        });
        ViewCompat.requestApplyInsets(sheet);

        final float hiddenOffset = width
                * (ViewCompat.getLayoutDirection(sheet) == ViewCompat.LAYOUT_DIRECTION_RTL
                ? -1f : 1f);
        if (!animateIn) {
            sheet.setTranslationX(hiddenOffset);
            sheet.setAlpha(0f);
        } else {
            sheet.setTranslationX(hiddenOffset);
            sheet.setAlpha(1f);
            sheet.animate()
                    .translationX(0f)
                    .setDuration(240L)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f))
                    .start();
        }
        com.fadcam.FLog.d("SideSheet", "landscape side sheet width=" + width
                + " height=match_parent animateIn=" + animateIn);
    }

    private static int dp(Context context, float value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    private static float clamp01(float value) {
        return Math.max(0f, Math.min(1f, value));
    }
}
