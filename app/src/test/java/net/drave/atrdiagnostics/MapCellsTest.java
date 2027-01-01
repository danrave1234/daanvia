package net.drave.atrdiagnostics;
import org.junit.Test;import static org.junit.Assert.*;
import org.json.JSONArray;import org.json.JSONObject;
import java.io.*;import java.nio.charset.StandardCharsets;import java.nio.file.Files;import java.util.*;
public class MapCellsTest {
    private static final double[][] BOXES = {{123.5, 10, 124, 10.5}, {124, 10, 124.5, 10.5}};
    private static final BitSet NONE = new BitSet(), BOTH = BitSet.valueOf(new long[]{3}), FIRST = BitSet.valueOf(new long[]{1}), SECOND = BitSet.valueOf(new long[]{2});
    private static String feature(String properties, String type, String coordinates) { return "{\"type\":\"Feature\",\"properties\":{" + properties + "},\"geometry\":{\"type\":\"" + type + "\",\"coordinates\":" + coordinates + "}}"; }
    private static String box(double lon, double lat, double size) { double a = lon + size, b = lat + size; return "[[" + lon + "," + lat + "],[" + a + "," + lat + "],[" + a + "," + b + "],[" + lon + "," + b + "],[" + lon + "," + lat + "]]"; }
    private static void write(File f, String... features) throws IOException { Files.write(f.toPath(), ("{\"type\":\"FeatureCollection\",\"features\":[" + String.join(",", features) + "]}\n").getBytes(StandardCharsets.UTF_8)); }
    /** A road that wiggles 5 m either side of a straight line for 11 km. */
    private static String wiggly(double lon) { StringBuilder s = new StringBuilder("["); for (int i = 0; i <= 200; i++) s.append(i == 0 ? "" : ",").append('[').append(lon + (i % 2) * 0.0001).append(',').append(10.1 + i * 0.0005).append(']'); return s.append(']').toString(); }
    private static File area() throws IOException {
        File dir = Files.createTempDirectory("area").toFile();
        write(new File(dir, "roads.geojson"), feature("\"name\":\"West\",\"kind\":\"primary\"", "LineString", wiggly(123.7)), feature("\"name\":\"East\",\"kind\":\"secondary\",\"bridge\":1", "LineString", wiggly(124.2)), feature("\"kind\":\"residential\"", "LineString", "[[123.7,10.2],[123.701,10.2]]"));
        write(new File(dir, "land.geojson"), feature("\"kind\":\"land\"", "Polygon", "[" + box(123.6, 10.1, 0.2) + "," + box(123.65, 10.15, 0.01) + "," + box(123.68, 10.15, 0.0005) + "]"));
        write(new File(dir, "water.geojson"), feature("\"kind\":\"water\"", "MultiPolygon", "[[" + box(124.1, 10.1, 0.0005) + "],[" + box(124.2, 10.1, 0.01) + "]]"), feature("\"kind\":\"basin\"", "Polygon", "[" + box(123.7, 10.3, 0.0004) + "]"));
        return dir;
    }
    private static MapCells build(File dir) throws IOException { return MapCells.build(dir, BOXES, f -> new FileInputStream(new File(dir, f)), "v1"); }
    private static JSONArray layer(MapCells m, String layer, BitSet full, BitSet light) throws Exception { return new JSONObject(m.layer(layer, full, light)).getJSONArray("features"); }
    private static JSONArray shape(JSONArray features, int i) throws Exception { return features.getJSONObject(i).getJSONObject("geometry").getJSONArray("coordinates"); }

    @Test public void eachSquareShowsInFullOrLight() throws Exception {
        MapCells m = build(area()); assertEquals(2, m.count());
        JSONArray full = layer(m, MapCells.MAIN, BOTH, NONE); assertEquals("main roads only", 2, full.length()); assertEquals(201, shape(full, 0).length());
        assertEquals("primary", full.getJSONObject(0).getJSONObject("properties").getString("kind")); assertEquals("[123.7,10.1]", shape(full, 0).getJSONArray(0).toString());
        JSONArray mixed = layer(m, MapCells.MAIN, FIRST, BOTH); assertEquals(2, mixed.length()); assertEquals(201, shape(mixed, 0).length());
        assertEquals("a light road drops the wiggles", 2, shape(mixed, 1).getJSONArray(0).length()); assertEquals("MultiLineString", mixed.getJSONObject(1).getJSONObject("geometry").getString("type"));
        assertEquals("and is still a bridge", 1, mixed.getJSONObject(1).getJSONObject("properties").getInt("bridge"));
        assertEquals("squares out of view aren't read", 1, layer(m, MapCells.MAIN, NONE, SECOND).length()); assertEquals(0, layer(m, MapCells.MAIN, NONE, NONE).length());
    }
    @Test public void lightLandAndWaterLeaveOutWhatIsTooSmallToSee() throws Exception {
        MapCells m = build(area());
        JSONArray land = shape(layer(m, MapCells.LAND, FIRST, NONE), 0); assertEquals(1, land.length()); assertEquals("an island with two lakes", 3, land.getJSONArray(0).length());
        assertEquals("[123.6,10.1]", land.getJSONArray(0).getJSONArray(0).getJSONArray(0).toString());
        assertEquals("the tiny lake is gone", 2, shape(layer(m, MapCells.LAND, NONE, FIRST), 0).getJSONArray(0).length());
        assertEquals("two lakes in one shape", 2, shape(layer(m, MapCells.WATER, SECOND, NONE), 0).length());
        JSONArray far = layer(m, MapCells.WATER, NONE, BOTH); assertEquals("a pond isn't worth a shape", 1, far.length()); assertEquals(1, shape(far, 0).length()); assertEquals(5, shape(far, 0).getJSONArray(0).getJSONArray(0).length());
    }
    @Test public void squaresAreFoundByPlace() throws Exception {
        MapCells m = build(area());
        assertEquals(FIRST, m.touching(10.1, 123.6, 10.2, 123.7)); assertEquals(SECOND, m.touching(10.1, 124.1, 10.2, 124.2)); assertEquals(BOTH, m.touching(10.1, 123.9, 10.2, 124.1));
        assertEquals("roads run a little past their square", BOTH, m.touching(10.1, 124.0005, 10.2, 124.1)); assertEquals(NONE, m.touching(11, 123.6, 11.2, 124.2));
    }
    @Test public void changedFilesMeanTheMapIsBuiltAgain() throws Exception {
        File dir = area(); assertNull("not built yet", MapCells.open(dir, "")); build(dir);
        assertNotNull(MapCells.open(dir, "v1")); assertNull("other files", MapCells.open(dir, "v2")); assertNotNull("the files it came from are gone", MapCells.open(dir, ""));
        Files.write(new File(dir, "cells/done").toPath(), "{".getBytes(StandardCharsets.UTF_8)); assertNull("damaged", MapCells.open(dir, ""));
        File bare = Files.createTempDirectory("bare").toFile(); assertEquals("no files, an empty map", 0, layer(build(bare), MapCells.LAND, BOTH, NONE).length());
    }
    @Test public void aDamagedFileBuildsNothing() throws Exception {
        File dir = area(); Files.write(new File(dir, "water.geojson").toPath(), "{\"features\":[{\"geometry\":{\"coordinates\":[[[123.1,".getBytes(StandardCharsets.UTF_8));
        try { build(dir); fail("cut short"); } catch (IOException expected) { assertEquals("The map file is damaged", expected.getMessage()); }
        assertNull(MapCells.open(dir, ""));
    }
    @Test public void aLightLineStaysCloseToTheRealOne() {
        int[] xy = {1000000, 12300000, 1000000, 12301000, 1000500, 12301000, 1000510, 12302000, 1000500, 12303000};
        assertEquals("corners stay, a 10 m bend goes", "{0, 1, 2, 4}", MapCells.Builder.simplify(xy, 0, 5).toString());
        assertEquals("{2, 4}", MapCells.Builder.simplify(xy, 2, 5).toString()); assertEquals("{0, 1}", MapCells.Builder.simplify(xy, 0, 2).toString());
    }
}
