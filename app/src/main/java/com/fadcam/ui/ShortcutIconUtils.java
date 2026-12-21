package com.fadcam.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.widget.ImageView;

import androidx.annotation.ColorInt;
import androidx.annotation.DrawableRes;
import androidx.annotation.Nullable;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.core.graphics.drawable.DrawableCompat;

import com.fadcam.R;

/**
 * Renders Shortcuts & Widgets icon artwork as rounded-corner bitmaps.
 * Corner masking is done in software pixel space so it works identically on OEM GPUs
 * (including older TECNO/Unisoc devices) that ignore path/outline clipping.
 */
public final class ShortcutIconUtils {

    private ShortcutIconUtils() {
    }

    public static void setRoundedIcon(Context context, ImageView target,
                                      @DrawableRes int resId, @Nullable @ColorInt Integer tint) {
        int size = iconSizePx(context);
        Drawable drawable = null;
        try {
            drawable = AppCompatResources.getDrawable(context, resId);
        } catch (Throwable ignored) {
        }
        if (drawable == null) {
            target.setImageTintList(null);
            target.setImageResource(resId);
            return;
        }
        drawable = drawable.mutate();
        if (tint != null) {
            DrawableCompat.setTint(drawable, tint);
        }
        Bitmap raw = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(raw);
        drawable.setBounds(0, 0, size, size);
        drawable.draw(canvas);
        setImageBitmapRounded(context, target, raw, size);
    }

    public static void setRoundedBitmap(Context context, ImageView target, Bitmap source) {
        setImageBitmapRounded(context, target, source, iconSizePx(context));
    }

    private static void setImageBitmapRounded(Context context, ImageView target,
                                              Bitmap source, int size) {
        Bitmap scaled = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(scaled);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        canvas.drawBitmap(source, null, new Rect(0, 0, size, size), paint);

        float radius = Math.min(size / 2f,
                context.getResources().getDimension(R.dimen.shortcut_icon_corner));
        int[] pixels = new int[size * size];
        scaled.getPixels(pixels, 0, size, 0, 0, size, size);
        for (int row = 0; row < size; row++) {
            float cy = row + 0.5f;
            for (int col = 0; col < size; col++) {
                float cx = col + 0.5f;
                float cornerX = -1f;
                float cornerY = -1f;
                if (cx < radius && cy < radius) {
                    cornerX = radius;
                    cornerY = radius;
                } else if (cx > size - radius && cy < radius) {
                    cornerX = size - radius;
                    cornerY = radius;
                } else if (cx < radius && cy > size - radius) {
                    cornerX = radius;
                    cornerY = size - radius;
                } else if (cx > size - radius && cy > size - radius) {
                    cornerX = size - radius;
                    cornerY = size - radius;
                }
                if (cornerX < 0f) continue;
                float dx = cx - cornerX;
                float dy = cy - cornerY;
                float distance = (float) Math.sqrt(dx * dx + dy * dy);
                if (distance >= radius) {
                    pixels[row * size + col] = 0;
                } else if (distance > radius - 1f) {
                    int pixel = pixels[row * size + col];
                    int alpha = (int) (((pixel >>> 24) & 0xFF) * (radius - distance));
                    pixels[row * size + col] = (alpha << 24) | (pixel & 0x00FFFFFF);
                }
            }
        }
        scaled.setPixels(pixels, 0, size, 0, 0, size, size);

        target.setImageTintList(null);
        target.setImageBitmap(scaled);
    }

    private static int iconSizePx(Context context) {
        int size = context.getResources().getDimensionPixelSize(R.dimen.shortcut_cell_icon);
        return Math.max(1, size);
    }
}
