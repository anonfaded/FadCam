package com.fadcam.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;

import com.fadcam.R;
import com.fadcam.shortcuts.QuickTilesManager;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 31, qualifiers = "w360dp-h780dp-mdpi")
public class ShortcutsSettingsFragmentTest {

    private FragmentActivity launch() {
        FragmentActivity activity = Robolectric.buildActivity(FragmentActivity.class)
                .setup().get();
        activity.setTheme(R.style.Base_Theme_FadCam);
        Fragment fragment = new ShortcutsSettingsFragment();
        activity.getSupportFragmentManager()
                .beginTransaction()
                .add(android.R.id.content, fragment)
                .commitNow();
        return activity;
    }

    @Test
    public void quickSettingsTilesSectionIsRendered() {
        FragmentActivity activity = launch();
        assertNotNull(activity.findViewById(R.id.quick_tiles_group_card));
        View recordRow = activity.findViewById(R.id.cell_tile_record);
        assertNotNull(recordRow);
        assertEquals(View.VISIBLE, recordRow.getVisibility());

        TextView title = activity.findViewById(R.id.title_tile_record);
        TextView badge = activity.findViewById(R.id.badge_tile_record);
        assertNotNull(title);
        assertNotNull(badge);
        assertEquals(activity.getString(R.string.quick_tile_video_title), title.getText().toString());
        assertEquals(activity.getString(R.string.quick_tile_badge_video), badge.getText().toString());
        assertTrue(recordRow.getContentDescription().length() > 0);
        assertNotNull(activity.findViewById(R.id.quick_tiles_helper));

        // Screen recording tile is Full-only; Lite must hide its row and divider.
        boolean screenAvailable = QuickTilesManager.isAvailable(
                activity, QuickTilesManager.ID_SCREEN_RECORDING_TILE);
        View screenRow = activity.findViewById(R.id.cell_tile_screen);
        assertEquals(screenAvailable ? View.VISIBLE : View.GONE, screenRow.getVisibility());
    }

    @Test
    @Config(sdk = 30, qualifiers = "w360dp-h780dp-mdpi")
    public void android11ShowsSameTileSectionWithLegacyAddPath() {
        FragmentActivity activity = launch();
        assertFalse(QuickTilesManager.canRequestAddTile());
        assertNotNull(activity.findViewById(R.id.quick_tiles_group_card));
        View recordRow = activity.findViewById(R.id.cell_tile_record);
        assertNotNull(recordRow);
        assertEquals(View.VISIBLE, recordRow.getVisibility());
        assertNotNull(activity.findViewById(R.id.quick_tiles_helper));
    }

    @Test
    public void tileRenameUpdatesRowAndPreferenceInAnyScript() {
        FragmentActivity activity = launch();
        String renamed = "كاميرا";
        QuickTilesManager.setCustomLabel(activity, QuickTilesManager.ID_RECORDING_TILE, renamed);
        ShortcutsSettingsFragment fragment = (ShortcutsSettingsFragment) activity
                .getSupportFragmentManager().findFragmentById(android.R.id.content);
        assertNotNull(fragment);
        // Re-open replaces the fragment so bindTileRows picks up the persisted custom name.
        activity.getSupportFragmentManager().beginTransaction().remove(fragment).commitNow();
        ShortcutsSettingsFragment reopened = new ShortcutsSettingsFragment();
        activity.getSupportFragmentManager().beginTransaction()
                .add(android.R.id.content, reopened).commitNow();
        TextView title = activity.findViewById(R.id.title_tile_record);
        assertNotNull(title);
        assertEquals(renamed, title.getText().toString());
        assertEquals(renamed, QuickTilesManager.resolveLabel(
                activity, QuickTilesManager.ID_RECORDING_TILE, "fallback"));
        // Default title strings stay localized while the custom name persists verbatim.
        TextView screenTitle = activity.findViewById(R.id.title_tile_screen);
        if (screenTitle != null) {
            assertNotNull(screenTitle.getText().toString());
        }
        QuickTilesManager.reset(activity, QuickTilesManager.ID_RECORDING_TILE);
    }

    @Test
    public void tileSubtitleIsOptionalAndCanBeExplicitlyHidden() {
        FragmentActivity activity = launch();
        assertNull(QuickTilesManager.getCustomSubtitle(
                activity, QuickTilesManager.ID_RECORDING_TILE));
        QuickTilesManager.setCustomSubtitle(
                activity, QuickTilesManager.ID_RECORDING_TILE, "CCTV cam");
        assertEquals("CCTV cam", QuickTilesManager.getCustomSubtitle(
                activity, QuickTilesManager.ID_RECORDING_TILE));
        QuickTilesManager.setCustomSubtitle(
                activity, QuickTilesManager.ID_RECORDING_TILE, "");
        String hidden = QuickTilesManager.getCustomSubtitle(
                activity, QuickTilesManager.ID_RECORDING_TILE);
        assertNotNull(hidden);
        assertEquals("", hidden);
        QuickTilesManager.reset(activity, QuickTilesManager.ID_RECORDING_TILE);
        assertNull(QuickTilesManager.getCustomSubtitle(
                activity, QuickTilesManager.ID_RECORDING_TILE));
    }
}
