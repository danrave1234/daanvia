package net.drave.atrdiagnostics;

import static org.junit.Assert.*;
import org.json.JSONArray;
import org.junit.Test;

public class TurnCardTest {
    private static final String ROUTE = "[{\"type\":1,\"instruction\":\"Head north\",\"street_names\":[\"Osmeña Blvd\"]},"
        + "{\"type\":10,\"instruction\":\"Turn right onto Colon Street\",\"street_names\":[\"Colon Street\"]},"
        + "{\"type\":18,\"instruction\":\"Keep right\",\"begin_street_names\":[\"Mandaue Flyover\"],\"structure\":\"overpass\"},"
        + "{\"type\":4,\"instruction\":\"You have arrived\"}]";

    @Test public void aTurnShowsItsIconStreetAndTheNextTurn() throws Exception {
        TurnCard c = TurnCard.of(new JSONArray(ROUTE), 1, "Turn right onto Colon Street", "Ayala Center Cebu");
        assertFalse(c.arriving); assertEquals(10, c.type); assertEquals(IconDrawable.RIGHT, c.icon); assertEquals("Colon Street", c.street);
        assertEquals(18, c.next.optInt("type"));
        assertEquals("Keep right · overpass · Mandaue Flyover", TurnCard.thenLabel(c.next, "Ayala Center Cebu"));
    }
    @Test public void theTurnBeforeArrivalNamesThePlace() throws Exception {
        JSONArray m = new JSONArray(ROUTE);
        assertEquals("Ayala Center Cebu", TurnCard.thenLabel(m.getJSONObject(3), "Ayala Center Cebu"));
        assertEquals("Arrive", TurnCard.thenLabel(m.getJSONObject(3), ""));
    }
    @Test public void arrivingNamesTheDestinationAndHasNoNextTurn() throws Exception {
        TurnCard c = TurnCard.of(new JSONArray(ROUTE), 1, "Destination nearby", "Ayala Center Cebu");
        assertTrue(c.arriving); assertEquals(4, c.type); assertEquals(IconDrawable.FLAG, c.icon); assertEquals("Ayala Center Cebu", c.street); assertNull(c.next);
        assertEquals("Destination", TurnCard.of(new JSONArray(ROUTE), 1, "Destination nearby", "").street);
    }
    @Test public void noManeuverGoesStraightOnWithTheInstruction() throws Exception {
        TurnCard c = TurnCard.of(new JSONArray(), 0, "Choose a destination", "");
        assertEquals(8, c.type); assertEquals(IconDrawable.STRAIGHT, c.icon); assertEquals("Choose a destination", c.street); assertNull(c.next);
    }
    @Test public void speedRoundsToWholeKilometresPerHour() {
        assertEquals("0 km/h", Gabi.speed(0)); assertEquals("36 km/h", Gabi.speed(10)); assertEquals("43 km/h", Gabi.speed(11.9f));
    }
    @Test public void everyStopOfATripIsCalledByItsName() throws Exception {
        JSONArray m = new JSONArray("[{\"type\":1,\"leg\":0,\"instruction\":\"Head north\"},"
            + "{\"type\":4,\"leg\":0,\"instruction\":\"You have arrived at your destination.\",\"verbal_pre_transition_instruction\":\"You have arrived at your destination.\"},"
            + "{\"type\":1,\"leg\":1,\"instruction\":\"Head east\"},"
            + "{\"type\":5,\"leg\":1,\"instruction\":\"Your destination is on the right.\"}]");
        Maneuvers.nameStops(m, java.util.Arrays.asList(new TripStop("Danao", 10.52, 124.02), new TripStop("Cash $1 & Carry", 11.04, 124)));
        assertEquals("Danao", TurnCard.thenLabel(m.getJSONObject(1), "Trip to Bogo City"));
        assertEquals("You have arrived at Danao.", m.getJSONObject(1).getString("verbal_pre_transition_instruction"));
        assertEquals("Danao", TurnCard.of(m, 1, "You have arrived at Danao.", "Trip to Bogo City").street);
        assertEquals("Cash $1 & Carry is on the right.", m.getJSONObject(3).getString("instruction"));
        assertEquals("Head north", m.getJSONObject(0).getString("instruction"));
    }
    @Test public void aRideToOnePlaceKeepsTheRoutersWords() throws Exception {
        JSONArray m = new JSONArray(ROUTE); Maneuvers.nameStops(m, java.util.Collections.emptyList()); assertEquals(new JSONArray(ROUTE).toString(), m.toString());
    }
}
