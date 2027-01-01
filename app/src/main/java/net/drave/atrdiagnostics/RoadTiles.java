package net.drave.atrdiagnostics;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;

/**
 * A downloaded area's roads, filed in squares of {@link #CELL} degrees (about 2 km), so only the ones near the rider or
 * on screen are ever in memory, however big the area is. Each square of the download (see MapCells) has one file: a
 * table of its small squares, then each one's roads, packed to about a twelfth of the GeoJSON they came as.
 */
final class RoadTiles {
    static final double CELL = 0.02;
    /** {@link #CELL} in hundred-thousandths of a degree, the files' unit. */
    private static final int UNITS = 2000;
    private RoadTiles() {}

    static boolean major(String kind) { return kind.contains("motorway") || kind.contains("trunk") || kind.contains("primary") || kind.contains("secondary") || kind.contains("tertiary"); }
    static long key(int x, int y) { return ((long)x << 32) ^ (y & 0xffffffffL); }
    static int cell(double v) { return (int)Math.floor(v / CELL); }

    /** Bytes being put together: packed whole numbers, and coordinates as GeoJSON text. */
    static final class Bytes extends ByteArrayOutputStream {
        Bytes(int size) { super(size); }
        /** A whole number in as few bytes as it needs: one from -64 to 63, two to ±8191, and so on. */
        void number(int v) { for (v = v << 1 ^ v >> 31; (v & ~127) != 0; v >>>= 7) write(v & 127 | 128); write(v); }
        void text(String s) { byte[] b = s.getBytes(StandardCharsets.UTF_8); write(b, 0, b.length); }
        void name(String s) { byte[] b = s.getBytes(StandardCharsets.UTF_8); number(b.length); write(b, 0, b.length); }
        /** "[121.05199,14.65032]" from hundred-thousandths of a degree. */
        void point(int lat, int lon) { write('['); degrees(lon); write(','); degrees(lat); write(']'); }
        private void degrees(int v) {
            if (v < 0) { write('-'); v = -v; }
            int whole = v / 100000, rest = v % 100000;
            if (whole >= 100) write('0' + whole / 100); if (whole >= 10) write('0' + whole / 10 % 10); write('0' + whole % 10);
            if (rest == 0) return;
            write('.'); for (int d = 10000; rest > 0; d /= 10) { write('0' + rest / d); rest %= d; }
        }
        void to(File f) throws IOException { try (OutputStream o = new FileOutputStream(f)) { writeTo(o); } }
    }

    /** A road's properties as GeoJSON, the ones the map draws by. */
    static String properties(String kind, String name, boolean bridge, boolean tunnel, int layer) {
        return "{\"kind\":" + org.json.JSONObject.quote(kind) + (name.isEmpty() ? "" : ",\"name\":" + org.json.JSONObject.quote(name)) + (bridge ? ",\"bridge\":1" : "") + (tunnel ? ",\"tunnel\":1" : "") + (layer != 0 ? ",\"layer\":" + layer : "") + "}";
    }

    /** Files one download square's roads, each in every small square it passes through. */
    static final class Writer {
        private final TreeMap<Long, Bytes> squares = new TreeMap<>(); private final ArrayList<String> kinds = new ArrayList<>(); private int roads; private long[] through = new long[16];
        /** {@code xy} holds {@code n} numbers: lat, lon pairs in hundred-thousandths of a degree. */
        void add(String name, String kind, boolean bridge, boolean tunnel, int layer, int[] xy, int n) {
            if (n < 4) return;
            int k = kinds.indexOf(kind); if (k < 0) { k = kinds.size(); kinds.add(kind); }
            Bytes road = new Bytes(24 + n * 2);
            road.number(roads++); road.number(k); road.number((bridge ? 1 : 0) | (tunnel ? 2 : 0)); road.number(layer); road.name(name); road.number(n / 2);
            int lat = 0, lon = 0, found = 0;
            for (int i = 0; i + 1 < n; i += 2) {
                road.number(xy[i] - lat); road.number(xy[i + 1] - lon); int a = i == 0 ? xy[0] : lat, o = i == 0 ? xy[1] : lon; lat = xy[i]; lon = xy[i + 1];
                for (int x = Math.floorDiv(Math.min(o, lon), UNITS); x <= Math.floorDiv(Math.max(o, lon), UNITS); x++) for (int y = Math.floorDiv(Math.min(a, lat), UNITS); y <= Math.floorDiv(Math.max(a, lat), UNITS); y++) {
                    long key = key(x, y); int j = found - 1; while (j >= 0 && through[j] != key) j--;
                    if (j >= 0) continue;
                    if (found == through.length) through = Arrays.copyOf(through, found * 2);
                    through[found++] = key;
                }
            }
            byte[] packed = road.toByteArray();
            for (int i = 0; i < found; i++) squares.computeIfAbsent(through[i], q -> new Bytes(1 << 10)).write(packed, 0, packed.length);
        }
        void to(File f) throws IOException {
            if (squares.isEmpty()) { f.delete(); return; }
            Bytes table = new Bytes(1 << 12); table.number(kinds.size()); for (String k : kinds) table.name(k);
            table.number(squares.size()); for (Map.Entry<Long, Bytes> e : squares.entrySet()) { table.number((int)(e.getKey() >> 32)); table.number((int)(long)e.getKey()); table.number(e.getValue().size()); }
            try (OutputStream o = new BufferedOutputStream(new FileOutputStream(f), 1 << 16)) { table.writeTo(o); for (Bytes b : squares.values()) b.writeTo(o); }
        }
    }

    /** One download square's file, read whole (a few MB at most), its roads unpacked small square by small square. */
    private static final class Filed {
        private final byte[] b; private int at; private final String[] kinds; private final HashMap<Long, int[]> squares = new HashMap<>(); private final long cell;
        Filed(File f, int cell) throws IOException {
            this.cell = (long)(cell + 1) << 32; b = f.isFile() ? Files.readAllBytes(f.toPath()) : new byte[]{0, 0};
            kinds = new String[number()]; for (int i = 0; i < kinds.length; i++) kinds[i] = name();
            int n = number(); long[] keys = new long[n]; int[] sizes = new int[n];
            for (int i = 0; i < n; i++) { int x = number(); keys[i] = key(x, number()); sizes[i] = number(); }
            int from = at; for (int i = 0; i < n; i++) { squares.put(keys[i], new int[]{from, from + sizes[i]}); from += sizes[i]; }
        }
        private int number() { int v = 0, shift = 0, x; do { x = b[at++]; v |= (x & 127) << shift; shift += 7; } while (x < 0); return v >>> 1 ^ -(v & 1); }
        private String name() { int n = number(); at += n; return n == 0 ? "" : new String(b, at - n, n, StandardCharsets.UTF_8); }
        void read(long square, List<NavSession.Road> out) {
            int[] part = squares.get(square); if (part == null) return;
            for (at = part[0]; at < part[1]; ) {
                long id = cell | number(); String kind = kinds[number()]; int flags = number(), layer = number(); String name = name();
                float[] xy = new float[number() * 2]; int lat = 0, lon = 0;
                for (int i = 0; i < xy.length; i += 2) { lat += number(); lon += number(); xy[i] = (float)(lat / 100000.0); xy[i + 1] = (float)(lon / 100000.0); }
                out.add(new NavSession.Road(xy, name, kind, (flags & 1) != 0, (flags & 2) != 0, layer, id));
            }
        }
    }

    /** The streets and paths in the squares covering this box, as one GeoJSON collection (MapCells has the main roads); null if it covers more than {@code maxCells} squares. */
    static String collection(Index roads, double minLat, double minLon, double maxLat, double maxLon, int maxCells) {
        if ((long)(cell(maxLon) - cell(minLon) + 1) * (cell(maxLat) - cell(minLat) + 1) > maxCells) return null;
        Bytes b = new Bytes(1 << 16); b.text("{\"type\":\"FeatureCollection\",\"features\":["); boolean any = false;
        for (NavSession.Road r : roads.near(minLat, minLon, maxLat, maxLon)) {
            if (major(r.kind)) continue;
            if (any) b.write(','); any = true;
            b.text("{\"type\":\"Feature\",\"properties\":"); b.text(properties(r.kind, r.name, r.bridge, r.tunnel, r.layer)); b.text(",\"geometry\":{\"type\":\"LineString\",\"coordinates\":[");
            for (int i = 0; i < r.size(); i++) { if (i > 0) b.write(','); b.point((int)Math.round(r.lat(i) * 100000), (int)Math.round(r.lon(i) * 100000)); }
            b.text("]}}");
        }
        b.text("]}");
        return new String(b.toByteArray(), StandardCharsets.UTF_8);
    }

    /**
     * The roads near any point, for the bike display, the streets on the phone's map and road names. Squares are read
     * when first asked for and the ones not used lately are forgotten.
     */
    static final class Index {
        /** Roads kept in memory: a dense city's view for the map and the bike display, with room to spare (about 15 MB). */
        private static final int KEEP_ROADS = 60000, KEEP_SQUARES = 2000, KEEP_FILES = 6;
        private final MapCells area; private int held;
        private final LinkedHashMap<Long, List<NavSession.Road>> squares = new LinkedHashMap<>(64, 0.75f, true);
        private final LinkedHashMap<Integer, Filed> files = new LinkedHashMap<>(8, 0.75f, true);
        Index() { this(null); }
        Index(MapCells area) { this.area = area; }
        void add(NavSession.Road r) {
            for (int x = cell(r.minLon); x <= cell(r.maxLon); x++) for (int y = cell(r.minLat); y <= cell(r.maxLat); y++) squares.computeIfAbsent(key(x, y), k -> new ArrayList<>()).add(r);
        }
        private synchronized List<NavSession.Road> square(int x, int y) {
            long key = key(x, y); List<NavSession.Road> l = squares.get(key); if (l != null || area == null) return l == null ? Collections.emptyList() : l;
            l = new ArrayList<>(); BitSet in = area.touching(y * CELL, x * CELL, (y + 1) * CELL, (x + 1) * CELL);
            for (int i = in.nextSetBit(0); i >= 0; i = in.nextSetBit(i + 1)) {
                // An area being removed or replaced right now: its roads are simply gone until the next one is shown.
                try { Filed f = files.get(i); if (f == null) files.put(i, f = new Filed(area.roads(i), i)); f.read(key, l); } catch (IOException | RuntimeException e) { files.remove(i); }
            }
            squares.put(key, l); held += l.size(); trim(files, KEEP_FILES);
            for (Iterator<List<NavSession.Road>> it = squares.values().iterator(); held > KEEP_ROADS || squares.size() > KEEP_SQUARES; ) { List<NavSession.Road> old = it.next(); if (old == l) break; held -= old.size(); it.remove(); }
            return l;
        }
        private static void trim(LinkedHashMap<?, ?> m, int keep) { Iterator<?> it = m.keySet().iterator(); while (m.size() > keep) { it.next(); it.remove(); } }
        /** The roads in a square about {@code meters} from (lat, lon) each way. */
        List<NavSession.Road> near(double lat, double lon, double meters) {
            double pad = meters / 111000.0, padLon = pad / Math.max(0.2, Math.cos(Math.toRadians(lat)));
            return near(lat - pad, lon - padLon, lat + pad, lon + padLon);
        }
        /** Roads touching the box, each once. */
        List<NavSession.Road> near(double minLat, double minLon, double maxLat, double maxLon) {
            int x0 = cell(minLon), x1 = cell(maxLon), y0 = cell(minLat), y1 = cell(maxLat);
            ArrayList<NavSession.Road> out = new ArrayList<>(); HashSet<Object> seen = new HashSet<>();
            // A road is filed in every square it passes through, so it comes up again in the next one.
            for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (NavSession.Road r : square(x, y)) if (seen.add(r.id == 0 ? r : (Object)r.id)) out.add(r);
            return out;
        }
    }
}
