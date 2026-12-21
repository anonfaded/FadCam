package com.fadcam.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.SparseArray;
import android.view.PixelCopy;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.animation.DecelerateInterpolator;
import android.widget.ImageView;

import androidx.activity.BackEventCompat;
import androidx.annotation.NonNull;
import androidx.fragment.app.FragmentActivity;
import androidx.fragment.app.FragmentManager;

import com.fadcam.R;
import com.fadcam.ui.widgets.SwipeBackFrameLayout;
import com.fadcam.ui.widgets.SwipeBackShadowView;

import java.util.ArrayList;
import java.util.List;

/**
 * Drives the live swipe-back transition for full-screen overlay fragments (settings
 * sub-screens). The current page follows the finger in real time, revealing the live
 * screen underneath (root overlay) or a snapshot of the parent overlay (nested overlay).
 *
 * <p>Two input paths feed the same visual state machine:</p>
 * <ul>
 *   <li>AndroidX predictive back events ({@link BackEventCompat}) when the OS recognizes an
 *       edge back gesture; the system owns the gesture threshold and tells us progress.</li>
 *   <li>A raw left/right-edge touch fallback used when the OS does not intercept the edge
 *       (for example 3-button navigation), so the swipe works everywhere.</li>
 * </ul>
 */
public final class SwipeBackController {

    public static final int EDGE_LEFT = BackEventCompat.EDGE_LEFT;
    public static final int EDGE_RIGHT = BackEventCompat.EDGE_RIGHT;

    /** Distance fraction that commits a raw swipe-back. */
    private static final float RAW_COMMIT_FRACTION = 0.30f;
    /** Minimum fling speed (dp/s) that commits a short raw swipe. */
    private static final float RAW_COMMIT_FLING_DP = 320f;

    private final FragmentActivity activity;
    private final View overlayContainer;
    private final SwipeBackFrameLayout swipeBackHost;
    private final View previewLayer;
    private final ImageView previewImage;
    private final float swipeCornerRadiusPx;
    private final SwipeBackShadowView shadowView;
    private final ViewOutlineProvider originalOutlineProvider;
    /**
     * Suppresses only the platform's rectangular elevation shadow (alpha 0 keeps the
     * view's Z-order). The curved edge shadow is drawn by {@link SwipeBackShadowView}.
     */
    private final ViewOutlineProvider noShadowOutlineProvider = new ViewOutlineProvider() {
        @Override
        public void getOutline(View view, Outline outline) {
            outline.setRect(0, 0, view.getWidth(), view.getHeight());
            outline.setAlpha(0f);
        }
    };

    /** Bitmap snapshots of parent overlays, keyed by the overlay stack depth they belong to. */
    private final SparseArray<Bitmap> snapshots = new SparseArray<>();
    private final List<Bitmap> pendingRecycles = new ArrayList<>();
    private final FragmentManager.OnBackStackChangedListener backStackListener =
            this::onBackStackChanged;
    private final Runnable reapplyImmersiveRunnable = () -> applyImmersiveShell();

    private ValueAnimator animator;
    private boolean active;
    private boolean predictiveActive;
    private boolean settling;
    private boolean committing;
    private int activeEdge = EDGE_LEFT;
    private float activeStartTouchX;
    private float currentTranslation;
    private Bitmap shownPreviewBitmap;
    private boolean usingPreview;
    private boolean released;

    public SwipeBackController(@NonNull FragmentActivity activity) {
        this.activity = activity;
        overlayContainer = activity.findViewById(R.id.overlay_fragment_container);
        swipeBackHost = overlayContainer instanceof SwipeBackFrameLayout
                ? (SwipeBackFrameLayout) overlayContainer : null;
        swipeCornerRadiusPx = activity.getResources().getDimension(R.dimen.fad_corner_radius);
        originalOutlineProvider = overlayContainer != null
                ? overlayContainer.getOutlineProvider() : ViewOutlineProvider.BACKGROUND;
        previewLayer = activity.findViewById(R.id.swipe_back_preview_layer);
        previewImage = activity.findViewById(R.id.swipe_back_preview_image);
        shadowView = activity.findViewById(R.id.swipe_back_shadow);
        activity.getSupportFragmentManager().addOnBackStackChangedListener(backStackListener);
    }

    // ── Overlay snapshot lifecycle ──────────────────────────────────────────

    /** Clears stale snapshots when a root overlay screen (first level) is shown. */
    public void clearSnapshotsForRootShow() {
        clearSnapshots();
    }

    /**
     * Captures the current overlay page as the underlay snapshot for a nested page.
     * On API 26+ the capture uses PixelCopy so the main thread never rasterizes the
     * whole screen; {@code onReady} runs on the main thread when the transaction can
     * proceed. Returns true when the capture is asynchronous and the caller must defer
     * the fragment transaction; false when no async capture was started.
     */
    public boolean captureSnapshotForNestedOverlayAsync(Runnable onReady) {
        if (overlayContainer == null || released) return false;
        FragmentManager fm = activity.getSupportFragmentManager();
        final int depth = fm.getBackStackEntryCount();
        if (overlayContainer.getVisibility() != View.VISIBLE || depth <= 0) return false;
        int width = overlayContainer.getWidth();
        int height = overlayContainer.getHeight();
        if (width <= 0 || height <= 0) return false;

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            captureSnapshotSync(depth, width, height);
            return false;
        }
        final Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        try {
            PixelCopy.request(activity.getWindow(), bitmap, result -> {
                if (released) {
                    bitmap.recycle();
                    return;
                }
                if (result == PixelCopy.SUCCESS) {
                    storeSnapshot(depth, bitmap);
                } else {
                    bitmap.recycle();
                }
                if (onReady != null) onReady.run();
            }, new Handler(Looper.getMainLooper()));
            return true;
        } catch (Throwable t) {
            bitmap.recycle();
            com.fadcam.FLog.w("SwipeBack", "PixelCopy snapshot failed: " + t.getMessage());
            return false;
        }
    }

    private void captureSnapshotSync(int depth, int width, int height) {
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        overlayContainer.draw(canvas);
        storeSnapshot(depth, bitmap);
    }

    private void storeSnapshot(int depth, Bitmap bitmap) {
        pruneSnapshots(depth);
        Bitmap previous = snapshots.get(depth);
        snapshots.put(depth, bitmap);
        if (previous != null) recycleWhenHidden(previous);
    }

    private void onBackStackChanged() {
        FragmentManager fm = activity.getSupportFragmentManager();
        pruneSnapshots(fm.getBackStackEntryCount());
    }

    /** Keeps only snapshots whose parent depth is still below the current overlay depth. */
    private void pruneSnapshots(int currentDepth) {
        for (int i = snapshots.size() - 1; i >= 0; i--) {
            int parentDepth = snapshots.keyAt(i);
            if (parentDepth >= currentDepth) {
                Bitmap bitmap = snapshots.valueAt(i);
                snapshots.removeAt(i);
                recycleWhenHidden(bitmap);
            }
        }
    }

    private void clearSnapshots() {
        pruneSnapshots(0);
    }

    private void recycleWhenHidden(Bitmap bitmap) {
        if (bitmap == null || bitmap.isRecycled()) return;
        if (usingPreview && bitmap == shownPreviewBitmap) {
            pendingRecycles.add(bitmap);
        } else {
            bitmap.recycle();
        }
    }

    private void recyclePending() {
        for (int i = pendingRecycles.size() - 1; i >= 0; i--) {
            Bitmap bitmap = pendingRecycles.remove(i);
            if (bitmap != null && !bitmap.isRecycled()) bitmap.recycle();
        }
    }

    // ── Predictive back (system edge gesture) ───────────────────────────────

    public void onPredictiveStarted(@NonNull BackEventCompat event, boolean eligible) {
        if (committing) return;
        // Back is directional: in LTR it comes from the left edge dragging right; in
        // RTL it is mirrored. Ignore the opposite edge so a swipe from the wrong side
        // cannot dismiss an overlay.
        boolean allowedEdge = eligible && event.getSwipeEdge() == allowedBackEdge();
        if (!allowedEdge) {
            if (!active && settling) {
                stopAnimator();
                settling = false;
                resetTransientVisuals();
            }
            active = false;
            predictiveActive = false;
            return;
        }
        beginSwipe(allowedBackEdge(), event.getTouchX(), true);
    }

    /** The single edge from which a back swipe may start for the current layout direction. */
    private int allowedBackEdge() {
        android.view.View decor = activity.getWindow() != null
                ? activity.getWindow().peekDecorView() : null;
        boolean rtl = decor != null
                && decor.getLayoutDirection() == android.view.View.LAYOUT_DIRECTION_RTL;
        return rtl ? EDGE_RIGHT : EDGE_LEFT;
    }

    public void onPredictiveProgressed(@NonNull BackEventCompat event) {
        if (!active || !predictiveActive) return;
        updateSwipeFromTouch(event.getTouchX());
    }

    public void onPredictiveCancelled() {
        if (!active || !predictiveActive) return;
        active = false;
        predictiveActive = false;
        settleCancel();
    }

    /**
     * Called when the system commits a predictive back gesture. Returns true when this
     * controller owns the exit animation and will invoke {@code onCommit} when it finishes.
     */
    public boolean consumePredictiveCommit(Runnable onCommit) {
        if (!active || !predictiveActive) return false;
        active = false;
        predictiveActive = false;
        commitSlideOut(onCommit);
        return true;
    }

    // ── Raw edge swipe fallback ─────────────────────────────────────────────

    public boolean startRawSwipe(int edge, float startTouchX) {
        if (committing || settling || active) return false;
        if (edge != allowedBackEdge()) return false;
        if (overlayContainer == null || overlayContainer.getVisibility() != View.VISIBLE) {
            return false;
        }
        beginSwipe(edge, startTouchX, false);
        return active;
    }

    public void updateRawSwipe(float touchX) {
        if (!active || predictiveActive) return;
        updateSwipeFromTouch(touchX);
    }

    public void finishRawSwipe(float velocityX, Runnable onCommit) {
        if (!active || predictiveActive) return;
        active = false;
        predictiveActive = false;
        float width = getOverlayWidth();
        if (width <= 0) {
            resetTransientVisuals();
            return;
        }
        float fraction = Math.abs(currentTranslation) / width;
        float flingPxPerSec = RAW_COMMIT_FLING_DP
                * activity.getResources().getDisplayMetrics().density;
        boolean velocityCommits = activeEdge == EDGE_LEFT
                ? velocityX > flingPxPerSec
                : velocityX < -flingPxPerSec;
        boolean commits = fraction >= RAW_COMMIT_FRACTION
                || (fraction > 0.04f && velocityCommits);
        if (commits) {
            commitSlideOut(onCommit);
        } else {
            settleCancel();
        }
    }

    public void cancelRawSwipe() {
        if (!active || predictiveActive) return;
        active = false;
        predictiveActive = false;
        settleCancel();
    }

    public boolean isBusy() {
        return active || settling || committing;
    }

    // ── Transition state machine ────────────────────────────────────────────

    private void beginSwipe(int edge, float startTouchX, boolean predictive) {
        stopAnimator();
        settling = false;
        committing = false;
        resetTransientVisuals();

        if (overlayContainer == null) {
            active = false;
            predictiveActive = false;
            return;
        }
        active = true;
        predictiveActive = predictive;
        activeEdge = edge == EDGE_RIGHT ? EDGE_RIGHT : EDGE_LEFT;
        activeStartTouchX = startTouchX;
        currentTranslation = 0f;

        overlayContainer.animate().cancel();
        overlayContainer.setAlpha(1f);
        overlayContainer.setOutlineProvider(noShadowOutlineProvider);
        if (swipeBackHost != null) {
            swipeBackHost.setSwipeEdgeCorners(
                    swipeCornerRadiusPx, activeEdge == EDGE_LEFT);
        }
        keepImmersiveShell();
        prepareUnderlay();
        applyTranslation(0f);
    }

    private void prepareUnderlay() {
        FragmentManager fm = activity.getSupportFragmentManager();
        int depth = fm.getBackStackEntryCount();
        Bitmap snapshot = depth > 1 ? snapshots.get(depth - 1) : null;
        boolean showSnapshot = snapshot != null && !snapshot.isRecycled()
                && previewLayer != null && previewImage != null;
        if (showSnapshot) {
            previewImage.setImageBitmap(snapshot);
            previewLayer.setVisibility(View.VISIBLE);
            shownPreviewBitmap = snapshot;
            usingPreview = true;
        } else if (previewLayer != null) {
            previewLayer.setVisibility(View.GONE);
            usingPreview = false;
        }
    }

    private void updateSwipeFromTouch(float touchX) {
        float width = getOverlayWidth();
        if (width <= 0) return;
        float distance = activeEdge == EDGE_LEFT
                ? touchX - activeStartTouchX
                : activeStartTouchX - touchX;
        if (distance < 0f) distance = 0f;
        if (distance > width) distance = width;
        applyTranslation(activeEdge == EDGE_LEFT ? distance : -distance);
    }

    private void applyTranslation(float translation) {
        if (overlayContainer == null) return;
        float width = getOverlayWidth();
        float clamped = width > 0f
                ? Math.max(-width, Math.min(width, translation))
                : translation;
        currentTranslation = clamped;
        overlayContainer.setTranslationX(clamped);
        if (shadowView != null) {
            float height = getOverlayHeight();
            if (width > 0f && height > 0f) {
                shadowView.setVisibility(View.VISIBLE);
                shadowView.setShadowGeometry(clamped, width, height,
                        swipeCornerRadiusPx, activeEdge == EDGE_LEFT);
            }
        }
    }

    private void settleCancel() {
        settling = true;
        committing = false;
        float from = currentTranslation;
        float width = getOverlayWidth();
        if (Math.abs(from) < 1f || width <= 0f) {
            settling = false;
            resetTransientVisuals();
            restoreImmersiveAfterGesture();
            return;
        }
        float fraction = Math.min(1f, Math.abs(from) / width);
        long duration = Math.max(110L, Math.min(240L, (long) (110f + 130f * fraction)));
        animateTo(from, 0f, duration, false, null);
    }

    private void commitSlideOut(Runnable onCommit) {
        settling = true;
        committing = true;
        float width = getOverlayWidth();
        if (width <= 0f || overlayContainer == null) {
            settling = false;
            committing = false;
            if (onCommit != null) onCommit.run();
            resetTransientVisuals();
            restoreImmersiveAfterGesture();
            return;
        }
        float target = activeEdge == EDGE_LEFT ? width : -width;
        float remaining = Math.abs(target - currentTranslation);
        long duration = Math.max(100L,
                Math.min(260L, 100L + (long) (160f * remaining / width)));
        animateTo(currentTranslation, target, duration, true, onCommit);
    }

    private void animateTo(float from, float to, long duration, boolean commit,
                           Runnable onCommit) {
        stopAnimator();
        final ValueAnimator anim = ValueAnimator.ofFloat(from, to);
        anim.setDuration(duration);
        anim.setInterpolator(new DecelerateInterpolator(1.6f));
        anim.addUpdateListener(a -> applyTranslation((float) a.getAnimatedValue()));
        anim.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (animator != anim) return;
                animator = null;
                settling = false;
                boolean didCommit = committing;
                committing = false;
                if (didCommit && onCommit != null) {
                    onCommit.run();
                }
                resetTransientVisuals();
                restoreImmersiveAfterGesture();
            }
        });
        animator = anim;
        anim.start();
    }

    private void stopAnimator() {
        if (animator != null) {
            ValueAnimator running = animator;
            animator = null;
            running.cancel();
        }
    }

    private void resetTransientVisuals() {
        if (swipeBackHost != null) swipeBackHost.clearSwipeEdgeCorners();
        if (overlayContainer != null) {
            overlayContainer.setTranslationX(0f);
            overlayContainer.setOutlineProvider(originalOutlineProvider);
        }
        if (shadowView != null) {
            shadowView.clearShadow();
            shadowView.setVisibility(View.INVISIBLE);
        }
        if (previewLayer != null) previewLayer.setVisibility(View.GONE);
        if (previewImage != null) previewImage.setImageDrawable(null);
        shownPreviewBitmap = null;
        usingPreview = false;
        currentTranslation = 0f;
        activeEdge = EDGE_LEFT;
        activeStartTouchX = 0f;
        recyclePending();
    }

    private float getOverlayWidth() {
        if (overlayContainer != null && overlayContainer.getWidth() > 0) {
            return overlayContainer.getWidth();
        }
        return activity.getResources().getDisplayMetrics().widthPixels;
    }

    private float getOverlayHeight() {
        if (overlayContainer != null && overlayContainer.getHeight() > 0) {
            return overlayContainer.getHeight();
        }
        return activity.getResources().getDisplayMetrics().heightPixels;
    }

    /**
     * The shell is an immersive window (system bars hidden). Swiping from an edge can make
     * Android reveal its transient bars; re-assert the immersive state so they don't linger
     * after the swipe-back gesture ends.
     */
    private void keepImmersiveShell() {
        applyImmersiveShell();
    }

    private void applyImmersiveShell() {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        try {
            com.fadcam.ui.utils.ImmersiveMode.apply(activity);
        } catch (Throwable ignored) {
        }
    }

    /** Re-asserts the immersive shell now and once more after Android's transient-bar peek settles. */
    private void restoreImmersiveAfterGesture() {
        applyImmersiveShell();
        if (activity == null || released) return;
        try {
            View decor = activity.getWindow().peekDecorView();
            if (decor != null) {
                decor.removeCallbacks(reapplyImmersiveRunnable);
                decor.postDelayed(reapplyImmersiveRunnable, 320L);
            }
        } catch (Throwable ignored) {
        }
    }

    /** Frees snapshots and animation state when the host activity is destroyed. */
    public void release() {
        released = true;
        try {
            if (activity != null) {
                View decor = activity.getWindow().peekDecorView();
                if (decor != null) decor.removeCallbacks(reapplyImmersiveRunnable);
            }
        } catch (Throwable ignored) {
        }
        stopAnimator();
        settling = false;
        committing = false;
        active = false;
        predictiveActive = false;
        resetTransientVisuals();
        clearSnapshots();
        try {
            activity.getSupportFragmentManager()
                    .removeOnBackStackChangedListener(backStackListener);
        } catch (Exception ignored) {
        }
    }
}
