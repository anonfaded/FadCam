package com.fadcam.ui.widgets;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Hosts full-screen overlay pages and rounds only the corners exposed during a
 * swipe-back transition (top-left + bottom-left when sliding right, mirrored for
 * a right-edge swipe). Uses path clipping so it works on every supported API and
 * leaves the idle page square.
 */
public class SwipeBackFrameLayout extends FrameLayout {

    private final Path clipPath = new Path();
    private final RectF bounds = new RectF();
    private final float[] cornerRadii = new float[8];
    private float radius;
    private boolean clipLeft;
    private boolean clipRight;

    public SwipeBackFrameLayout(@NonNull Context context) {
        super(context);
    }

    public SwipeBackFrameLayout(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    public SwipeBackFrameLayout(@NonNull Context context, @Nullable AttributeSet attrs,
                                int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    /** Enables rounded corners on the exposed edge while a swipe-back is active. */
    public void setSwipeEdgeCorners(float radiusPx, boolean leftEdge) {
        float safe = Math.max(0f, radiusPx);
        if (radius == safe && clipLeft == leftEdge && clipRight == !leftEdge) return;
        radius = safe;
        clipLeft = leftEdge;
        clipRight = !leftEdge;
        updateRadii();
        invalidate();
    }

    /** Returns the page to its normal square full-screen shape. */
    public void clearSwipeEdgeCorners() {
        if (radius == 0f && !clipLeft && !clipRight) return;
        radius = 0f;
        clipLeft = false;
        clipRight = false;
        updateRadii();
        invalidate();
    }

    private void updateRadii() {
        java.util.Arrays.fill(cornerRadii, 0f);
        if (radius <= 0f) return;
        if (clipLeft) {
            cornerRadii[0] = radius; // top-left
            cornerRadii[1] = radius;
            cornerRadii[6] = radius; // bottom-left
            cornerRadii[7] = radius;
        }
        if (clipRight) {
            cornerRadii[2] = radius; // top-right
            cornerRadii[3] = radius;
            cornerRadii[4] = radius; // bottom-right
            cornerRadii[5] = radius;
        }
    }

    @Override
    public void draw(Canvas canvas) {
        if (radius <= 0f || (!clipLeft && !clipRight) || getWidth() <= 0 || getHeight() <= 0) {
            super.draw(canvas);
            return;
        }
        int save = canvas.save();
        bounds.set(0f, 0f, getWidth(), getHeight());
        clipPath.reset();
        clipPath.addRoundRect(bounds, cornerRadii, Path.Direction.CW);
        canvas.clipPath(clipPath);
        super.draw(canvas);
        canvas.restoreToCount(save);
    }
}
