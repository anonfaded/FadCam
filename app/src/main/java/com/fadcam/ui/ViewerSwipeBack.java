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

        /** Called on release after a qualifying near-edge back swipe. */
        void onSwipeBack();
    }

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

    public ViewerSwipeBack(@NonNull Activity activity, @NonNull Host host) {
        this.activity = activity;
        this.host = host;
        this.density = activity.getResources().getDisplayMetrics().density;
        this.touchSlop = ViewConfiguration.get(activity).getScaledTouchSlop();
        // Generous near-edge strip: includes the OS edge plus the interior area users
        // naturally start a back swipe from (the previous slide host allowed ~88dp).
        this.startZonePx = Math.max(24f * density, 80f * density);
        this.commitThresholdPx = 32f * density;
    }

    /** Call from Activity.dispatchTouchEvent before delegating to the window hierarchy. */
    public boolean handle(@NonNull MotionEvent ev) {
        final int action = ev.getActionMasked();

        if (active) {
            switch (action) {
                case MotionEvent.ACTION_MOVE:
                    return true;
                case MotionEvent.ACTION_UP: {
                    active = false;
                    float dx = ev.getRawX() - downX;
                    float dy = ev.getRawY() - downY;
                    boolean rtl = isRtl();
                    boolean backDirection = rtl ? (dx < 0f) : (dx > 0f);
                    if (backDirection
                            && Math.abs(dx) >= commitThresholdPx
                            && Math.abs(dx) > Math.abs(dy) * 1.15f) {
                        host.onSwipeBack();
                    }
                    return true;
                }
                case MotionEvent.ACTION_CANCEL: {
                    active = false;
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
