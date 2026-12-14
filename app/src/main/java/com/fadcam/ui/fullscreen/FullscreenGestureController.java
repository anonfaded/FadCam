package com.fadcam.ui.fullscreen;

import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewConfiguration;

/**
 * One touch pipeline for the fullscreen preview. Overlay controls sit above the
 * gesture layer and consume their own taps, so this controller never receives a
 * touch that landed on a button. It separates tap, long-press and multi-touch
 * pinch instead of letting independent listeners race each other.
 */
public final class FullscreenGestureController {

    public interface Listener {
        void onTap(float x, float y);

        void onLongPress();

        void onScale(float scaleFactor);

        /** Called for single-finger drags while the preview is zoomed in. */
        void onPan(float dx, float dy);

        boolean isPanEnabled();
    }

    private static final long LONG_PRESS_MS = 420L;

    private final View view;
    private final Listener listener;
    private final ScaleGestureDetector scaleDetector;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final int touchSlop;

    private Runnable longPressRunnable;
    private float downX;
    private float downY;
    private float lastX;
    private float lastY;
    private boolean multiTouch;
    private boolean down;
    private boolean moved;
    private boolean longPressFired;
    private boolean scaleInProgress;
    private boolean panning;
    private boolean enabled = true;

    public FullscreenGestureController(View view, Listener listener) {
        this.view = view;
        this.listener = listener;
        this.touchSlop = ViewConfiguration.get(view.getContext()).getScaledTouchSlop();
        this.scaleDetector = new ScaleGestureDetector(view.getContext(),
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override
                    public boolean onScaleBegin(ScaleGestureDetector detector) {
                        scaleInProgress = true;
                        multiTouch = true;
                        cancelLongPress();
                        return true;
                    }

                    @Override
                    public boolean onScale(ScaleGestureDetector detector) {
                        if (enabled) {
                            FullscreenGestureController.this.listener.onScale(
                                    detector.getScaleFactor());
                        }
                        return true;
                    }

                    @Override
                    public void onScaleEnd(ScaleGestureDetector detector) {
                        scaleInProgress = false;
                    }
                });
        view.setOnTouchListener(this::onTouch);
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
        if (!enabled) reset();
    }

    public void reset() {
        cancelLongPress();
        multiTouch = false;
        down = false;
        moved = false;
        longPressFired = false;
        scaleInProgress = false;
        panning = false;
    }

    private boolean onTouch(View v, MotionEvent event) {
        if (!enabled) return false;

        scaleDetector.onTouchEvent(event);

        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                multiTouch = false;
                down = true;
                moved = false;
                longPressFired = false;
                panning = false;
                downX = event.getX();
                downY = event.getY();
                lastX = downX;
                lastY = downY;
                scheduleLongPress();
                return true;

            case MotionEvent.ACTION_POINTER_DOWN:
                multiTouch = true;
                moved = true;
                cancelLongPress();
                return true;

            case MotionEvent.ACTION_MOVE:
                if (scaleInProgress || event.getPointerCount() > 1) {
                    cancelLongPress();
                    return true;
                }
                float dx = event.getX() - lastX;
                float dy = event.getY() - lastY;
                float totalDx = event.getX() - downX;
                float totalDy = event.getY() - downY;
                if (!moved && Math.hypot(totalDx, totalDy) > touchSlop) {
                    moved = true;
                    cancelLongPress();
                }
                if (moved && listener.isPanEnabled()) {
                    panning = true;
                    listener.onPan(dx, dy);
                }
                lastX = event.getX();
                lastY = event.getY();
                return true;

            case MotionEvent.ACTION_POINTER_UP:
                // Stay in multi-touch mode until every finger is up so lifting the
                // second finger cannot produce a stray tap or immersive toggle.
                multiTouch = true;
                moved = true;
                cancelLongPress();
                return true;

            case MotionEvent.ACTION_UP:
                cancelLongPress();
                down = false;
                if (!multiTouch && !moved && !longPressFired && !scaleInProgress && !panning) {
                    listener.onTap(event.getX(), event.getY());
                }
                reset();
                return true;

            case MotionEvent.ACTION_CANCEL:
                reset();
                return true;

            default:
                return true;
        }
    }

    private void scheduleLongPress() {
        cancelLongPress();
        longPressRunnable = () -> {
            if (!down || multiTouch || moved || !enabled) return;
            longPressFired = true;
            listener.onLongPress();
        };
        view.setPressed(true);
        handler.postDelayed(longPressRunnable, LONG_PRESS_MS);
    }

    private void cancelLongPress() {
        if (longPressRunnable != null) {
            handler.removeCallbacks(longPressRunnable);
            longPressRunnable = null;
        }
        if (view != null) view.setPressed(false);
    }
}
