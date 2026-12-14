package com.fadcam.ui.utils;

import android.content.Context;

import androidx.annotation.ColorInt;

import com.fadcam.R;
import com.fadcam.theme.FadCamThemeRegistry;

/** Resolves the single divider colour used by cards, sheets and sidebars. */
public final class ThemeDivider {

    private ThemeDivider() {
    }

    @ColorInt
    public static int color(Context context) {
        return FadCamThemeRegistry.color(context, R.attr.fadDivider);
    }
}
