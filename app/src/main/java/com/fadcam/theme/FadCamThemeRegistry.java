package com.fadcam.theme;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.util.TypedValue;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.view.ContextThemeWrapper;
import androidx.core.graphics.ColorUtils;

import com.fadcam.Constants;
import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;

/**
 * Small runtime facade over {@link FadCamTheme}. Activities must call this before
 * {@code super.onCreate}; fragments resolve tokens from their themed context.
 */
public final class FadCamThemeRegistry {

    private static final String TAG = "FadCamThemeRegistry";

    private FadCamThemeRegistry() {
    }

    @NonNull
    public static FadCamTheme current(@NonNull Context context) {
        String stored = preferences(context).getString(
                Constants.PREF_APP_THEME,
                FadCamTheme.DEFAULT.displayName()
        );
        return FadCamTheme.resolve(stored);
    }

    /**
     * Applies the persisted theme to an activity and normalises legacy/invalid values. This must
     * be called before {@code super.onCreate}.
     */
    @NonNull
    public static FadCamTheme apply(@NonNull Activity activity) {
        SharedPreferences prefs = preferences(activity);
        String stored = prefs.getString(
                Constants.PREF_APP_THEME,
                FadCamTheme.DEFAULT.displayName()
        );
        FadCamTheme theme = FadCamTheme.resolve(stored);
        if (!theme.displayName().equals(stored)) {
            // Preserve the historical display-name format while collapsing aliases and
            // recovering corrupted values.
            prefs.edit().putString(Constants.PREF_APP_THEME, theme.displayName()).apply();
            if (stored != null && !stored.trim().isEmpty()) {
                FLog.i(TAG, "Normalised theme preference [" + stored + "] -> ["
                        + theme.displayName() + "]");
            }
        }
        activity.setTheme(theme.styleRes());
        return theme;
    }

    /** Same as {@link #apply(Activity)} for non-activity themed contexts. */
    public static void applyThemeResource(@NonNull Context context) {
        FadCamTheme theme = current(context);
        context.setTheme(theme.styleRes());
    }

    /** Context wrapper for dialogs/sheets created outside the activity's themed hierarchy. */
    @NonNull
    public static Context themedContext(@NonNull Context base) {
        return new ContextThemeWrapper(base, current(base).styleRes());
    }

    @ColorInt
    public static int color(@NonNull Context context, int attr) {
        TypedValue value = new TypedValue();
        if (!context.getTheme().resolveAttribute(attr, value, true)) {
            throw new IllegalStateException(
                    "Missing required FadCam theme role 0x" + Integer.toHexString(attr)
                            + " in theme " + current(context).id()
            );
        }
        return value.data;
    }

    @NonNull
    public static ColorStateList colorStateList(@NonNull Context context, int attr) {
        TypedValue value = new TypedValue();
        if (!context.getTheme().resolveAttribute(attr, value, true)) {
            throw new IllegalStateException(
                    "Missing required FadCam theme role 0x" + Integer.toHexString(attr)
            );
        }
        if (value.resourceId != 0) {
            ColorStateList list = androidx.core.content.ContextCompat.getColorStateList(
                    context, value.resourceId);
            if (list != null) return list;
        }
        return ColorStateList.valueOf(value.data);
    }

    /** Surface for an informational footer inside a settings card. */
    @ColorInt
    public static int settingsCardFooterSurface(@NonNull Context context) {
        return color(context, R.attr.fadSurfaceRecessed);
    }

    /**
     * Surface for an informational footer inside a bottom sheet.
     *
     * <p>A 5% tonal overlay of the on-surface colour on the selection surface stays a touch
     * lighter than selectable rows in dark and AMOLED palettes, and separates cleanly from
     * the card in light palettes. Both inputs are theme roles, so no colour is hardcoded.
     */
    @ColorInt
    public static int bottomSheetFooterSurface(@NonNull Context context) {
        int base = color(context, R.attr.fadSurfaceSelected);
        int tint = color(context, R.attr.fadForegroundPrimary);
        return ColorUtils.blendARGB(base, tint, 0.05f);
    }

    /** Resolves a theme preview by wrapping a context in that theme without changing the app. */
    @NonNull
    public static Context previewContext(@NonNull Context base, @NonNull FadCamTheme theme) {
        return new ContextThemeWrapper(base, theme.styleRes());
    }

    @ColorInt
    public static int previewColor(
            @NonNull Context base,
            @NonNull FadCamTheme theme,
            int attr
    ) {
        Context themed = previewContext(base, theme);
        TypedValue value = new TypedValue();
        if (!themed.getTheme().resolveAttribute(attr, value, true)) {
            throw new IllegalStateException(
                    "Theme " + theme.id() + " is missing role 0x" + Integer.toHexString(attr)
            );
        }
        return value.data;
    }

    @NonNull
    public static int[] previewSwatches(@NonNull Context base, @NonNull FadCamTheme theme) {
        return new int[]{
                previewColor(base, theme, R.attr.fadBackground),
                previewColor(base, theme, R.attr.fadSurface),
                previewColor(base, theme, R.attr.fadAccent)
        };
    }

    /** True when the persisted theme is explicit and complete enough to use. */
    public static boolean isCurrentThemeValid(@NonNull Context context) {
        return FadCamTheme.isRecognized(preferences(context).getString(
                Constants.PREF_APP_THEME, null));
    }

    @NonNull
    private static SharedPreferences preferences(@NonNull Context context) {
        return SharedPreferencesManager.getInstance(context).sharedPreferences;
    }
}
