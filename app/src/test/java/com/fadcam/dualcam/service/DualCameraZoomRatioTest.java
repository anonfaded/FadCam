package com.fadcam.dualcam.service;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** Unit tests for DualCameraRecordingService zoom ratio clamping. */
public class DualCameraZoomRatioTest {

    private static final float DELTA = 0.0001f;

    @Test
    public void ultraWideRequestClampsToHardwareLowerBound() {
        // e.g. Galaxy S23 logical back camera advertises [0.6, 10.0] while UI offers 0.5x
        assertEquals(0.6f, DualCameraRecordingService.clampZoomRatio(0.5f, 0.6f, 10.0f), DELTA);
    }

    @Test
    public void inRangeZoomValuesArePreserved() {
        assertEquals(0.6f, DualCameraRecordingService.clampZoomRatio(0.6f, 0.6f, 10.0f), DELTA);
        assertEquals(1.0f, DualCameraRecordingService.clampZoomRatio(1.0f, 0.6f, 10.0f), DELTA);
        assertEquals(2.0f, DualCameraRecordingService.clampZoomRatio(2.0f, 0.6f, 10.0f), DELTA);
    }

    @Test
    public void zoomAboveHardwareMaxClampsToUpperBound() {
        assertEquals(10.0f, DualCameraRecordingService.clampZoomRatio(15.0f, 0.6f, 10.0f), DELTA);
    }

    @Test
    public void frontCameraWithoutUltraWideClampsToOneX() {
        assertEquals(1.0f, DualCameraRecordingService.clampZoomRatio(0.5f, 1.0f, 8.0f), DELTA);
    }

    @Test
    public void nonFiniteInputsFallbackSafely() {
        assertEquals(1.0f, DualCameraRecordingService.clampZoomRatio(Float.NaN, 0.6f, 10.0f), DELTA);
        assertEquals(1.0f, DualCameraRecordingService.clampZoomRatio(0.5f, -1.0f, 5.0f), DELTA);
    }
}
