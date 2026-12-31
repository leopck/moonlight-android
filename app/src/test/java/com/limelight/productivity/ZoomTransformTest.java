package com.limelight.productivity;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class ZoomTransformTest {
    @Test
    public void capsAtFourTimesAndKeepsExplodedAreasReachable() {
        ZoomTransform zoom = new ZoomTransform();
        zoom.zoom(10f, 500, 300, 1000, 600);
        assertEquals(4f, zoom.getScale(), 0.001f);
        assertEquals(-1500f, zoom.getTranslationX(), 0.001f);
        assertEquals(-900f, zoom.getTranslationY(), 0.001f);
        float[] point = zoom.mapToPicture(0, 0, 1000, 600);
        assertEquals(375f, point[0], 0.001f);
        assertEquals(225f, point[1], 0.001f);
        zoom.pan(-100000, 0, 1000, 600);
        assertEquals(-3000f, zoom.getTranslationX(), 0.001f);
    }

    @Test
    public void resetRestoresOriginalPictureCoordinates() {
        ZoomTransform zoom = new ZoomTransform();
        zoom.zoom(2f, 100, 100, 1000, 600);
        zoom.reset();
        float[] point = zoom.mapToPicture(123, 234, 1000, 600);
        assertEquals(123f, point[0], 0.001f);
        assertEquals(234f, point[1], 0.001f);
    }
}
