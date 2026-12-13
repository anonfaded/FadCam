package com.fadcam.ui.utils;

import android.content.Context;
import android.util.TypedValue;

import com.fadcam.R;

/** Resolves the single divider colour used by cards, sheets and sidebars. */
public final class ThemeDivider {

    private ThemeDivider() {
    }

    public static int color(Context context) {
        TypedValue value = new TypedValue();
        if (context.getTheme().resolveAttribute(R.attr.fadDivider, value, true)) {
            return value.data;
        }
        return 0x33FFFFFF;
    }
}
