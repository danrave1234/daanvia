package net.drave.atrdiagnostics;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.Test;

public class AreaNamesTest {
    /** The half-degree map squares of a rectangle. */
    private static List<double[]> squares(double w, double s, double e, double n) {
        ArrayList<double[]> out = new ArrayList<>();
        for (double x = w; x < e; x += .5) for (double y = s; y < n; y += .5) out.add(new double[]{x, y, x + .5, y + .5});
        return out;
    }
    @Test public void aSmallAreaKeepsTheTownInItsMiddle() {
        assertEquals("Tagbilaran City area", AreaNames.of("Tagbilaran City area", squares(123.5, 9.5, 124.5, 10.5)));
    }
    @Test public void aBigAreaIsNamedAfterTheCitiesItCovers() {
        assertEquals("Cebu City and Bacolod area", AreaNames.of("Tagbilaran City area", squares(122.5, 9, 125, 11.5)));
        assertEquals("Manila and Baguio area", AreaNames.of("Tarlac City area", squares(119.5, 14, 121.5, 17)));
    }
    @Test public void aSecondCityNextDoorAddsNothing() {
        assertEquals("Cagayan de Oro area", AreaNames.of("El Salvador area", squares(124, 8, 125.5, 8.5)));  // Iligan is inside too, 52 km away
    }
    @Test public void namesNotMadeFromATownStay() {
        assertEquals("Philippines", AreaNames.of("Philippines", squares(117, 5, 127, 20)));
        assertEquals("Mapun area", AreaNames.of("Mapun area", squares(118, 6.5, 120, 7)));
    }
    @Test public void nothingInsideIsNotBig() {
        assertFalse(AreaNames.big(Collections.emptyList()));
        assertEquals("My area", AreaNames.of("My area", Collections.emptyList()));
    }
}
