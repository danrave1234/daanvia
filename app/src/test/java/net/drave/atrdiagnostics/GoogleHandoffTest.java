package net.drave.atrdiagnostics;

import static org.junit.Assert.*;
import org.junit.Test;

public class GoogleHandoffTest {
    @Test public void onlyGoogleMapsLinksCountAsCopiedPlaces() {
        assertTrue(SearchPanel.googleMapsLink("SM Seaside City Cebu https://maps.app.goo.gl/AbC123"));
        assertTrue(SearchPanel.googleMapsLink("https://www.google.com/maps/place/Ayala+Center+Cebu/@10.31,123.90,17z"));
        assertTrue(SearchPanel.googleMapsLink("geo:10.3157,123.8854"));
        assertFalse(SearchPanel.googleMapsLink("https://youtu.be/xyz"));
        assertFalse(SearchPanel.googleMapsLink("see you at 5"));
    }
    @Test public void typedCoordinatesAreAPlace() {
        assertArrayEquals(new double[]{10.3157, 123.8854}, SearchPanel.coordinates("10.3157, 123.8854"), 0);
        assertArrayEquals(new double[]{-8, 115.5}, SearchPanel.coordinates("-8,115.5"), 0);
        for (String no : new String[]{"", "10.3157", "10.3157,", ",", "95, 123", "10, 200", "Jollibee, Cebu", "1,2,3", "10.3157, 123.8854 Cebu"}) assertNull(no, SearchPanel.coordinates(no));
    }
}
