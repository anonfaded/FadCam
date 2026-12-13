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

    public float getBottomCornerRadius() {
        return bottomCornerRadius;
    }

    @Override
    public void draw(Canvas canvas) {
        if (bottomCornerRadius <= 0f || getWidth() <= 0 || getHeight() <= 0) {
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
