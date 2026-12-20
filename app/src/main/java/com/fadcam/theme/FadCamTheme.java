package com.fadcam.theme;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.DrawableRes;
import androidx.annotation.StyleRes;

import com.fadcam.R;

import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Canonical registry for FadCam's eight user-selectable themes.
 *
 * <p>This is the only place that maps a stored theme value to a style resource. It also owns
 * aliases from older builds and the explicit light/dark classification, so isolated activities
 * and dialogs do not maintain their own switch statements.</p>
 *
 * <p>The persisted preference intentionally keeps the historical display-name format
 * ("Crimson Bloom", "Faded Night", ...) for compatibility with existing backups and other
 * builds. New code should compare {@link #id()} or semantic properties, never the display
 * string.</p>
 */
public enum FadCamTheme {
    CRIMSON_BLOOM(
            "crimson_bloom",
            "Crimson Bloom",
            R.style.Theme_FadCam_Red,
            false,
            false
    ),
    MIDNIGHT_DUSK(
            "midnight_dusk",
            "Midnight Dusk",
            R.style.Theme_FadCam_MidnightDusk,
            false,
            false
    ),
    FADED_NIGHT(
            "faded_night",
            "Faded Night",
            R.style.Theme_FadCam_Amoled,
            false,
            true
    ),
    PREMIUM_GOLD(
            "premium_gold",
            "Premium Gold",
            R.style.Theme_FadCam_Gold,
            false,
            false
    ),
    SILENT_FOREST(
            "silent_forest",
            "Silent Forest",
            R.style.Theme_FadCam_SilentForest,
            false,
            false
    ),
    SHADOW_ALLOY(
            "shadow_alloy",
            "Shadow Alloy",
            R.style.Theme_FadCam_ShadowAlloy,
            false,
            false
    ),
    POOKIE_PINK(
            "pookie_pink",
            "Pookie Pink",
            R.style.Theme_FadCam_PookiePink,
            false,
            false
    ),
    SNOW_VEIL(
            "snow_veil",
            "Snow Veil",
            R.style.Theme_FadCam_SnowVeil,
            true,
            false
    );

    public static final FadCamTheme DEFAULT = CRIMSON_BLOOM;
    public static final FadCamTheme RECOVERY = CRIMSON_BLOOM;

    private static final Map<String, FadCamTheme> LOOKUP;

    static {
        Map<String, FadCamTheme> lookup = new HashMap<>();
        for (FadCamTheme theme : values()) {
            addAlias(lookup, theme.id, theme);
            addAlias(lookup, theme.displayName, theme);
            addAlias(lookup, theme.name(), theme);
        }
        // Historical values and user-facing abbreviations.
        addAlias(lookup, "AMOLED", FADED_NIGHT);
        addAlias(lookup, "Amoled", FADED_NIGHT);
        addAlias(lookup, "amoled", FADED_NIGHT);
        addAlias(lookup, "Faded", FADED_NIGHT);
        addAlias(lookup, "Crimson", CRIMSON_BLOOM);
        addAlias(lookup, "Midnight", MIDNIGHT_DUSK);
        addAlias(lookup, "Gold", PREMIUM_GOLD);
        addAlias(lookup, "Forest", SILENT_FOREST);
        addAlias(lookup, "Alloy", SHADOW_ALLOY);
        addAlias(lookup, "Pink", POOKIE_PINK);
        addAlias(lookup, "Snow", SNOW_VEIL);
        LOOKUP = Collections.unmodifiableMap(lookup);
    }

    private final String id;
    private final String displayName;
    private final int styleRes;
    private final boolean light;
    private final boolean amoled;

    FadCamTheme(
            @NonNull String id,
            @NonNull String displayName,
            @StyleRes int styleRes,
            boolean light,
            boolean amoled
    ) {
        this.id = id;
        this.displayName = displayName;
        this.styleRes = styleRes;
        this.light = light;
        this.amoled = amoled;
    }

    /** Stable machine identifier; safe for new preference stores and tests. */
    @NonNull
    public String id() {
        return id;
    }

    /**
     * Historical persisted/display value. Kept as the canonical preference value for backup and
     * downgrade compatibility.
     */
    @NonNull
    public String displayName() {
        return displayName;
    }

    @StyleRes
    public int styleRes() {
        return styleRes;
    }

    public boolean isLightTheme() {
        return light;
    }

    public boolean isAmoledTheme() {
        return amoled;
    }

    /** Compressed Home-screen preview used by the Appearance theme picker. */
    @DrawableRes
    public int previewRes() {
        switch (this) {
            case CRIMSON_BLOOM: return R.drawable.theme_preview_crimson_bloom;
            case MIDNIGHT_DUSK: return R.drawable.theme_preview_midnight_dusk;
            case FADED_NIGHT: return R.drawable.theme_preview_faded_night;
            case PREMIUM_GOLD: return R.drawable.theme_preview_premium_gold;
            case SILENT_FOREST: return R.drawable.theme_preview_silent_forest;
            case SHADOW_ALLOY: return R.drawable.theme_preview_shadow_alloy;
            case POOKIE_PINK: return R.drawable.theme_preview_pookie_pink;
            case SNOW_VEIL: return R.drawable.theme_preview_snow_veil;
            default: return R.drawable.theme_preview_crimson_bloom;
        }
    }


    /** Resolve an id, display name, enum name or legacy alias. Unknown values return null. */
    @Nullable
    public static FadCamTheme fromIdOrAlias(@Nullable String value) {
        if (value == null) return null;
        String key = normalizeKey(value);
        if (key.isEmpty()) return null;
        FadCamTheme direct = LOOKUP.get(key);
        if (direct != null) return direct;
        // Accept an id with punctuation/spacing differences, e.g. "snow-veil".
        return LOOKUP.get(key.replace('-', '_').replace(' ', '_'));
    }

    /** Resolve a preference value, falling back to the documented recovery theme. */
    @NonNull
    public static FadCamTheme resolve(@Nullable String value) {
        FadCamTheme theme = fromIdOrAlias(value);
        return theme != null ? theme : RECOVERY;
    }

    /** True when the value is a recognised current or legacy theme value. */
    public static boolean isRecognized(@Nullable String value) {
        return fromIdOrAlias(value) != null;
    }

    /** Canonical persisted name for a recognised value, or Crimson Bloom for invalid data. */
    @NonNull
    public static String canonicalPreferenceValue(@Nullable String value) {
        return resolve(value).displayName;
    }

    private static String normalizeKey(@Nullable String value) {
        if (value == null) return "";
        return value.trim().toLowerCase(Locale.ROOT);
    }

    private static void addAlias(
            @NonNull Map<String, FadCamTheme> lookup,
            @Nullable String alias,
            @NonNull FadCamTheme theme
    ) {
        if (alias == null) return;
        String key = normalizeKey(alias);
        if (!key.isEmpty()) lookup.put(key, theme);
    }
}
