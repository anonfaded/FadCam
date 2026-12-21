package com.fadcam.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.res.Configuration;
import android.graphics.Color;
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
    private static final long DRAWER_OPEN_MS = 360L;
    private static final long DRAWER_CLOSE_MS = 300L;
    private static final float DRAWER_FINAL_SCALE = 0.95f;
    private static final float DRAWER_SCRIM_ALPHA = 0.36f;
    private static final float DRAWER_MAX_WIDTH_DP = 320f;
    private static final float DRAWER_MIN_WIDTH_DP = 240f;
    private static final float DRAWER_WIDTH_FRACTION = 0.65f;

    private static DrawerSideSheetDialog sActiveDrawer;
    private static Activity sActiveDrawerActivity;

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
        return new DrawerSideSheetDialog(context, startEdge);
    }

    /** Starts the synchronized drawer open motion once the dialog is showing. */
    public static void openDrawer(@Nullable Activity activity, @Nullable Dialog dialog) {
        if (activity == null || !(dialog instanceof DrawerSideSheetDialog)) return;
        ((DrawerSideSheetDialog) dialog).startOpen(activity);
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

    /** Adds system-bar/cutout padding to the sidebar's scroll container, not the sheet
     *  itself, so the rounded gradient background draws edge-to-edge while content
     *  stays below the status band and above the navigation bar. */
    public static void configureSidebarContent(@NonNull View rootScroll) {
        try {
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
                int left = base[0] + bars.left;
                int top = base[1] + bars.top;
                int right = base[2] + bars.right;
                int bottom = base[3] + bars.bottom;
                if (v.getPaddingLeft() != left || v.getPaddingTop() != top
                        || v.getPaddingRight() != right || v.getPaddingBottom() != bottom) {
                    v.setPadding(left, top, right, bottom);
                }
                return insets;
            });
            ViewCompat.requestApplyInsets(rootScroll);
        } catch (Throwable ignored) {
        }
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
                ((AppSurfaceLayout) surface).setCornerRadiusPx(cornerRadiusPx * p);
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
        private View scrim;
        private BottomRoundedFrameLayout panel;
        private View content;

        private Runnable closeRequest;
        private ValueAnimator animator;
        private Activity activity;
        private float progress = 0f;
        private boolean openingStarted = false;
        private boolean closing = false;
        private boolean finishedClosing = false;

        DrawerSideSheetDialog(@NonNull Context context, boolean startEdge) {
            super(context, R.style.FadCamDrawerDialogTheme);
            this.activity = findActivity(context);
            boolean rtl = context.getResources().getConfiguration().getLayoutDirection()
                    == View.LAYOUT_DIRECTION_RTL;
            this.sheetAtLeft = startEdge ? !rtl : rtl;
            DisplayMetrics dm = context.getResources().getDisplayMetrics();
            int maxWidth = dp(context, DRAWER_MAX_WIDTH_DP);
            int minWidth = dp(context, DRAWER_MIN_WIDTH_DP);
            int fractionWidth = Math.round(dm.widthPixels * DRAWER_WIDTH_FRACTION);
            int width = Math.max(minWidth, Math.min(fractionWidth, maxWidth));
            this.panelWidth = Math.max(1, Math.min(width, dm.widthPixels));
            this.cornerRadiusPx = context.getResources().getDimension(R.dimen.fad_corner_radius);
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

            scrim = new View(context);
            scrim.setBackgroundColor(Color.BLACK);
            scrim.setAlpha(0f);
            drawerRoot.addView(scrim, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
            scrim.setOnClickListener(v -> requestCloseFromOutside());

            panel = new BottomRoundedFrameLayout(context);
            panel.setClickable(true);
            panel.setFocusable(false);
            panel.setBackgroundColor(Color.TRANSPARENT);
            FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(
                    panelWidth, ViewGroup.LayoutParams.MATCH_PARENT);
            plp.gravity = Gravity.TOP | (sheetAtLeft ? Gravity.LEFT : Gravity.RIGHT);
            drawerRoot.addView(panel, plp);

            float outer = dp(context, 4f);
            float inner = dp(context, 24f);
            if (sheetAtLeft) {
                panel.setAllCornerRadii(outer, inner, inner, outer);
            } else {
                panel.setAllCornerRadii(inner, outer, outer, inner);
            }

            panel.addView(content, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
            panel.setTranslationX(panelTranslationFor(0f));
            super.setContentView(drawerRoot);
        }

        public void startOpen(@NonNull Activity host) {
            if (openingStarted) return;
            openingStarted = true;
            closing = false;
            finishedClosing = false;
            activity = host;
            activateDrawer(this, host);
            setProgress(0f);
            animateProgress(0f, 1f, DRAWER_OPEN_MS, null);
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
            float from = progress;
            if (from <= 0.001f) {
                setProgress(0f);
                deactivateDrawer(this);
                dismissAction.run();
                return true;
            }
            long duration = Math.max(140L, Math.round(DRAWER_CLOSE_MS * Math.max(0.35f, from)));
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
            ensureSurfaceResetInternal();
            super.dismiss();
        }

        void ensureSurfaceReset() {
            cancelAnimator();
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
            if (scrim != null) {
                scrim.setAlpha(DRAWER_SCRIM_ALPHA * progress);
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

        private void configureWindow(@Nullable Window window) {
            if (window == null) return;
            try {
                window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
                window.setDimAmount(0f);
                window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
                window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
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
}
