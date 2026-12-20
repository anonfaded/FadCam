package com.fadcam.ui.faditor.util;

import android.content.Context;

import androidx.annotation.ColorInt;

import com.fadcam.R;
import com.fadcam.theme.FadCamThemeRegistry;

/**
 * Theme-aware colour roles for the Faditor bottom sheets.
 *
 * <p>The editor chrome keeps its fixed dark champagne palette, but the sheets sit on the
 * app's themed sheet gradient and semantic card surfaces. Resolving text/icon roles through
 * {@link FadCamThemeRegistry} keeps titles, row labels and badges readable on every app
 * theme, including the light Snow Veil palette.</p>
 */
public final class FaditorSheetColors {

    private FaditorSheetColors() {
    }

    /** Primary ink for headers/content placed directly on the dark sheet gradient. */
    @ColorInt
    public static int onGradient(Context context) {
        return FadCamThemeRegistry.color(context, R.attr.fadOnMedia);
    }

    /** Secondary ink for headers/helper text placed directly on the dark sheet gradient. */
    @ColorInt
    public static int onGradientSecondary(Context context) {
        return FadCamThemeRegistry.color(context, R.attr.fadOnMediaSecondary);
    }

    /** Primary ink for rows/sections placed on semantic card/row surfaces. */
    @ColorInt
    public static int surfacePrimary(Context context) {
        return FadCamThemeRegistry.color(context, R.attr.fadForegroundPrimary);
    }

    /** Secondary ink for supporting copy/icons on semantic card/row surfaces. */
    @ColorInt
    public static int surfaceSecondary(Context context) {
        return FadCamThemeRegistry.color(context, R.attr.fadForegroundSecondary);
    }

    /** Accent ink for selected controls on semantic card/row surfaces. */
    @ColorInt
    public static int surfaceAccent(Context context) {
        return FadCamThemeRegistry.color(context, R.attr.fadAccentForeground);
    }

    /** Error/destructive ink for reset/delete rows on semantic card/row surfaces. */
    @ColorInt
    public static int error(Context context) {
        return FadCamThemeRegistry.color(context, R.attr.fadStatusError);
    }
}
