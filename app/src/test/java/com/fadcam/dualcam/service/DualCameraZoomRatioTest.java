package com.fadcam.dualcam.service;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** Unit tests for DualCameraRecordingService zoom clamping, pan rotation, and crop bounds. */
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
        assertEquals(0.0f, DualCameraRecordingService.clampPan(Float.NaN), DELTA);
        assertEquals(1.0f, DualCameraRecordingService.clampPan(2.5f), DELTA);
        assertEquals(-1.0f, DualCameraRecordingService.clampPan(-3.0f), DELTA);
    }

    @Test
    public void resetToOneXRestoresFullActiveArray() {
        int[] bounds = DualCameraRecordingService.computeCropBounds(
                0, 0, 4000, 3000, 1.0f, 0.7f, -0.5f);
        assertArrayEquals(new int[] { 0, 0, 4000, 3000 }, bounds);
    }

    @Test
    public void centeredCropAtTwoXHalvesDimensions() {
        int[] bounds = DualCameraRecordingService.computeCropBounds(
                0, 0, 4000, 3000, 2.0f, 0.0f, 0.0f);
        assertArrayEquals(new int[] { 1000, 750, 3000, 2250 }, bounds);
    }

    @Test
    public void pannedCropStaysWithinActiveArrayEdges() {
        int[] bottomRight = DualCameraRecordingService.computeCropBounds(
                0, 0, 4000, 3000, 2.0f, 1.0f, 1.0f);
        assertArrayEquals(new int[] { 2000, 1500, 4000, 3000 }, bottomRight);

        int[] topLeft = DualCameraRecordingService.computeCropBounds(
                0, 0, 4000, 3000, 2.0f, -1.0f, -1.0f);
        assertArrayEquals(new int[] { 0, 0, 2000, 1500 }, topLeft);
    }

    @Test
    public void displayPanRotatesIntoSensorSpace() {
        assertArrayEquals(new float[] { 0.4f, -0.2f },
                DualCameraRecordingService.rotateDisplayPanToSensor(0.4f, -0.2f, 0), DELTA);
        assertArrayEquals(new float[] { -0.2f, -0.4f },
                DualCameraRecordingService.rotateDisplayPanToSensor(0.4f, -0.2f, 90), DELTA);
        assertArrayEquals(new float[] { -0.4f, 0.2f },
                DualCameraRecordingService.rotateDisplayPanToSensor(0.4f, -0.2f, 180), DELTA);
        assertArrayEquals(new float[] { 0.2f, 0.4f },
                DualCameraRecordingService.rotateDisplayPanToSensor(0.4f, -0.2f, 270), DELTA);
    }
}
