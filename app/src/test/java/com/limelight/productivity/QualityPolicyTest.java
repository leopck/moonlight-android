package com.limelight.productivity;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class QualityPolicyTest {
    private final QualityPolicy policy = new QualityPolicy();

    @Test
    public void meteredAutomaticUsesEightMbpsAndBoundedSettings() {
        QualityPolicy.Values values = policy.resolve(QualityPolicy.AUTOMATIC, true,
                2560, 1440, 3840, 2160, 120, 50000);
        assertEquals(1920, values.width);
        assertEquals(1080, values.height);
        assertEquals(60, values.fps);
        assertEquals(8000, values.bitrateKbps);
        assertTrue(values.mobileData);
    }

    @Test
    public void mobileNeverUsesNonStandardWidth() {
        QualityPolicy.Values values = policy.resolve(QualityPolicy.MOBILE, true,
                2560, 1440, 1600, 900, 60, 10000);
        assertEquals(1280, values.width);
        assertEquals(720, values.height);
        values = policy.resolve(QualityPolicy.MOBILE, false,
                2560, 1440, 1920, 720, 60, 10000);
        assertEquals(1920, values.width);
        assertEquals(1080, values.height);
    }

    @Test
    public void explicitGameChoiceWinsOnMeteredNetwork() {
        QualityPolicy.Values values = policy.resolve(QualityPolicy.GAME, true,
                2560, 1440, 1280, 720, 60, 20000);
        assertEquals(1280, values.width);
        assertEquals(20000, values.bitrateKbps);
        assertFalse(values.mobileData);
    }

    @Test
    public void workKeepsNativeResolutionAndImprovesTextBitrate() {
        QualityPolicy.Values values = policy.resolve(QualityPolicy.WORK, false,
                2560, 1440, 1280, 720, 30, 10000);
        assertEquals(2560, values.width);
        assertEquals(1440, values.height);
        assertEquals(60, values.fps);
        assertEquals(30000, values.bitrateKbps);
    }
}
