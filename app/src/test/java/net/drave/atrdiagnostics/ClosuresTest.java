package net.drave.atrdiagnostics;
import static org.junit.Assert.*;
import java.util.*;
import org.json.*;
import org.junit.Test;
/** Daanvia's own list of closed roads and roadworks (closures/closures.json). */
public class ClosuresTest {
    private static JSONObject entry(String name, double lat, double lon, String status, String until) throws JSONException {
        return new JSONObject().put("name", name).put("lat", lat).put("lon", lon).put("status", status).put("until", until);
    }
    private static String list(Object... entries) throws JSONException {
        JSONArray a = new JSONArray(); for (Object e : entries) a.put(e); return new JSONObject().put("version", 1).put("closures", a).toString();
    }
    @Test public void onlyEntriesThatStillCountAreRead() throws Exception {
        List<Closures.Closure> l = Closures.parse(list(entry("Closed", 10.77, 124.01, "closed", "2026-12-31"), entry("Works", 10.84, 124.03, "works", "2027-02-28"),
            entry("Ran out", 10.9, 124.0, "closed", "2026-12-30")), "2026-12-31");
        assertEquals(2, l.size()); assertTrue(l.get(0).closed); assertFalse(l.get(1).closed);
    }
    @Test public void aBadEntryIsLeftOutNotTheWholeList() throws Exception {
        List<Closures.Closure> l = Closures.parse(list("text", entry("", 10, 124, "closed", "2027-01-01"), entry("No date", 10, 124, "closed", ""), entry("Unknown status", 10, 124, "maybe", "2027-01-01"),
            new JSONObject().put("name", "No place").put("status", "closed").put("until", "2027-01-01"), entry("Good", 10.77, 124.01, "closed", "2027-01-01")), "2026-12-31");
        assertEquals(1, l.size()); assertEquals("Good", l.get(0).name);
    }
    @Test(expected = JSONException.class) public void aPageThatIsNotTheListIsRefused() throws Exception { Closures.parse("<html>Not found</html>", "2026-12-31"); }
    @Test public void closuresAtTheFarEndOfALongTripCount() {
        assertTrue("Sogod, 50 km along Cebu City to Bogo", Closures.nearTrip(10.773, 124.013, 10.315, 123.893, 11.052, 124.006));
        assertTrue("beside the destination, 83 km from the start", Closures.nearTrip(11.04, 124.0, 10.315, 123.893, 11.052, 124.006));
        assertFalse("Manila", Closures.nearTrip(14.55, 121.02, 10.315, 123.893, 11.052, 124.006));
    }
    @Test public void theRouteCardNamesWhatIsOnTheRouteOnly() {
        Closures.Closure bridge = new Closures.Closure("Piyo Bridge, Tabogon", 10.9360, 124.0275, false), shut = new Closures.Closure("Tabunok Bridge, Sogod", 10.7731, 124.0126, true),
            away = new Closures.Closure("Elsewhere", 10.9360, 124.0290, false);
        List<double[]> route = Arrays.asList(new double[]{10.9300, 124.0275}, new double[]{10.9400, 124.0275});
        List<Closures.Closure> on = Closures.on(route, Arrays.asList(bridge, shut, away));
        assertEquals(Collections.singletonList(bridge), on);
        assertEquals("Roadworks on this route: Piyo Bridge, Tabogon. Expect a detour.", Closures.notice(on));
        assertEquals("Reported closed on this route: Tabunok Bridge, Sogod. No way around it was found.\nRoadworks on this route: Piyo Bridge, Tabogon. Expect a detour.", Closures.notice(Arrays.asList(bridge, shut)));
        assertEquals("", Closures.notice(Collections.emptyList()));
        assertTrue(Closures.on(Collections.emptyList(), Arrays.asList(bridge)).isEmpty());
    }
}
