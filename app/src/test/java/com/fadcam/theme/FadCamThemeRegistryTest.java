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
import android.content.res.ColorStateList;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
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
            R.attr.fadFooterText,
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
            R.attr.fadNavigationPressed,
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
            R.attr.fadClockSecondary,
            R.attr.fadModeSwitcherSelectedText,
            R.attr.fadAvatarMoon,
            R.attr.fadAvatarStars,
            R.attr.fadAvatarSleepText,
            R.attr.fadIsLightTheme,
            R.attr.fadIsAmoledTheme,
            R.attr.fadSidebarGradientStart,
            R.attr.fadSidebarGradientEnd,
            R.attr.fadSheetGradientStart,
            R.attr.fadSheetGradientEnd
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
            assertContrast(theme, "onAccent/accent", onAccent, accent, 4.5);
        }
    }

    @Test
    public void surfaceHierarchyIsConsistentAcrossThemes() {
        Application app = RuntimeEnvironment.getApplication();
        for (FadCamTheme theme : FadCamTheme.values()) {
            Context context = new ContextThemeWrapper(app, theme.styleRes());
            double background = ColorUtils.calculateLuminance(color(context, R.attr.fadBackground));
            double surface = ColorUtils.calculateLuminance(color(context, R.attr.fadSurface));
            double elevated = ColorUtils.calculateLuminance(color(context, R.attr.fadSurfaceElevated));
            double recessed = ColorUtils.calculateLuminance(color(context, R.attr.fadSurfaceRecessed));
            double selected = ColorUtils.calculateLuminance(color(context, R.attr.fadSurfaceSelected));

            assertTrue(theme.id() + " surface must sit above background", surface > background);
            assertTrue(theme.id() + " elevated must sit above surface", elevated > surface);
            assertTrue(theme.id() + " recessed must sit below surface", recessed < surface);
            assertNotEquals(theme.id() + " selected must differ from surface", surface, selected, 0.00001);
        }
    }

    @Test
    public void focusIndicationMeetsNonTextContrast() {
        Application app = RuntimeEnvironment.getApplication();
        for (FadCamTheme theme : FadCamTheme.values()) {
            Context context = new ContextThemeWrapper(app, theme.styleRes());
            int focus = color(context, R.attr.fadFocus);
            int background = color(context, R.attr.fadBackground);
            int surface = color(context, R.attr.fadSurface);
            int selected = color(context, R.attr.fadSurfaceSelected);
            assertContrast(theme, "focus/background", focus, background, 3.0);
            assertContrast(theme, "focus/surface", focus, surface, 3.0);
            assertContrast(theme, "focus/selected", focus, selected, 3.0);
        }
    }

    @Test
    public void crimsonUsesIntentionalWhiteOnBrandRed() {
        Application app = RuntimeEnvironment.getApplication();
        Context crimson = new ContextThemeWrapper(app, FadCamTheme.CRIMSON_BLOOM.styleRes());
        assertEquals(0xFFEF4444, color(crimson, R.attr.fadAccent));
        assertEquals(0xFFFFFFFF, color(crimson, R.attr.fadModeSwitcherSelectedText));
        assertEquals(0xFFF44336, color(crimson, R.attr.fadClockBackground));
        assertEquals(0xFFFFFFFF, color(crimson, R.attr.fadClockForeground));
        assertEquals(0xFFF0F0F0, color(crimson, R.attr.fadClockSecondary));
        // Explicit design exception: white on the unchanged Crimson brand red is
        // intentionally below normal-text contrast. Do not weaken the global tests.
        assertTrue("Crimson white/red is an intentional exception",
                ColorUtils.calculateContrast(
                        color(crimson, R.attr.fadClockForeground),
                        color(crimson, R.attr.fadClockBackground)) < 4.5);
    }

    @Test
    public void componentForegroundRolesPreserveOtherThemes() {
        Application app = RuntimeEnvironment.getApplication();
        for (FadCamTheme theme : FadCamTheme.values()) {
            if (theme == FadCamTheme.CRIMSON_BLOOM) continue;
            Context context = new ContextThemeWrapper(app, theme.styleRes());
            assertEquals(theme.id() + " mode-switcher ink",
                    color(context, R.attr.fadOnAccent),
                    color(context, R.attr.fadModeSwitcherSelectedText));
            assertEquals(theme.id() + " clock supporting ink",
                    color(context, R.attr.fadForegroundSecondary),
                    color(context, R.attr.fadClockSecondary));
            assertContrast(theme, "clock foreground/background",
                    color(context, R.attr.fadClockForeground),
                    color(context, R.attr.fadClockBackground), 4.5);
        }
    }

    @Test
    public void remoteOverlayIsIndependentAndDarkForEveryTheme() {
        Application app = RuntimeEnvironment.getApplication();
        for (FadCamTheme theme : FadCamTheme.values()) {
            Context base = new ContextThemeWrapper(app, theme.styleRes());
            int baseBackground = color(base, R.attr.fadBackground);
            Context remote = new ContextThemeWrapper(base, R.style.ThemeOverlay_FadCam_Remote);
            assertEquals(theme.id() + " remote background", Color.BLACK,
                    color(remote, R.attr.fadBackground));
            assertEquals(theme.id() + " remote surface", 0xFF171717,
                    color(remote, R.attr.fadSurface));
            assertEquals(theme.id() + " remote primary", Color.WHITE,
                    color(remote, R.attr.fadForegroundPrimary));
            assertEquals(theme.id() + " remote elevated", 0xFF171717,
                    color(remote, R.attr.fadSurfaceElevated));
            assertEquals(theme.id() + " remote must not mutate base",
                    baseBackground, color(base, R.attr.fadBackground));
        }
    }

    @Test
    public void remoteSheetThemeKeepsDarkContextForEveryTheme() {
        Application app = RuntimeEnvironment.getApplication();
        for (FadCamTheme theme : FadCamTheme.values()) {
            Context base = new ContextThemeWrapper(app, theme.styleRes());
            Context remoteSheet = new ContextThemeWrapper(
                    base, R.style.CustomBottomSheetDialogTheme_Remote);
            assertEquals(theme.id() + " remote sheet surface", 0xFF171717,
                    color(remoteSheet, R.attr.fadSurface));
            assertEquals(theme.id() + " remote sheet heading", Color.WHITE,
                    color(remoteSheet, R.attr.colorHeading));
            assertEquals(theme.id() + " remote sheet section", 0xFFB0B0B0,
                    color(remoteSheet, R.attr.sectionHeaderColor));
            assertEquals(theme.id() + " remote sheet primary", Color.WHITE,
                    color(remoteSheet, R.attr.fadForegroundPrimary));
        }
    }

    @Test
    public void faditorHeaderKeepsOriginalDarkGreyForEveryTheme() {
        Application app = RuntimeEnvironment.getApplication();
        for (FadCamTheme theme : FadCamTheme.values()) {
            Context context = new ContextThemeWrapper(app, theme.styleRes());
            Drawable header = context.getDrawable(R.drawable.bg_faditor_header);
            assertNotNull(theme.id() + " faditor header", header);
            assertTrue(header instanceof GradientDrawable);
            ColorStateList fill = ((GradientDrawable) header).getColor();
            assertNotNull(fill);
            assertEquals(theme.id() + " faditor header fill",
                    0xFF181A1B, fill.getDefaultColor());
        }
    }

    @Test
    public void recordingActionTokensStayVibrantAndThemeIndependent() {
        Application app = RuntimeEnvironment.getApplication();
        int[][] expected = {
                {R.color.fad_action_start, 0xFF00C853},
                {R.color.fad_action_start_dark, 0xFF008A35},
                {R.color.fad_action_pause, 0xFFFF9500},
                {R.color.fad_action_pause_dark, 0xFFE65100},
                {R.color.fad_action_stop, 0xFFFF3B30},
                {R.color.fad_action_stop_dark, 0xFFC62828}
        };
        for (FadCamTheme theme : FadCamTheme.values()) {
            Context context = new ContextThemeWrapper(app, theme.styleRes());
            for (int[] pair : expected) {
                assertEquals(theme.id() + " action token",
                        pair[1], context.getColor(pair[0]));
            }
            assertEquals(theme.id() + " action foreground",
                    0xFFFFFFFF, context.getColor(R.color.fad_action_start_foreground));
        }
        // Explicit functional-action exception: white on the bright gradient tops is
        // intentionally below normal-text contrast. Global tests are unchanged.
        assertTrue("Start white/top is an intentional exception",
                ColorUtils.calculateContrast(0xFFFFFFFF, 0xFF00C853) < 4.5);
        assertTrue("Pause white/top is an intentional exception",
                ColorUtils.calculateContrast(0xFFFFFFFF, 0xFFFF9500) < 4.5);

        ColorStateList actionContent = app.getColorStateList(R.color.fad_action_control_content);
        assertNotNull(actionContent);
        assertEquals("enabled action content stays white",
                0xFFFFFFFF, actionContent.getColorForState(
                        new int[]{android.R.attr.state_enabled}, Color.TRANSPARENT));
        assertEquals("disabled action content follows the dimmed plate",
                0x66FFFFFF, actionContent.getColorForState(
                        new int[]{-android.R.attr.state_enabled}, Color.TRANSPARENT));
    }

    @Test
    public void silentForestRestoresTheOriginalTealIdentity() {
        Application app = RuntimeEnvironment.getApplication();
        int[][] expected = {
                {R.color.fad_forest_background, 0xFF0A1A17},
                {R.color.fad_forest_surface, 0xFF102723},
                {R.color.fad_forest_surface_elevated, 0xFF1A3A33},
                {R.color.fad_forest_accent, 0xFF26A69A},
                {R.color.fad_forest_accent_foreground, 0xFF4DB6AC},
                {R.color.fad_forest_on_accent, 0xFF00110D},
                {R.color.fad_forest_selected_surface, 0xFF1B463E},
                {R.color.fad_forest_fg_secondary, 0xFF80CBC4}
        };
        for (int[] pair : expected) {
            assertEquals("Silent Forest teal token", pair[1], app.getColor(pair[0]));
        }
    }

    @Test
    public void dividersStayVisibleOnRowsAndElevatedCards() {
        Application app = RuntimeEnvironment.getApplication();
        for (FadCamTheme theme : FadCamTheme.values()) {
            Context context = new ContextThemeWrapper(app, theme.styleRes());
            int divider = color(context, R.attr.fadDivider);
            int surface = color(context, R.attr.fadSurface);
            int elevated = color(context, R.attr.fadSurfaceElevated);
            // A divider must read on both the row surface and the lighter card surface.
            assertTrue(theme.id() + " divider/surface",
                    ColorUtils.calculateContrast(divider, surface) > 1.2);
            assertTrue(theme.id() + " divider/elevated",
                    ColorUtils.calculateContrast(divider, elevated) > 1.2);
        }
    }

    @Test
    public void pressedOverlayIsLightOnDarkThemesAndDarkOnSnowVeil() {
        Application app = RuntimeEnvironment.getApplication();
        for (FadCamTheme theme : FadCamTheme.values()) {
            Context context = new ContextThemeWrapper(app, theme.styleRes());
            int overlay = color(context, R.attr.fadPressedOverlay);
            assertEquals(theme.id() + " pressed alpha", 0x0F, Color.alpha(overlay));
            if (theme.isLightTheme()) {
                assertEquals(theme.id() + " pressed overlay must be dark", 0, Color.red(overlay));
                assertEquals(0, Color.green(overlay));
                assertEquals(0, Color.blue(overlay));
            } else {
                assertEquals(theme.id() + " pressed overlay must be light", 255, Color.red(overlay));
                assertEquals(255, Color.green(overlay));
                assertEquals(255, Color.blue(overlay));
            }
        }
    }

    @Test
    public void navigationRolesStayMonochromeAcrossThemes() {
        Application app = RuntimeEnvironment.getApplication();
        for (FadCamTheme theme : FadCamTheme.values()) {
            Context context = new ContextThemeWrapper(app, theme.styleRes());
            assertEquals(Color.BLACK, color(context, R.attr.fadNavigationFoundation));
            assertEquals(Color.WHITE, color(context, R.attr.fadNavigationForeground));
            assertEquals(0xFF808080, color(context, R.attr.fadNavigationInactive));
            assertEquals(0x0FFFFFFF, color(context, R.attr.fadNavigationPressed));
        }
    }

    @Test
    public void explicitThemesDoNotChangeUnderSystemNightMode() {
        Application app = RuntimeEnvironment.getApplication();
        android.content.res.Configuration night = new android.content.res.Configuration(
                app.getResources().getConfiguration());
        night.uiMode = (night.uiMode & ~android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                | android.content.res.Configuration.UI_MODE_NIGHT_YES;
        Context nightBase = app.createConfigurationContext(night);
        int[] roles = {
                R.attr.fadBackground,
                R.attr.fadSurface,
                R.attr.fadSurfaceElevated,
                R.attr.fadSurfaceSelected,
                R.attr.fadAccent,
                R.attr.fadHeader,
                R.attr.fadForegroundPrimary,
                R.attr.fadForegroundSecondary,
                R.attr.fadFooterText,
                R.attr.fadPressedOverlay,
                R.attr.fadSidebarGradientStart,
                R.attr.fadSheetGradientStart
        };
        for (FadCamTheme theme : FadCamTheme.values()) {
            Context day = new ContextThemeWrapper(app, theme.styleRes());
            Context nightContext = new ContextThemeWrapper(nightBase, theme.styleRes());
            for (int attr : roles) {
                assertEquals(theme.id() + " night-mode drift for " + attr,
                        color(day, attr), color(nightContext, attr));
            }
        }
    }

    @Test
    public void scopedThemesProvideRolesUsedBySharedSheets() {
        Application app = RuntimeEnvironment.getApplication();
        int[] styles = {
                R.style.Theme_FadCam_FaditorEditor,
                R.style.Theme_FadCam_TransparentDialog
        };
        int[] roles = {
                R.attr.fadSurfaceSelected,
                R.attr.fadForegroundPrimary,
                R.attr.fadForegroundSecondary,
                R.attr.fadFooterText,
                R.attr.fadPressedOverlay,
                R.attr.fadFocus,
                R.attr.fadSidebarGradientStart,
                R.attr.fadSidebarGradientEnd,
                R.attr.fadSheetGradientStart,
                R.attr.fadSheetGradientEnd
        };
        for (int style : styles) {
            Context context = new ContextThemeWrapper(app, style);
            for (int attr : roles) {
                TypedValue value = new TypedValue();
                assertTrue("scoped style " + style + " missing role " + attr,
                        context.getTheme().resolveAttribute(attr, value, true));
            }
        }
    }

    @Test
    public void footerTextMeetsSixToOneOnBothVariants() {
        Application app = RuntimeEnvironment.getApplication();
        for (FadCamTheme theme : FadCamTheme.values()) {
            Context context = new ContextThemeWrapper(app, theme.styleRes());
            int cardSurface = FadCamThemeRegistry.settingsCardFooterSurface(context);
            int sheetSurface = FadCamThemeRegistry.bottomSheetFooterSurface(context);
            int footerInk = color(context, R.attr.fadFooterText);
            assertContrast(theme, "footer/card", footerInk, cardSurface, 6.0);
            assertContrast(theme, "footer/sheet", footerInk, sheetSurface, 6.0);
        }
    }

    @Test
    public void sidebarAndSheetGradientsAreIndependentAndDirectional() {
        Application app = RuntimeEnvironment.getApplication();
        for (FadCamTheme theme : FadCamTheme.values()) {
            Context context = new ContextThemeWrapper(app, theme.styleRes());
            int sidebarStart = color(context, R.attr.fadSidebarGradientStart);
            int sidebarEnd = color(context, R.attr.fadSidebarGradientEnd);
            int sheetStart = color(context, R.attr.fadSheetGradientStart);
            int sheetEnd = color(context, R.attr.fadSheetGradientEnd);

            assertNotEquals(theme.id() + " sidebar/sheet starts must differ",
                    sidebarStart, sheetStart);
            if (!theme.isLightTheme()) {
                assertEquals(theme.id() + " sidebar bottom must be black", Color.BLACK, sidebarEnd);
            } else {
                assertNotEquals("Snow sidebar must not end in black", Color.BLACK, sidebarEnd);
            }

            assertGradient(context, theme, R.drawable.home_sidesheet_gradient_bg_dynamic,
                    sidebarStart, sidebarEnd);
            assertGradient(context, theme, R.drawable.sidesheet_gradient_bg_dynamic,
                    sidebarStart, sidebarEnd);
            assertGradient(context, theme, R.drawable.picker_bottom_sheet_gradient_bg_dynamic,
                    sheetStart, sheetEnd);
            assertGradient(context, theme, R.drawable.picker_bottom_sheet_dark_gradient_bg,
                    sheetStart, sheetEnd);

            int primary = color(context, R.attr.fadForegroundPrimary);
            int secondary = color(context, R.attr.fadForegroundSecondary);
            for (int bg : new int[]{sidebarStart, sidebarEnd, sheetStart, sheetEnd}) {
                assertContrast(theme, "primary/gradient", primary, bg, 4.5);
                assertContrast(theme, "secondary/gradient", secondary, bg, 4.5);
            }
        }
    }

    @Test
    public void cardsRemainDistinctAtGradientTopEndpoints() {
        Application app = RuntimeEnvironment.getApplication();
        for (FadCamTheme theme : FadCamTheme.values()) {
            Context context = new ContextThemeWrapper(app, theme.styleRes());
            int card = color(context, R.attr.fadSurfaceElevated);
            int sidebarTop = color(context, R.attr.fadSidebarGradientStart);
            int sheetTop = color(context, R.attr.fadSheetGradientStart);
            assertTrue(theme.id() + " sidebar cards must remain visible",
                    ColorUtils.calculateContrast(card, sidebarTop) > 1.05);
            assertTrue(theme.id() + " sheet cards must remain visible",
                    ColorUtils.calculateContrast(card, sheetTop) > 1.05);
        }
    }

    @Test
    public void tertiaryTextMeetsNormalTextContrastOnElevatedAndSelected() {
        Application app = RuntimeEnvironment.getApplication();
        for (FadCamTheme theme : FadCamTheme.values()) {
            Context context = new ContextThemeWrapper(app, theme.styleRes());
            int tertiary = color(context, R.attr.fadForegroundTertiary);
            int elevated = color(context, R.attr.fadSurfaceElevated);
            int selected = color(context, R.attr.fadSurfaceSelected);
            assertContrast(theme, "tertiary/elevated", tertiary, elevated, 4.5);
            assertContrast(theme, "tertiary/selected", tertiary, selected, 4.5);
        }
    }

    @Test
    public void themePreviewsMatchCanonicalPalette() {
        Application app = RuntimeEnvironment.getApplication();
        for (FadCamTheme theme : FadCamTheme.values()) {
            Context context = new ContextThemeWrapper(app, theme.styleRes());
            Drawable drawable = context.getDrawable(theme.previewRes());
            assertNotNull(theme.id() + " preview", drawable);
            assertTrue(theme.id() + " preview layers", drawable instanceof LayerDrawable);
            LayerDrawable layers = (LayerDrawable) drawable;
            assertEquals(theme.id() + " preview layer count", 3, layers.getNumberOfLayers());
            assertEquals(theme.id() + " preview background",
                    color(context, R.attr.fadBackground), solidColor(layers.getDrawable(0)));
            assertEquals(theme.id() + " preview surface",
                    color(context, R.attr.fadSurface), solidColor(layers.getDrawable(1)));
            assertEquals(theme.id() + " preview accent",
                    color(context, R.attr.fadAccent), solidColor(layers.getDrawable(2)));
            int[] swatches = FadCamThemeRegistry.previewSwatches(app, theme);
            assertEquals(theme.id() + " preview swatch background",
                    swatches[0], color(context, R.attr.fadBackground));
            assertEquals(theme.id() + " preview swatch surface",
                    swatches[1], color(context, R.attr.fadSurface));
            assertEquals(theme.id() + " preview swatch accent",
                    swatches[2], color(context, R.attr.fadAccent));
        }
    }

    private static void assertGradient(
            Context context,
            FadCamTheme theme,
            int drawableRes,
            int expectedStart,
            int expectedEnd
    ) {
        Drawable drawable = context.getDrawable(drawableRes);
        assertNotNull(theme.id() + " gradient " + drawableRes, drawable);
        assertTrue(theme.id() + " gradient type", drawable instanceof GradientDrawable);
        int[] colors = ((GradientDrawable) drawable).getColors();
        assertNotNull(theme.id() + " gradient colors", colors);
        assertEquals(theme.id() + " gradient start", expectedStart, colors[0]);
        assertEquals(theme.id() + " gradient end", expectedEnd, colors[colors.length - 1]);
    }

    private static int solidColor(Drawable drawable) {
        assertTrue("expected GradientDrawable", drawable instanceof GradientDrawable);
        ColorStateList fill = ((GradientDrawable) drawable).getColor();
        assertNotNull("missing solid fill", fill);
        return fill.getDefaultColor();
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
