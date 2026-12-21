package com.fadcam.ui.drawable;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.util.TypedValue;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;

/**
 * Masks the top corners of the content with the header colour.
 *
 * <p>This is the reference-app construction: the content surface has rounded top
 * corners, and the header colour is visible in the corner wedges above those curves.
 * The mask draws only the two wedges; everything inside the quarter circles stays
 * transparent, so the live content shows through with a rounded top edge.</p>
 */
public class HeaderContentMaskDrawable extends Drawable {

    private static final float RADIUS_DP = 24f;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mask = new Path();
    private final Path cutouts = new Path();
    private final float radius;

    public HeaderContentMaskDrawable(@NonNull Context context) {
        this(context, 0);
    }

    public HeaderContentMaskDrawable(@NonNull Context context, int fixedColor) {
        paint.setStyle(Paint.Style.FILL);
        setColorFor(context, fixedColor);
        radius = RADIUS_DP * context.getResources().getDisplayMetrics().density;
    }

    /** Updates the wedge fill, e.g. when a tab uses fixed chrome instead of the theme header. */
    public void setColorFor(@NonNull Context context, int fixedColor) {
        if (fixedColor != 0) {
            paint.setColor(fixedColor);
        } else {
            TypedValue value = new TypedValue();
            if (context.getTheme().resolveAttribute(R.attr.fadHeader, value, true)) {
                paint.setColor(value.data);
            } else {
                paint.setColor(android.graphics.Color.BLACK);
            }
        }
        invalidateSelf();
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        Rect b = getBounds();
        if (b.isEmpty()) return;
        float r = Math.min(radius, Math.min(b.width() / 2f, b.height()));
        if (r <= 0f) return;

        mask.reset();
        mask.addRect(b.left, b.top, b.left + r, b.top + r, Path.Direction.CW);
        mask.addRect(b.right - r, b.top, b.right, b.top + r, Path.Direction.CW);

        cutouts.reset();
        cutouts.addCircle(b.left + r, b.top + r, r, Path.Direction.CW);
        cutouts.addCircle(b.right - r, b.top + r, r, Path.Direction.CW);

        if (mask.op(cutouts, Path.Op.DIFFERENCE)) {
            canvas.drawPath(mask, paint);
        }
    }

    @Override
    public void setAlpha(int alpha) {
        paint.setAlpha(alpha);
        invalidateSelf();
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter colorFilter) {
        paint.setColorFilter(colorFilter);
        invalidateSelf();
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
