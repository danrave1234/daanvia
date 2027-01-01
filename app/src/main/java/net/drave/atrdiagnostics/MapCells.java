package net.drave.atrdiagnostics;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;

/**
 * A downloaded area's map, kept in the squares it was downloaded in, so an area can be as big as the phone has room for:
 * only the squares near the rider or on screen are ever read. In the area's "cells" folder each square has its roads
 * (see RoadTiles) and, for the map's three layers (main roads, land, water), the full shapes and a light version, drawn
 * to about 30 m, for zoomed-out views.
 */
final class MapCells {
    static final String DIR = "cells", MAIN = "main", LAND = "land", WATER = "water", ROADS_FILE = "roads.geojson", LAND_FILE = "land.geojson", WATER_FILE = "water.geojson";
    /** How the map files come in a download. */
    static final List<String> SOURCES = Arrays.asList(ROADS_FILE, LAND_FILE, WATER_FILE);
    private static final String DONE = "done", BUILDING = DIR + ".building", FAR = "-far";
    private static final int FORMAT = 1;
    /** Roads run about 110 m past their square's edge. */
    private static final double OVER = 0.0011;
    /** In hundred-thousandths of a degree (about 1.1 m): how far a light shape may be off, and the smallest pond or islet it keeps. */
    private static final int LIGHT = 30, SMALLEST = 130;

    private final File dir; private final double[][] boxes;
    private MapCells(File dir, double[][] boxes) { this.dir = dir; this.boxes = boxes; }

    /** The map in this area's folder, or null when it is still to be built, or was built from another {@code source} (see Builder.finish). */
    static MapCells open(File area, String source) {
        File dir = new File(area, DIR);
        try {
            JSONObject done = new JSONObject(AreaStore.readFile(new File(dir, DONE)));
            if (done.getInt("format") != FORMAT || !source.isEmpty() && !source.equals(done.getString("source"))) return null;
            JSONArray b = done.getJSONArray("boxes"); double[][] boxes = new double[b.length()][];
            for (int i = 0; i < boxes.length; i++) { JSONArray x = b.getJSONArray(i); boxes[i] = new double[]{x.getDouble(0), x.getDouble(1), x.getDouble(2), x.getDouble(3)}; }
            return new MapCells(dir, boxes);
        } catch (IOException | JSONException e) { return null; }
    }
    int count() { return boxes.length; }
    /** The squares with something in this box. */
    BitSet touching(double minLat, double minLon, double maxLat, double maxLon) {
        BitSet in = new BitSet(boxes.length);
        for (int i = 0; i < boxes.length; i++) { double[] b = boxes[i]; if (b[0] - OVER < maxLon && b[2] + OVER > minLon && b[1] - OVER < maxLat && b[3] + OVER > minLat) in.set(i); }
        return in;
    }
    File roads(int cell) { return new File(dir, cell + ".roads"); }
    /** A layer as GeoJSON: squares in {@code full} with every detail, the others in {@code light} in their light version. */
    String layer(String layer, BitSet full, BitSet light) throws IOException {
        RoadTiles.Bytes b = new RoadTiles.Bytes(1 << 16); b.text("{\"type\":\"FeatureCollection\",\"features\":["); boolean any = false;
        for (int i = 0; i < boxes.length; i++) {
            if (!full.get(i) && !light.get(i)) continue;
            File f = new File(dir, i + "." + layer + (full.get(i) ? "" : FAR)); if (!f.isFile()) continue;
            byte[] part = Files.readAllBytes(f.toPath()); if (any) b.write(','); any = true; b.write(part, 0, part.length);
        }
        b.text("]}");
        return new String(b.toByteArray(), StandardCharsets.UTF_8);
    }

    /** Opens one of an area's {@link #SOURCES}; FileNotFoundException when it has none. */
    interface Source { InputStream open(String file) throws IOException; }
    /** Builds the map of an area that came as whole files: one downloaded before 1.0.3, or a map pack. */
    static MapCells build(File area, double[][] boxes, Source files, String source) throws IOException {
        Builder b = new Builder(area, boxes, false);
        for (String file : SOURCES) try (InputStream in = new BufferedInputStream(files.open(file), 1 << 16)) { b.add(file, in, -1); } catch (FileNotFoundException none) {}
        return b.finish(source);
    }

    /** Files an area's roads, land and water by square. */
    static final class Builder {
        private final File area, tmp; private final double[][] boxes; private final TreeMap<Integer, Square> open = new TreeMap<>();
        /** {@code resume}: go on with what an interrupted download already filed. */
        Builder(File area, double[][] boxes, boolean resume) throws IOException {
            this.area = area; this.boxes = boxes; tmp = new File(area, BUILDING);
            if (!resume) AreaStore.delete(tmp);
            if (!tmp.isDirectory() && !tmp.mkdirs()) throw new IOException("Not enough storage");
        }
        private static final class Square {
            final RoadTiles.Writer roads = new RoadTiles.Writer(); final HashMap<String, RoadTiles.Bytes> shapes = new HashMap<>();
            /** Light main roads: the lines of one look (kind, bridge, tunnel, level) together as one feature. */
            final TreeMap<String, RoadTiles.Bytes> lines = new TreeMap<>();
            /** Room for one more feature of a layer. */
            RoadTiles.Bytes next(String file) { RoadTiles.Bytes b = shapes.computeIfAbsent(file, k -> new RoadTiles.Bytes(1 << 14)); if (b.size() > 0) b.write(','); return b; }
        }
        /** Reads one of {@link #SOURCES}, all of it in square {@code cell}, or with -1 each shape in the square it lies in. */
        void add(String file, InputStream in, int cell) throws IOException {
            MapJson j = new MapJson(in); Shape s = new Shape(); String layer = file.equals(LAND_FILE) ? LAND : WATER;
            j.begin('{');
            while (j.more()) {
                if (!j.key().equals("features")) { j.skip(); continue; }
                j.begin('[');
                while (j.more()) {
                    s.read(j); if (s.points == 0) continue;
                    Square q = open.computeIfAbsent(cell >= 0 ? cell : home(s), k -> new Square());
                    if (file.equals(ROADS_FILE)) road(q, s); else area(q, layer, s);
                }
            }
        }
        /** The square a shape's middle lies in, else the nearest one. */
        private int home(Shape s) {
            int minLat = Integer.MAX_VALUE, minLon = Integer.MAX_VALUE, maxLat = Integer.MIN_VALUE, maxLon = Integer.MIN_VALUE;
            for (int i = 0; i < s.points * 2; i += 2) { minLat = Math.min(minLat, s.xy[i]); maxLat = Math.max(maxLat, s.xy[i]); minLon = Math.min(minLon, s.xy[i + 1]); maxLon = Math.max(maxLon, s.xy[i + 1]); }
            double lat = (minLat + (double)maxLat) / 200000, lon = (minLon + (double)maxLon) / 200000, best = Double.MAX_VALUE; int at = 0;
            for (int i = 0; i < boxes.length && best > 0; i++) {
                double[] b = boxes[i]; double d = Math.max(0, Math.max(b[0] - lon, lon - b[2])) + Math.max(0, Math.max(b[1] - lat, lat - b[3]));
                if (d < best) { best = d; at = i; }
            }
            return at;
        }
        private static void road(Square q, Shape s) {
            for (int line = 0, from = 0; line < s.lines; from = s.ends[line++]) {
                int n = s.ends[line] - from; if (n < 2) continue;
                int[] xy = from == 0 ? s.xy : Arrays.copyOfRange(s.xy, from * 2, s.ends[line] * 2);
                q.roads.add(s.name, s.kind, s.bridge, s.tunnel, s.level, xy, n * 2);
                if (!RoadTiles.major(s.kind)) continue;
                String look = RoadTiles.properties(s.kind, "", s.bridge, s.tunnel, s.level);
                RoadTiles.Bytes b = q.next(MAIN); b.text("{\"type\":\"Feature\",\"properties\":"); b.text(look); b.text(",\"geometry\":{\"type\":\"LineString\",\"coordinates\":"); points(b, s.xy, from, s.ends[line], null); b.text("}}");
                RoadTiles.Bytes far = q.lines.computeIfAbsent(look, k -> new RoadTiles.Bytes(1 << 10)); if (far.size() > 0) far.write(',');
                points(far, s.xy, from, s.ends[line], simplify(s.xy, from, s.ends[line]));
            }
        }
        private static void area(Square q, String layer, Shape s) {
            polygons(q.next(layer), s, null);
            BitSet keep = new BitSet(s.points); boolean any = false;
            for (int line = 0, from = 0; line < s.lines; from = s.ends[line++]) { BitSet k = simplify(s.xy, from, s.ends[line]); if (big(s.xy, from, s.ends[line]) && k.cardinality() > 3) { keep.or(k); any |= outer(s, line); } }
            if (any) polygons(q.next(layer + FAR), s, keep);
        }
        /** Whether this ring is a polygon's outside, not a hole in it. */
        private static boolean outer(Shape s, int line) { if (line == 0) return true; for (int p = 0; p < s.parts; p++) if (s.groups[p] == line) return true; return false; }
        private static boolean big(int[] xy, int from, int to) {
            int minLat = xy[from * 2], maxLat = minLat, minLon = xy[from * 2 + 1], maxLon = minLon;
            for (int i = from; i < to; i++) { minLat = Math.min(minLat, xy[i * 2]); maxLat = Math.max(maxLat, xy[i * 2]); minLon = Math.min(minLon, xy[i * 2 + 1]); maxLon = Math.max(maxLon, xy[i * 2 + 1]); }
            return Math.max(maxLat - minLat, maxLon - minLon) >= SMALLEST;
        }
        /** One feature with the shape's polygons. With {@code keep}, only those points, leaving out rings with none and polygons whose outside is gone. */
        private static void polygons(RoadTiles.Bytes b, Shape s, BitSet keep) {
            b.text("{\"type\":\"Feature\",\"properties\":{},\"geometry\":{\"type\":\"MultiPolygon\",\"coordinates\":["); boolean first = true;
            for (int part = 0, line = 0; part < s.parts; part++) {
                boolean open = false, gone = false;
                for (boolean outside = true; line < s.groups[part]; line++, outside = false) {
                    int from = line == 0 ? 0 : s.ends[line - 1], to = s.ends[line];
                    if (keep != null) { int k = keep.nextSetBit(from); if (k < 0 || k >= to) { gone |= outside; continue; } }
                    if (gone) continue;
                    if (!open) { if (!first) b.write(','); b.write('['); open = true; first = false; } else b.write(',');
                    points(b, s.xy, from, to, keep);
                }
                if (open) b.write(']');
            }
            b.text("]}}");
        }
        /** "[[lon,lat],…]"; with {@code keep}, only those points, to 4 decimals. */
        private static void points(RoadTiles.Bytes b, int[] xy, int from, int to, BitSet keep) {
            b.write('['); boolean any = false;
            for (int i = from; i < to; i++) {
                if (keep != null && !keep.get(i)) continue;
                if (any) b.write(','); any = true;
                if (keep == null) b.point(xy[i * 2], xy[i * 2 + 1]); else b.point(Math.round(xy[i * 2] / 10f) * 10, Math.round(xy[i * 2 + 1] / 10f) * 10);
            }
            b.write(']');
        }
        /** The points that keep the line within {@link #LIGHT} of itself (Douglas-Peucker). */
        static BitSet simplify(int[] xy, int from, int to) {
            BitSet keep = new BitSet(to); keep.set(from); keep.set(to - 1); double k = Math.cos(Math.toRadians(xy[from * 2] / 100000.0));
            int[] stack = {from, to - 1}; int depth = 2;
            while (depth > 0) {
                int b = stack[--depth], a = stack[--depth], far = -1; double x = xy[a * 2 + 1] * k, y = xy[a * 2], dx = xy[b * 2 + 1] * k - x, dy = xy[b * 2] - y, length = dx * dx + dy * dy, worst = LIGHT * LIGHT;
                for (int i = a + 1; i < b; i++) {
                    double px = xy[i * 2 + 1] * k - x, py = xy[i * 2] - y, t = length == 0 ? 0 : Math.max(0, Math.min(1, (px * dx + py * dy) / length)), ex = px - t * dx, ey = py - t * dy, d = ex * ex + ey * ey;
                    if (d > worst) { worst = d; far = i; }
                }
                if (far < 0) continue;
                keep.set(far); if (depth + 4 > stack.length) stack = Arrays.copyOf(stack, stack.length * 2 + 4);
                stack[depth++] = a; stack[depth++] = far; stack[depth++] = far; stack[depth++] = b;
            }
            return keep;
        }
        /** Writes the squares read so far and lets go of them. */
        void flush() throws IOException {
            for (Map.Entry<Integer, Square> e : open.entrySet()) {
                int i = e.getKey(); Square q = e.getValue(); q.roads.to(new File(tmp, i + ".roads"));
                if (!q.lines.isEmpty()) {
                    RoadTiles.Bytes b = new RoadTiles.Bytes(1 << 14);
                    for (Map.Entry<String, RoadTiles.Bytes> l : q.lines.entrySet()) {
                        if (b.size() > 0) b.write(',');
                        b.text("{\"type\":\"Feature\",\"properties\":"); b.text(l.getKey()); b.text(",\"geometry\":{\"type\":\"MultiLineString\",\"coordinates\":["); l.getValue().writeTo(b); b.text("]}}");
                    }
                    b.to(new File(tmp, i + "." + MAIN + FAR));
                }
                for (Map.Entry<String, RoadTiles.Bytes> s : q.shapes.entrySet()) s.getValue().to(new File(tmp, i + "." + s.getKey()));
            }
            open.clear();
        }
        /** Puts the finished map in place. {@code source} says what it was built from, for {@link #open}. */
        MapCells finish(String source) throws IOException {
            flush();
            try {
                JSONArray b = new JSONArray(); for (double[] x : boxes) b.put(new JSONArray().put(x[0]).put(x[1]).put(x[2]).put(x[3]));
                byte[] done = new JSONObject().put("format", FORMAT).put("source", source).put("boxes", b).toString().getBytes(StandardCharsets.UTF_8);
                try (FileOutputStream o = new FileOutputStream(new File(tmp, DONE))) { o.write(done); }
            } catch (JSONException e) { throw new IOException(e); }
            File dir = new File(area, DIR); AreaStore.delete(dir); if (!tmp.renameTo(dir)) throw new IOException("Could not save the map");
            return new MapCells(dir, boxes);
        }
    }

    /** One GeoJSON feature: its lines or rings, one after another in {@link #xy} as lat, lon pairs, and what a road's properties say. */
    private static final class Shape {
        String name, kind; boolean bridge, tunnel; int level, points, lines, parts;
        int[] xy = new int[256], ends = new int[8], groups = new int[4];
        void read(MapJson j) throws IOException {
            name = kind = ""; bridge = tunnel = false; level = points = lines = parts = 0;
            j.begin('{');
            while (j.more()) switch (j.key()) {
                case "properties":
                    if (j.peek() != '{') { j.skip(); break; }
                    j.begin('{');
                    while (j.more()) switch (j.key()) {
                        case "name": if (j.peek() == '"') name = j.string(); else j.skip(); break;
                        case "kind": kind = j.word(); break;
                        case "bridge": bridge = j.flag() != 0; break;
                        case "tunnel": tunnel = j.flag() != 0; break;
                        case "layer": level = j.flag(); break;
                        default: j.skip();
                    }
                    break;
                case "geometry":
                    if (j.peek() != '{') { j.skip(); break; }
                    j.begin('{'); while (j.more()) if (j.key().equals("coordinates")) nested(j); else j.skip();
                    break;
                default: j.skip();
            }
        }
        /** Coordinates nested any way GeoJSON does: 0 for a point, 1 for a line or ring, 2 for a polygon's rings, 3 for several polygons. */
        private int nested(MapJson j) throws IOException {
            j.begin('['); int inside = -1;
            while (j.more()) {
                if (inside < 0 && j.peek() != '[') {
                    int lon = j.degrees(); if (!j.more()) throw new IOException("The map file is damaged"); int lat = j.degrees(); while (j.more()) j.skip();
                    if (points * 2 == xy.length) xy = Arrays.copyOf(xy, xy.length * 2);
                    xy[points * 2] = lat; xy[points++ * 2 + 1] = lon; return 0;
                }
                inside = nested(j);
            }
            if (inside == 0) { if (lines == ends.length) ends = Arrays.copyOf(ends, lines * 2); ends[lines++] = points; }
            else if (inside == 1) { if (parts == groups.length) groups = Arrays.copyOf(groups, parts * 2); groups[parts++] = lines; }
            return inside + 1;
        }
    }
}
