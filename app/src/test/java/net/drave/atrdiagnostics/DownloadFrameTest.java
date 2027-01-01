package net.drave.atrdiagnostics;

import static org.junit.Assert.*;
import org.junit.Test;

public class DownloadFrameTest {
    @Test public void offsetMovesTheSpotByThatManyPixels() {
        double world = 512 * 1.75 * Math.pow(2, 10.4), lat = 10.3157, lon = 123.893;
        assertArrayEquals(new double[]{lat, lon}, AreaPicker.offset(lat, lon, 0, 0, world), 1e-9);
        double[] below = AreaPicker.offset(lat, lon, 0, 160, world), right = AreaPicker.offset(lat, lon, 100, 0, world);
        assertTrue("further down the screen is further south", below[0] < lat); assertEquals(lon, below[1], 1e-9);
        // At the same latitude, as many pixels down as right is the same distance.
        double perPixel = GeoMath.distance(lat, lon, right[0], right[1]) / 100;
        assertEquals(160 * perPixel, GeoMath.distance(lat, lon, below[0], below[1]), 160 * perPixel * 0.01);
        assertArrayEquals(new double[]{lat, lon}, AreaPicker.offset(below[0], below[1], 0, -160, world), 1e-9);
    }
}
