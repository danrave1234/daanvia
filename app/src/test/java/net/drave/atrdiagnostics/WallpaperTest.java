package net.drave.atrdiagnostics;
import static org.junit.Assert.*;
import org.junit.Test;
/** Where the rider's picture goes on the bike display (Wallpaper). */
public class WallpaperTest {
    private static void at(float l, float t, float r, float b, float[] got) { assertArrayEquals(new float[]{l, t, r, b}, got, 0.01f); }
    @Test public void atFullSizeItFillsTheScreenWithoutStretching() {
        at(0, -160, 800, 640, Wallpaper.place(1000, 1000, 800, 480, .5f, .5f, 1));   // square: top and bottom cropped
        at(-400, 0, 1200, 480, Wallpaper.place(1600, 480, 800, 480, .5f, .5f, 1));   // panorama: sides cropped
    }
    @Test public void smallerLeavesABorderAndItMoves() {
        at(200, 120, 600, 360, Wallpaper.place(800, 480, 800, 480, .5f, .5f, .5f));
        at(-200, -120, 200, 120, Wallpaper.place(800, 480, 800, 480, 0, 0, .5f));
    }
    @Test public void aSavedPlaceIsReadBackAndKeptInRange() {
        assertArrayEquals(new float[]{.25f, .75f, 1.5f}, Wallpaper.parse("0.25,0.75,1.5"), 0);
        assertArrayEquals(new float[]{0, 1, Wallpaper.MAX_SCALE}, Wallpaper.parse("-3,9,99"), 0);
        for (String bad : new String[]{null, "", "1,2", "a,b,c", "NaN,0,1"}) assertArrayEquals(new float[]{.5f, .5f, 1}, Wallpaper.parse(bad), 0);
    }
}
