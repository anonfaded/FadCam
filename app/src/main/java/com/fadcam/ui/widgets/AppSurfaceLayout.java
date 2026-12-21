package com.fadcam.ui.widgets;

import android.content.Context;
import android.graphics.Outline;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewOutlineProvider;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Hosts the main app surface (tab content + navigation dock) above the black window
 * root and clips that whole surface to a rounded card while a side drawer is open.
 * Uses a hardware-friendly round-rect outline instead of per-frame path clipping so
 * the scale/translate drawer animation stays at display refresh rate.
 */
public class AppSurfaceLayout extends androidx.constraintlayout.widget.ConstraintLayout {

    private float cornerRadiusPx;

    public AppSurfaceLayout(@NonNull Context context) {
        super(context);
        init();
    }

    public AppSurfaceLayout(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public AppSurfaceLayout(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        setClipToOutline(true);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                int w = view.getWidth();
                int h = view.getHeight();
                if (w <= 0 || h <= 0) {
                    outline.setEmpty();
                    return;
                }
                if (cornerRadiusPx <= 0.01f) {
                    outline.setRect(0, 0, w, h);
                } else {
                    float r = Math.min(cornerRadiusPx, Math.min(w, h) * 0.5f);
                    outline.setRoundRect(0, 0, w, h, r);
                }
            }
        });
    }

    /** Current corner radius of the clipped app card, in pixels. */
    public float getCornerRadiusPx() {
        return cornerRadiusPx;
    }

    /** Updates the card corner radius; 0 removes the rounded clipping. */
    public void setCornerRadiusPx(float radiusPx) {
        float safe = Math.max(0f, radiusPx);
        if (Math.abs(safe - cornerRadiusPx) < 0.01f) return;
        cornerRadiusPx = safe;
        invalidateOutline();
    }
}
