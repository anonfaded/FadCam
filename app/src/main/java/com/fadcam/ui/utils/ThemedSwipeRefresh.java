package com.fadcam.ui.utils;

import android.content.Context;
import android.util.TypedValue;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.fadcam.R;
import com.fadcam.theme.FadCamThemeRegistry;

/**
 * Themes the native SwipeRefreshLayout spinner with the active FadCam palette instead of
 * the framework's default white disc, and raises its pull distance so an accidental
 * diagonal drag cannot fire a refresh. Uses the documented SwipeRefreshLayout colour /
 * distance APIs; no custom spinner view workaround is needed.
 */
public final class ThemedSwipeRefresh {

    private ThemedSwipeRefresh() {
    }

    public static void apply(@Nullable SwipeRefreshLayout refresh, @NonNull Context context) {
        if (refresh == null) return;
        try {
            int accent = FadCamThemeRegistry.color(context, R.attr.fadAccent);
            int accentAlt = FadCamThemeRegistry.color(context, R.attr.fadAccentForeground);
            int background = FadCamThemeRegistry.color(context, R.attr.fadSurfaceElevated);
            int[] colors = accent == accentAlt
                    ? new int[]{accent}
                    : new int[]{accent, accentAlt};
            refresh.setColorSchemeColors(colors);
            refresh.setProgressBackgroundColorSchemeColor(background);
            int trigger = Math.round(TypedValue.applyDimension(
                    TypedValue.COMPLEX_UNIT_DIP, 88f,
                    context.getResources().getDisplayMetrics()));
            refresh.setDistanceToTriggerSync(trigger);
            try {
                refresh.setSlingshotDistance(trigger);
            } catch (Throwable ignored) {
            }
            refresh.setSize(SwipeRefreshLayout.DEFAULT);
        } catch (Throwable ignored) {
        }
    }
}
