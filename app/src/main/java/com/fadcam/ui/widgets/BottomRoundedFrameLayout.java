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
 * A content host that clips only its bottom corners. Used by MainActivity's tab
 * container so the selected theme's content surface curves into the black navigation
 * foundation. Path clipping works on every supported API (24+), unlike
 * {@code Outline.setPath}, which is API 30+.
 */
public class BottomRoundedFrameLayout extends FrameLayout {

    private final Path clipPath = new Path();
    private final RectF bounds = new RectF();
    private final float[] cornerRadii = new float[8];
    private float bottomCornerRadius;

    public BottomRoundedFrameLayout(@NonNull Context context) {
        super(context);
    }

    public BottomRoundedFrameLayout(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    public BottomRoundedFrameLayout(
            @NonNull Context context,
            @Nullable AttributeSet attrs,
            int defStyleAttr
    ) {
        super(context, attrs, defStyleAttr);
    }

    public void setBottomCornerRadius(float radiusPx) {
        float safe = Math.max(0f, radiusPx);
        if (bottomCornerRadius == safe) return;
        bottomCornerRadius = safe;
        cornerRadii[4] = safe;
        cornerRadii[5] = safe;
        cornerRadii[6] = safe;
        cornerRadii[7] = safe;
        invalidate();
    }

    /** Sets all four corner radii (clockwise from top-left) in pixels. */
    public void setAllCornerRadii(float topLeft, float topRight,
                                  float bottomRight, float bottomLeft) {
        cornerRadii[0] = Math.max(0f, topLeft);
        cornerRadii[1] = Math.max(0f, topLeft);
        cornerRadii[2] = Math.max(0f, topRight);
        cornerRadii[3] = Math.max(0f, topRight);
        cornerRadii[4] = Math.max(0f, bottomRight);
        cornerRadii[5] = Math.max(0f, bottomRight);
        cornerRadii[6] = Math.max(0f, bottomLeft);
        cornerRadii[7] = Math.max(0f, bottomLeft);
        invalidate();
    }

    /** Sets separate x/y radii for the top and bottom corner pairs (for scaled cards). */
    public void setCornerRadiiXY(float topRx, float topRy,
                                 float bottomRx, float bottomRy) {
        float tx = Math.max(0f, topRx);
        float ty = Math.max(0f, topRy);
        float bx = Math.max(0f, bottomRx);
        float by = Math.max(0f, bottomRy);
        cornerRadii[0] = tx;
        cornerRadii[1] = ty;
        cornerRadii[2] = tx;
        cornerRadii[3] = ty;
        cornerRadii[4] = bx;
        cornerRadii[5] = by;
        cornerRadii[6] = bx;
        cornerRadii[7] = by;
        invalidate();
    }

    public float getBottomCornerRadius() {
        return bottomCornerRadius;
    }

    private boolean hasAnyCorner() {
        for (float r : cornerRadii) {
            if (r > 0.01f) return true;
        }
        return false;
    }

    @Override
    public void draw(Canvas canvas) {
        if (!hasAnyCorner() || getWidth() <= 0 || getHeight() <= 0) {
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
