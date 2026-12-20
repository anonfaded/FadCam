package com.fadcam.ui.widgets;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Soft edge shadow for swipe-back. Generates a smooth, analytic falloff that follows the
 * page's rounded contour (instead of layered paths or a rectangular strip) into a small
 * cached strip bitmap; each swipe frame then costs a single filtered bitmap blit.
 */
public class SwipeBackShadowView extends View {

    /** How far the soft shadow extends beyond the page edge. */
    private static final float SHADOW_DISTANCE_DP = 28f;
    /** Peak shadow opacity at the page edge (old gradient max was 0x66 ≈ 40%). */
    private static final int MAX_ALPHA = 108;
    /** Strip render scale; bilinear upscale keeps the gradient smooth. */
    private static final float STRIP_RENDER_SCALE = 0.5f;

    private final Paint blitPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF dstRect = new RectF();

    private float pageTranslationX;
    private float pageWidth;
    private float pageHeight;
    private float cornerRadius;
    private boolean leftEdge = true;
    private boolean active;
    private Bitmap stripBitmap;
    private boolean stripLeftEdge;
    private int stripHeight;
    private float stripRadius;
    private float stripPageHeight;

    public SwipeBackShadowView(@NonNull android.content.Context context) {
        super(context);
        init();
    }

    public SwipeBackShadowView(@NonNull android.content.Context context,
                               @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public SwipeBackShadowView(@NonNull android.content.Context context,
                               @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        setWillNotDraw(false);
    }

    /** Updates the page geometry while a swipe-back transition is active. */
    public void setShadowGeometry(float translationX, float width, float height,
                                  float radiusPx, boolean slidingRight) {
        active = true;
        pageTranslationX = translationX;
        pageWidth = width;
        pageHeight = height;
        cornerRadius = radiusPx;
        leftEdge = slidingRight;
        invalidate();
    }

    public void clearShadow() {
        active = false;
        invalidate();
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        if (!active || pageWidth <= 0f || pageHeight <= 0f) return;

        ensureStripBitmap();
        if (stripBitmap == null) return;

        float extent = SHADOW_DISTANCE_DP * getResources().getDisplayMetrics().density;
        float stripWidth = extent + cornerRadius;
        float drawX = leftEdge
                ? pageTranslationX - extent
                : pageTranslationX + pageWidth - cornerRadius;
        dstRect.set(drawX, 0f, drawX + stripWidth, pageHeight);
        canvas.drawBitmap(stripBitmap, null, dstRect, blitPaint);
    }

    private void ensureStripBitmap() {
        float density = getResources().getDisplayMetrics().density;
        float extent = SHADOW_DISTANCE_DP * density;
        float radius = cornerRadius;
        float fullWidth = extent + radius;
        float fullHeight = pageHeight;
        int scaledWidth = Math.max(1, Math.round(fullWidth * STRIP_RENDER_SCALE));
        int scaledHeight = Math.max(1, Math.round(fullHeight * STRIP_RENDER_SCALE));
        if (stripBitmap != null && !stripBitmap.isRecycled()
                && stripLeftEdge == leftEdge && stripHeight == scaledHeight
                && stripBitmap.getWidth() == scaledWidth
                && Math.abs(stripRadius - radius) < 0.5f
                && Math.abs(stripPageHeight - fullHeight) < 0.5f) {
            return;
        }
        if (stripBitmap != null && !stripBitmap.isRecycled()) {
            stripBitmap.recycle();
        }
        stripBitmap = Bitmap.createBitmap(scaledWidth, scaledHeight,
                Bitmap.Config.ARGB_8888);
        stripLeftEdge = leftEdge;
        stripHeight = scaledHeight;
        stripRadius = radius;
        stripPageHeight = fullHeight;

        int[] pixels = new int[scaledWidth * scaledHeight];
        float r2 = radius * radius;
        for (int py = 0; py < scaledHeight; py++) {
            // Use pixel centre in full-resolution page coordinates.
            float y = (py + 0.5f) / STRIP_RENDER_SCALE;
            float boundaryX;
            if (leftEdge) {
                if (y < radius) {
                    float dy = radius - y;
                    boundaryX = extent + radius - (float) Math.sqrt(Math.max(0f, r2 - dy * dy));
                } else if (y > fullHeight - radius) {
                    float dy = y - (fullHeight - radius);
                    boundaryX = extent + radius - (float) Math.sqrt(Math.max(0f, r2 - dy * dy));
                } else {
                    boundaryX = extent;
                }
            } else {
                if (y < radius) {
                    float dy = radius - y;
                    boundaryX = (float) Math.sqrt(Math.max(0f, r2 - dy * dy));
                } else if (y > fullHeight - radius) {
                    float dy = y - (fullHeight - radius);
                    boundaryX = (float) Math.sqrt(Math.max(0f, r2 - dy * dy));
                } else {
                    boundaryX = radius;
                }
            }

            int row = py * scaledWidth;
            for (int px = 0; px < scaledWidth; px++) {
                float x = (px + 0.5f) / STRIP_RENDER_SCALE;
                float distance = leftEdge ? (boundaryX - x) : (x - boundaryX);
                if (distance >= 0f && distance < extent) {
                    float t = 1f - distance / extent;
                    float eased = t * t * (3f - 2f * t);
                    int alpha = Math.round(MAX_ALPHA * eased);
                    pixels[row + px] = alpha << 24; // black with smooth alpha
                }
            }
        }
        stripBitmap.setPixels(pixels, 0, scaledWidth, 0, 0, scaledWidth, scaledHeight);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (stripBitmap != null && !stripBitmap.isRecycled()) {
            stripBitmap.recycle();
        }
        stripBitmap = null;
    }
}
