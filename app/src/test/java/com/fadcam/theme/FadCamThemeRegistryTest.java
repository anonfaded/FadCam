package com.fadcam.theme;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.util.TypedValue;

import androidx.appcompat.view.ContextThemeWrapper;
import androidx.core.graphics.ColorUtils;

import com.fadcam.Constants;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 31)
public class FadCamThemeRegistryTest {

    private static final int[] REQUIRED_ROLES = {
            R.attr.fadBackground,
            R.attr.fadSurface,
            R.attr.fadSurfaceElevated,
            R.attr.fadSurfaceRecessed,
            R.attr.fadSurfaceSelected,
            R.attr.fadForegroundPrimary,
            R.attr.fadForegroundSecondary,
            R.attr.fadForegroundTertiary,
            R.attr.fadForegroundDisabled,
            R.attr.fadBorder,
            R.attr.fadDivider,
            R.attr.fadOutline,
            R.attr.fadAccent,
            R.attr.fadAccentForeground,
            R.attr.fadOnAccent,
            R.attr.fadHeader,
            R.attr.fadDialog,
            R.attr.fadSheet,
            R.attr.fadInput,
            R.attr.fadNavigationFoundation,
            R.attr.fadNavigationForeground,
            R.attr.fadNavigationInactive,
            R.attr.fadPressedOverlay,
            R.attr.fadFocus,
            R.attr.fadScrim,
            R.attr.fadCameraCanvas,
            R.attr.fadMediaCanvas,
            R.attr.fadOnMedia,
            R.attr.fadOnMediaSecondary,
            R.attr.fadOnMediaDisabled,
            R.attr.fadMediaPlate,
            R.attr.fadMediaPlateBorder,
            R.attr.fadStatusRecording,
            R.attr.fadStatusSuccess,
            R.attr.fadStatusError,
            R.attr.fadStatusWarning,
            R.attr.fadStatusInformation,
            R.attr.fadStatusPaused,
            R.attr.fadStatusSuccessSurface,
            R.attr.fadStatusErrorSurface,
            R.attr.fadStatusWarningSurface,
            R.attr.fadStatusInformationSurface,
            R.attr.fadClockBackground,
            R.attr.fadClockForeground,
            R.attr.fadAvatarMoon,
            R.attr.fadAvatarStars,
            R.attr.fadAvatarSleepText,
            R.attr.fadIsLightTheme,
            R.attr.fadIsAmoledTheme
    };

    @Test
    public void registryHasEightUniqueStableThemes() {
        assertEquals(8, FadCamTheme.values().length);
        java.util.Set<String> ids = new java.util.HashSet<>();
        java.util.Set<Integer> styles = new java.util.HashSet<>();
        for (FadCamTheme theme : FadCamTheme.values()) {
            assertTrue(ids.add(theme.id()));
            assertTrue(styles.add(theme.styleRes()));
            assertNotNull(theme.displayName());
            assertFalse(theme.displayName().isEmpty());
            assertEquals(theme, FadCamTheme.fromIdOrAlias(theme.id()));
            assertEquals(theme, FadCamTheme.fromIdOrAlias(theme.displayName()));
        }
    }

    @Test
    public void legacyAliasesResolveWithoutBreakingStoredNames() {
        assertEquals(FadCamTheme.FADED_NIGHT, FadCamTheme.resolve("AMOLED"));
        assertEquals(FadCamTheme.FADED_NIGHT, FadCamTheme.resolve("Amoled"));
        assertEquals(FadCamTheme.FADED_NIGHT, FadCamTheme.resolve("amoled"));
        assertEquals(FadCamTheme.FADED_NIGHT, FadCamTheme.resolve("faded_night"));
        assertEquals(FadCamTheme.SNOW_VEIL, FadCamTheme.resolve("snow-veil"));
        assertEquals(FadCamTheme.CRIMSON_BLOOM, FadCamTheme.resolve(null));
        assertEquals(FadCamTheme.CRIMSON_BLOOM, FadCamTheme.resolve("not a theme"));
        assertEquals("Crimson Bloom", FadCamTheme.canonicalPreferenceValue("AMOLED2"));
        assertEquals("Faded Night", FadCamTheme.canonicalPreferenceValue("AMOLED"));
        assertTrue(FadCamTheme.isRecognized("Snow Veil"));
        assertFalse(FadCamTheme.isRecognized("Unknown"));
    }

    @Test
    public void everyThemeDeclaresEverySemanticRoleAndInvariants() {
        Application app = RuntimeEnvironment.getApplication();
        for (FadCamTheme theme : FadCamTheme.values()) {
            Context context = new ContextThemeWrapper(app, theme.styleRes());
            for (int attr : REQUIRED_ROLES) {
                TypedValue value = new TypedValue();
                assertTrue(theme.id() + " missing role " + context.getResources()
                                .getResourceName(attr),
                        context.getTheme().resolveAttribute(attr, value, true));
            }
            assertEquals(Color.BLACK, color(context, R.attr.fadNavigationFoundation));
            assertEquals(Color.BLACK, color(context, R.attr.fadCameraCanvas));
            assertEquals(Color.BLACK, color(context, R.attr.fadMediaCanvas));
            assertEquals(theme.isLightTheme(),
                    booleanAttr(context, R.attr.fadIsLightTheme));
            assertEquals(theme.isAmoledTheme(),
                    booleanAttr(context, R.attr.fadIsAmoledTheme));
            assertNotEquals("Material lavender leaked into " + theme.id(),
                    0xFFCFBAFD, color(context, R.attr.fadAccent));
        }
    }

    @Test
    public void legacyClockColourIsPreservedAsExplicitCustomAndFollowThemeIsAvailable() {
        Application app = RuntimeEnvironment.getApplication();
        SharedPreferencesManager manager = SharedPreferencesManager.getInstance(app);
        android.content.SharedPreferences prefs = manager.sharedPreferences;
        prefs.edit().clear()
                .putString(Constants.PREF_APP_THEME, "Crimson Bloom")
                .putString("clock_card_color", "#123456")
                .commit();
        assertFalse(manager.isClockColorFollowTheme());
        assertEquals("#123456", manager.getClockCardColor());

        manager.followThemeForClockColor();
        assertTrue(manager.isClockColorFollowTheme());
        assertEquals("theme", manager.getClockColorMode());
        assertEquals(
                String.format("#%06X",
                        manager.resolveClockThemeColor(R.attr.fadClockBackground, 0) & 0xFFFFFF),
                manager.getClockCardColor());
        // The stored custom value is retained for a later switch back to Custom.
        assertEquals("#123456", prefs.getString("clock_card_color", null));

        manager.setClockCardColor("#654321");
        assertFalse(manager.isClockColorFollowTheme());
        assertEquals("#654321", manager.getClockCardColor());
    }

    @Test
    public void headerSurfaceUsesTheThemedHeaderColour() {
        Application app = RuntimeEnvironment.getApplication();
        for (FadCamTheme theme : FadCamTheme.values()) {
            Context context = new ContextThemeWrapper(app, theme.styleRes());
            Drawable header = context.getDrawable(R.drawable.header_bar_solid_bg);
            assertNotNull(theme.id() + " header", header);
            assertTrue(theme.id() + " header is a shape", header instanceof android.graphics.drawable.GradientDrawable);
            android.content.res.ColorStateList fill =
                    ((android.graphics.drawable.GradientDrawable) header).getColor();
            assertNotNull(theme.id() + " header fill", fill);
            assertEquals(theme.id() + " header fill",
                    color(context, R.attr.fadHeader), fill.getDefaultColor());
        }
    }

    @Test
    public void everyThemeCanInflateAThemedMaterialDialog() {
        Application app = RuntimeEnvironment.getApplication();
        for (FadCamTheme theme : FadCamTheme.values()) {
            Context context = new ContextThemeWrapper(app, theme.styleRes());
            androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(context)
                    .setTitle("Theme role check")
                    .setMessage("Dialog body")
                    .setPositiveButton("OK", null)
                    .create();
            dialog.show();
            assertNotNull(theme.id() + " dialog window", dialog.getWindow());
            dialog.dismiss();
        }
    }

    @Test
    public void coreTextRolesMeetNormalTextContrast() {
        Application app = RuntimeEnvironment.getApplication();
        for (FadCamTheme theme : FadCamTheme.values()) {
            Context context = new ContextThemeWrapper(app, theme.styleRes());
            int background = color(context, R.attr.fadBackground);
            int surface = color(context, R.attr.fadSurface);
            int elevated = color(context, R.attr.fadSurfaceElevated);
            int primary = color(context, R.attr.fadForegroundPrimary);
            int secondary = color(context, R.attr.fadForegroundSecondary);
            int accentForeground = color(context, R.attr.fadAccentForeground);
            int accent = color(context, R.attr.fadAccent);
            int onAccent = color(context, R.attr.fadOnAccent);

            assertContrast(theme, "primary/background", primary, background, 4.5);
            assertContrast(theme, "primary/surface", primary, surface, 4.5);
            assertContrast(theme, "secondary/background", secondary, background, 4.5);
            assertContrast(theme, "secondary/surface", secondary, surface, 4.5);
            assertContrast(theme, "primary/elevated", primary, elevated, 4.5);
            assertContrast(theme, "secondary/elevated", secondary, elevated, 4.5);
            assertContrast(theme, "accentForeground/background", accentForeground, background, 4.5);
            assertContrast(theme, "accentForeground/surface", accentForeground, surface, 4.5);
            assertContrast(theme, "accentForeground/elevated", accentForeground, elevated, 4.5);
            assertContrast(theme, "onAccent/accent", onAccent, accent, 3.0);
        }
    }

    private static void assertContrast(
            FadCamTheme theme,
            String label,
            int foreground,
            int background,
            double minimum
    ) {
        double contrast = ColorUtils.calculateContrast(foreground, background);
        assertTrue(theme.id() + " " + label + " = " + contrast + " < " + minimum,
                contrast >= minimum);
    }

    private static int color(Context context, int attr) {
        TypedValue value = new TypedValue();
        assertTrue(context.getTheme().resolveAttribute(attr, value, true));
        return value.data;
    }

    private static boolean booleanAttr(Context context, int attr) {
        TypedValue value = new TypedValue();
        assertTrue(context.getTheme().resolveAttribute(attr, value, true));
        return value.data != 0;
    }
}
