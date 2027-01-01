package net.drave.atrdiagnostics;
import org.junit.Test;import static org.junit.Assert.*;
import java.io.*;import java.nio.charset.StandardCharsets;import java.nio.file.Files;import java.util.*;
public class RoadTilesTest {
    private static final double[][] BOXES = {{121, 14.5, 121.5, 15}};
    private static String road(String properties, String line) { return "{\"type\":\"Feature\",\"properties\":{" + properties + "},\"geometry\":{\"type\":\"LineString\",\"coordinates\":" + line + "}}"; }
    private static RoadTiles.Index index(String... roads) throws IOException {
        File dir = Files.createTempDirectory("area").toFile();
        MapCells.Builder b = new MapCells.Builder(dir, BOXES, false);
        b.add("roads.geojson", new ByteArrayInputStream(("{\"type\":\"FeatureCollection\",\"features\":[" + String.join(",", roads) + "]}").getBytes(StandardCharsets.UTF_8)), 0);
        return new RoadTiles.Index(b.finish(""));
    }
    private static float[] xy(double... latLon) { float[] f = new float[latLon.length]; for (int i = 0; i < f.length; i++) f[i] = (float)latLon[i]; return f; }
    private static final String EDSA = road("\"name\":\"EDSA\",\"kind\":\"primary\"", "[[121.03,14.55],[121.04,14.56]]"),
        JUPITER = road("\"name\":\"Jupiter \\\"St\\\"\",\"kind\":\"residential\",\"bridge\":1,\"layer\":1", "[[121.031,14.551],[121.032,14.552]]"),
        LANE = road("\"name\":\"\",\"kind\":\"service\",\"tunnel\":true,\"layer\":\"-1\"", "[[121.101,14.651],[121.102,14.652]]");

    @Test public void streetsForTheMapLeaveOutTheMainRoads() throws Exception {
        RoadTiles.Index roads = index(EDSA, JUPITER, LANE);
        org.json.JSONObject near = new org.json.JSONObject(RoadTiles.collection(roads, 14.54, 121.02, 14.56, 121.04, 50));
        assertEquals(1, near.getJSONArray("features").length());
        org.json.JSONObject street = near.getJSONArray("features").getJSONObject(0), props = street.getJSONObject("properties");
        assertEquals("Jupiter \"St\"", props.getString("name"));
        assertEquals("an overpass keeps its bridge and layer for the map", 1, props.getInt("bridge"));
        assertEquals(1, props.getInt("layer")); assertFalse(props.has("tunnel"));
        assertEquals("[[121.031,14.551],[121.032,14.552]]", street.getJSONObject("geometry").getJSONArray("coordinates").toString());
        org.json.JSONArray both = new org.json.JSONObject(RoadTiles.collection(roads, 14.54, 121.02, 14.70, 121.20, 500)).getJSONArray("features");
        assertEquals("both small streets in the wider box", 2, both.length());
        props = both.getJSONObject(1).getJSONObject("properties"); assertEquals(1, props.getInt("tunnel")); assertEquals(-1, props.getInt("layer"));
        assertNull("too many squares", RoadTiles.collection(roads, 10, 120, 15, 125, 50));
    }
    @Test public void everyRoadComesBackAsItWas() throws Exception {
        List<NavSession.Road> all = index(EDSA, JUPITER, LANE).near(14.5, 121, 14.7, 121.2); assertEquals(3, all.size());
        NavSession.Road edsa = all.get(0), lane = all.get(2);
        assertEquals("EDSA", edsa.name); assertEquals("primary", edsa.kind); assertFalse(edsa.bridge || edsa.tunnel); assertEquals(2, edsa.size());
        assertEquals(14.56, edsa.lat(1), 1e-5); assertEquals(121.04, edsa.lon(1), 1e-5);
        assertEquals("", lane.name); assertTrue(lane.tunnel); assertEquals(-1, lane.layer);
    }
    @Test public void aLongRoadIsFoundOnceFromAnySquareItPasses() throws Exception {
        RoadTiles.Index roads = index(road("\"name\":\"Long\",\"kind\":\"primary\"", "[[121.0,14.5],[121.2,14.5],[121.2,14.9]]"), road("\"name\":\"Far\",\"kind\":\"residential\"", "[[121.4,14.95],[121.41,14.96]]"));
        for (double[] at : new double[][]{{14.5, 121.01}, {14.5, 121.13}, {14.7, 121.2}, {14.89, 121.2}}) { List<NavSession.Road> near = roads.near(at[0], at[1], 300); assertEquals(1, near.size()); assertEquals("Long", near.get(0).name); assertEquals("whole, not just this piece", 3, near.get(0).size()); }
        assertEquals(1, roads.near(14.4, 120.9, 14.92, 121.3).size()); assertTrue(roads.near(14.7, 121.0, 300).isEmpty());
    }
    @Test public void aFullMemoryForgetsSquaresButNeverLosesRoads() throws Exception {
        String[] many = new String[30000]; for (int i = 0; i < many.length; i++) { double lat = 14.5 + i % 200 * 0.0025, lon = 121 + i / 200 * 0.0033; many[i] = road("\"kind\":\"service\"", "[[" + lon + "," + lat + "],[" + (lon + 0.0001) + "," + (lat + 0.0001) + "]]"); }
        RoadTiles.Index roads = index(many); int all = roads.near(14.4, 120.9, 15.1, 121.6).size(); assertEquals(many.length, all);
        int corner = roads.near(14.5, 121.0, 500).size(); assertTrue(corner > 0);
        for (int i = 0; i < 4; i++) roads.near(14.4, 120.9, 15.1, 121.6);
        assertEquals(corner, roads.near(14.5, 121.0, 500).size());
    }
    @Test public void indexFindsEachNearbyRoadOnce() {
        RoadTiles.Index index = new RoadTiles.Index();
        NavSession.Road longRoad = new NavSession.Road(xy(14.50, 121.00, 14.60, 121.10), "Long", "primary");
        NavSession.Road far = new NavSession.Road(xy(15.50, 122.00, 15.51, 122.01), "Far", "residential");
        index.add(longRoad); index.add(far);
        List<NavSession.Road> near = index.near(14.54, 121.04, 14.56, 121.06);
        assertEquals(1, near.size()); assertSame(longRoad, near.get(0));
        assertEquals(1, index.near(14.40, 120.90, 14.70, 121.20).size());
    }
}
