package com.fadcam.utils.camera;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

/** Quick-preset derivation must never offer a value outside the camera's zoom range. */
public class ZoomCapabilitiesTest {

    @Test
    public void fullRangePortraitOffersThreeStandards() {
        assertEquals(Arrays.asList(0.5f, 1.0f, 2.0f, 5.0f),
                ZoomCapabilities.buildQuickZoomPresets(0.5f, 5.0f, false));
    }

    @Test
    public void actualMinimumIsUsedInsteadOfHalf() {
        assertEquals(Arrays.asList(0.6f, 1.0f, 2.0f, 5.0f),
                ZoomCapabilities.buildQuickZoomPresets(0.6f, 10.0f, false));
    }

    @Test
    public void noTelephotoPresetWhenHardwareCannotReachIt() {
        List<Float> presets = ZoomCapabilities.buildQuickZoomPresets(1.0f, 1.8f, false);
        assertEquals(Arrays.asList(1.0f), presets);
        assertFalse(presets.contains(2.0f));
    }

    @Test
    public void compactHostDropsTheFourthPreset() {
        assertEquals(Arrays.asList(0.5f, 1.0f, 2.0f),
                ZoomCapabilities.buildQuickZoomPresets(0.5f, 5.0f, true));
    }

    @Test
    public void rangeEntirelyAboveOneNeverOffersOne() {
        assertEquals(Arrays.asList(1.2f, 2.0f),
                ZoomCapabilities.buildQuickZoomPresets(1.2f, 4.0f, false));
    }

    @Test
    public void threeIsNotOfferedAsAPreset() {
        List<Float> presets = ZoomCapabilities.buildQuickZoomPresets(1.0f, 12.9f, false);
        assertFalse(presets.contains(3.0f));
    }

    @Test
    public void fixedTeleLensDoesNotDuplicateItsSinglePreset() {
        assertEquals(Arrays.asList(2.0f),
                ZoomCapabilities.buildQuickZoomPresets(2.0f, 2.01f, false));
    }
}
