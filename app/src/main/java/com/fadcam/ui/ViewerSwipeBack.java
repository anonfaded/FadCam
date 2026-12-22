package com.fadcam.ui;

import android.app.Activity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;

import androidx.annotation.NonNull;

/**
 * In-app back-swipe recognizer for the full-screen photo and video viewers.
 *
 * <p>The system edge-back gesture only starts in the narrow OS gesture inset. A swipe
 * starting a little further in ("near the left side") used to navigate back but was
 * lost when the custom slide host was removed. This helper restores that near-edge
 * swipe while keeping the native reverse container transform as the close animation:
 * it watches the left (LTR) or right (RTL) start strip, claims a horizontal back drag
 * once it crosses touch slop, cancels the child gesture (so video seeking / photo
 * panning does not continue), and reports on release.</p>
 */
public final class ViewerSwipeBack {

    public interface Host {
        /** False while zoomed/pinching so panning keeps priority over closing. */
        boolean canSwipeBack();

        /** Optional veto for controls that own horizontal drags (e.g. the seek slider). */
        default boolean shouldIgnoreSwipe(@NonNull MotionEvent event) {
            return false;
        }

        /** Called once when the drag is claimed as a back swipe. */
        default void onSwipeStart() {
        }

        /** Live finger progress 0..1 while the back swipe is held. */
        default void onSwipeProgress(float progress) {
        }

        /** Called when a claimed swipe is released before the commit threshold. */
        default void onSwipeCancel() {
        }

        /** Called on release after a qualifying near-edge back swipe. */
        void onSwipeBack();
    }

    private static final float MAX_DRAG_WIDTH_FRACTION = 0.40f;
    private static final float COMMIT_WIDTH_FRACTION = 0.18f;

    private final Activity activity;
    private final Host host;
    private final float density;
    private final int touchSlop;
    private final float startZonePx;
    private final float commitThresholdPx;

    private boolean candidate;
    private boolean active;
    private float downX;
    private float downY;
    private final float screenWidthPx;
    private final float maxDragPx;
    private final float commitDistancePx;

    public ViewerSwipeBack(@NonNull Activity activity, @NonNull Host host) {
        this.activity = activity;
        this.host = host;
        this.density = activity.getResources().getDisplayMetrics().density;
        this.touchSlop = ViewConfiguration.get(activity).getScaledTouchSlop();
        // Generous near-edge strip: includes the OS edge plus the interior area users
        // naturally start a back swipe from (the previous slide host allowed ~88dp).
        this.startZonePx = Math.max(24f * density, 80f * density);
        this.commitThresholdPx = 32f * density;
        this.screenWidthPx = activity.getResources().getDisplayMetrics().widthPixels;
        this.maxDragPx = Math.max(1f, screenWidthPx * MAX_DRAG_WIDTH_FRACTION);
        this.commitDistancePx = Math.max(commitThresholdPx,
                screenWidthPx * COMMIT_WIDTH_FRACTION);
    }

    /** Call from Activity.dispatchTouchEvent before delegating to the window hierarchy. */
    public boolean handle(@NonNull MotionEvent ev) {
        final int action = ev.getActionMasked();

        if (active) {
            switch (action) {
                case MotionEvent.ACTION_MOVE: {
                    if (ev.getPointerCount() > 1) {
                        active = false;
                        host.onSwipeCancel();
                        return true;
                    }
                    host.onSwipeProgress(progressFor(ev.getRawX()));
                    return true;
                }
                case MotionEvent.ACTION_UP: {
                    active = false;
                    float dx = ev.getRawX() - downX;
                    float dy = ev.getRawY() - downY;
                    boolean rtl = isRtl();
                    boolean backDirection = rtl ? (dx < 0f) : (dx > 0f);
                    float signedDx = rtl ? -dx : dx;
                    if (backDirection
                            && signedDx >= commitDistancePx
                            && Math.abs(dx) > Math.abs(dy) * 1.15f) {
                        host.onSwipeBack();
                    } else {
                        host.onSwipeCancel();
                    }
                    return true;
                }
                case MotionEvent.ACTION_CANCEL: {
                    active = false;
                    host.onSwipeCancel();
                    return true;
                }
                default:
                    return true;
            }
        }

        if (action == MotionEvent.ACTION_DOWN) {
            candidate = false;
            if (!host.canSwipeBack() || host.shouldIgnoreSwipe(ev)) return false;
            if (ev.getPointerCount() != 1) return false;
            int width = activity.getResources().getDisplayMetrics().widthPixels;
            float x = ev.getRawX();
            boolean rtl = isRtl();
            boolean inZone = rtl ? (x >= width - startZonePx) : (x <= startZonePx);
            if (!inZone) return false;
            candidate = true;
            downX = x;
            downY = ev.getRawY();
            return false; // Let the child receive DOWN; we claim only on a deliberate move.
        }

        if (!candidate) return false;

        switch (action) {
            case MotionEvent.ACTION_MOVE: {
                if (!host.canSwipeBack() || ev.getPointerCount() > 1) {
                    candidate = false;
                    return false;
                }
                float dx = ev.getRawX() - downX;
                float dy = ev.getRawY() - downY;
                boolean rtl = isRtl();
                boolean backDirection = rtl ? (dx < 0f) : (dx > 0f);
                if (!backDirection && Math.abs(dx) > touchSlop) {
                    candidate = false; // Forward swipe belongs to the child.
                    return false;
                }
                if (Math.abs(dy) > touchSlop && Math.abs(dy) > Math.abs(dx) * 1.1f) {
                    candidate = false; // Vertical gesture belongs to the child.
                    return false;
                }
                if (backDirection
                        && Math.abs(dx) > touchSlop * 1.35f
                        && Math.abs(dx) > Math.abs(dy) * 1.25f) {
                    candidate = false;
                    active = true;
                    cancelChildGesture(ev);
                    host.onSwipeStart();
                    host.onSwipeProgress(progressFor(ev.getRawX()));
                    return true;
                }
                return false;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                candidate = false;
                return false;
            default:
                return false;
        }
    }

    private boolean isRtl() {
        View decor = activity.getWindow() != null
                ? activity.getWindow().getDecorView() : null;
        return decor != null && decor.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
    }

    private float progressFor(float rawX) {
        float dx = rawX - downX;
        float signedDx = isRtl() ? -dx : dx;
        return Math.max(0f, Math.min(1f, signedDx / maxDragPx));
    }

    private void cancelChildGesture(@NonNull MotionEvent source) {
        try {
            // Dispatch straight into the window content, below DecorView: going through
            // DecorView would call back into Activity.dispatchTouchEvent (and this helper)
            // instead of reaching the child view that owns the gesture.
            View content = activity.findViewById(android.R.id.content);
            if (content == null) return;
            MotionEvent cancel = MotionEvent.obtain(source);
            cancel.setAction(MotionEvent.ACTION_CANCEL);
            content.dispatchTouchEvent(cancel);
            cancel.recycle();
        } catch (Throwable ignored) {
        }
    }
}
