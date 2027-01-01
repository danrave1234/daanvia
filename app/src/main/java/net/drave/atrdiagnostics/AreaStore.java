package net.drave.atrdiagnostics;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.LongConsumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Offline areas the rider chooses, Google Maps style. The country is published as a grid of small cells (plus shared
 * base routing tiles) on the app's GitHub release. The rider frames a rectangle; every cell it touches is downloaded,
 * checked and merged into one area folder under files/regions, where NavSession finds it. The rider asks for each
 * area once; newer maps for it then come by themselves on Wi-Fi (MapUpdates).
 * <p>Each map build is a generation with its own release ("maps-g20261101T000000Z") that never changes once
 * uploaded. maps/areas-current.json is the live generation's index; it names that release and lists its files with
 * sizes and sha256. A newer generation is uploaded first and areas-current.json switched last; the previous
 * generation's release stays, so a download that started from the old index finishes from it. Before the first
 * generation, and for app versions up to 0.8.0, maps/areas-index.json and its files sit in the maps release itself.
 * An area always comes from one index, and an updated area replaces the installed one only between rides.
 */
public final class AreaStore {
    /** Map areas live in their own "maps" release, so app releases carry only the APKs. */
    public static final String BASE = "https://github.com/danrave1234/daanvia/releases/download/maps/";
    /** Where maps come from. Debug builds may point at a local test server (prefs "areas"/"base"); release builds always use the GitHub release. */
    static String base(Context c) {
        boolean debuggable = (c.getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0;
        String o = debuggable ? c.getSharedPreferences("areas", 0).getString("base", "") : "";
        return o.isEmpty() ? BASE : o;
    }
    /** Storage an automatic update leaves free; the rider's own download may go down to a quarter of it. */
    private static final long SPARE = 200L * 1024 * 1024;

    /** A file name from the map index, used as a path in the download folder: a plain name only, never "../". */
    static String safeName(String f) throws JSONException { if (!f.matches("[A-Za-z0-9._-]+\\.zip") || f.startsWith(".")) throw new JSONException("Bad file name in the map index: " + f); return f; }
    public static final class Cell {
        public final String id, file, sha256, label; public final double[] box; public final long bytes; public final String[] needs;
        Cell(JSONObject o) throws JSONException {
            id = o.getString("id"); file = safeName(o.getString("file")); sha256 = o.optString("sha256"); label = o.optString("label");
            JSONArray b = o.getJSONArray("box"); box = new double[]{b.getDouble(0), b.getDouble(1), b.getDouble(2), b.getDouble(3)};
            bytes = o.optLong("bytes");
            JSONArray n = o.optJSONArray("needs"); needs = new String[n == null ? 0 : n.length()]; for (int i = 0; i < needs.length; i++) needs[i] = n.getString(i);
        }
        public boolean touches(double minLat, double minLon, double maxLat, double maxLon) { return box[0] < maxLon && box[2] > minLon && box[1] < maxLat && box[3] > minLat; }
    }
    public static final class Base { public final String file, sha256; public final long bytes; Base(JSONObject o) throws JSONException { file = safeName(o.getString("file")); sha256 = o.optString("sha256"); bytes = o.optLong("bytes"); } }
    public static final class Catalog {
        /** {@code generation} and {@code release} (where its files are) are "" for maps built before generations. */
        public final List<Cell> cells; public final Map<String, Base> base; public final String built, generation, release;
        Catalog(List<Cell> c, Map<String, Base> b, String built, String generation, String release) { cells = c; base = b; this.built = built; this.generation = generation; this.release = release; }
    }
    /** The live generation's index, and the index from before generations (the only one app versions up to 0.8.0 read). */
    static final String CURRENT = "areas-current.json", LEGACY = "areas-index.json";
    /**
     * Where a catalog's files are: next to the index ({@code base}, ending in "/maps/"), or for a generation in its own
     * release beside it, ".../maps-g20261101T000000Z/". Works the same for GitHub and a debug test server.
     */
    static String files(String base, Catalog cat) {
        if (cat.release.isEmpty()) return base;
        if (!cat.release.matches("maps-[A-Za-z0-9]+")) throw new IllegalArgumentException("Bad map release " + cat.release);
        String b = base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
        return b.substring(0, b.lastIndexOf('/') + 1) + cat.release + "/";
    }
    static final String COUNTRY = "Philippines";
    /** What a framed rectangle would download. */
    public static final class Selection {
        public final List<Cell> cells; public final long bytes; public final double widthKm, heightKm; public final String label;
        Selection(List<Cell> cells, long bytes, double w, double h, String label) { this.cells = cells; this.bytes = bytes; widthKm = w; heightKm = h; this.label = label; }
        /** What the area takes on the phone once it is unpacked. */
        public long onPhone() { return unpacked(bytes); }
        public boolean fits(long free) { return onPhone() + SPARE / 4 <= free; }
        public String sizeLabel() { return size(bytes); }
        public String kmLabel() { return "About " + Math.round(widthKm) + " × " + Math.round(heightKm) + " km"; }
    }

    public static Catalog parse(String json) throws JSONException {
        JSONObject j = new JSONObject(json); ArrayList<Cell> cells = new ArrayList<>(); HashMap<String, Base> base = new HashMap<>();
        JSONArray c = j.optJSONArray("cells"); if (c != null) for (int i = 0; i < c.length(); i++) cells.add(new Cell(c.getJSONObject(i)));
        JSONArray b = j.optJSONArray("base"); if (b != null) for (int i = 0; i < b.length(); i++) { Base x = new Base(b.getJSONObject(i)); base.put(x.file, x); }
        return new Catalog(cells, base, j.optString("built"), j.optString("generation"), j.optString("release"));
    }

    /** Cells touched by the framed rectangle, with download size (shared tiles counted once) and km. */
    public static Selection select(Catalog cat, double minLat, double minLon, double maxLat, double maxLon, double centerLat, double centerLon) {
        ArrayList<Cell> out = new ArrayList<>();
        Cell middle = null; double best = Double.MAX_VALUE;
        for (Cell c : cat.cells) if (c.touches(minLat, minLon, maxLat, maxLon)) {
            out.add(c);
            double d = GeoMath.distance(centerLat, centerLon, (c.box[1] + c.box[3]) / 2, (c.box[0] + c.box[2]) / 2);
            if (!c.label.isEmpty() && d < best) { best = d; middle = c; }
        }
        double w = GeoMath.distance(centerLat, minLon, centerLat, maxLon) / 1000, h = GeoMath.distance(minLat, centerLon, maxLat, centerLon) / 1000;
        // Named after the town in the middle, but most of the map is no longer "Cebu City area".
        boolean country = w > 500 && out.size() * 2 > cat.cells.size();
        return new Selection(out, bytes(cat, out), w, h, country ? COUNTRY : middle == null ? "" : middle.label);
    }
    static List<double[]> boxes(List<Cell> cells) { ArrayList<double[]> out = new ArrayList<>(); for (Cell c : cells) out.add(c.box); return out; }
    /** Room a download of this size takes once unpacked: 2.4 to 2.5 times as much, measured on single islands and on the whole country. */
    static long unpacked(long download) { return download * 26 / 10; }
    static long free(Context c) { return c.getFilesDir().getUsableSpace(); }
    /** "42 MB", "1.2 GB". */
    static String size(long bytes) { double mb = bytes / 1048576.0; return mb < 1000 ? Math.max(1, Math.round(mb)) + " MB" : String.format(Locale.US, "%.1f GB", mb / 1024); }

    /** The shared base files these squares need, each once. */
    private static Set<String> needs(List<Cell> cells) { LinkedHashSet<String> n = new LinkedHashSet<>(); for (Cell c : cells) n.addAll(Arrays.asList(c.needs)); return n; }
    /** What downloading these squares takes, with their base files. */
    static long bytes(Catalog cat, List<Cell> cells) {
        long sum = 0; for (Cell c : cells) sum += c.bytes;
        for (String n : needs(cells)) { Base b = cat.base.get(n); if (b != null) sum += b.bytes; }
        return sum;
    }

    // ---------------------------------------------------------------- catalog
    public static Catalog fetch(Context c) throws Exception {
        String from = base(c), json;
        try { json = index(from + CURRENT); }
        catch (Missing none) { json = index(from + LEGACY); }  // no generation published yet, or mid-switch
        Catalog cat = parse(json); c.getSharedPreferences("areas", 0).edit().putString("index", json).apply(); return cat;
    }
    /**
     * The squares that make up an installed area in a newer map. A busy square can be split into quarters in a newer
     * build, so when some of the area's squares are gone, every square that now lies inside its old ones is taken.
     */
    public static List<Cell> updateCells(Catalog cat, Area a) {
        ArrayList<Cell> cells = new ArrayList<>(); boolean all = true;
        for (String id : a.cells) { boolean found = false; for (Cell c : cat.cells) if (c.id.equals(id)) { cells.add(c); found = true; } all &= found; }
        if (!all) {
            cells.clear();
            for (Cell c : cat.cells) { double lon = (c.box[0] + c.box[2]) / 2, lat = (c.box[1] + c.box[3]) / 2;
                for (double[] b : a.boxes) if (lon >= b[0] && lon <= b[2] && lat >= b[1] && lat <= b[3]) { cells.add(c); break; } }
        }
        return cells;
    }
    /** Download an installed area again from a newer map. False when its squares can't be matched (then: remove and download it again). */
    public static boolean update(Context c, Catalog cat, Area a) {
        List<Cell> cells = updateCells(cat, a); if (cells.isEmpty()) return false;
        download(c, cat, cells, a.name, a.home, a); return true;
    }
    /** The installed areas that have a newer map in {@code cat}, without any whose squares can't be matched there (see updateCells). */
    static List<Area> due(Catalog cat, List<Area> installed) {
        ArrayList<Area> out = new ArrayList<>();
        for (Area a : installed) if (a.outdated(cat) && !updateCells(cat, a).isEmpty()) out.add(a);
        return out;
    }
    /**
     * Updates areas one after another, until all are done, one fails or {@code stop} is set. All in one go, because
     * directions from one area into another need both on the same build (CombinedGraph). Call off the main thread.
     * True if every area was updated.
     */
    static boolean updateAll(Context context, Catalog cat, List<Area> areas, boolean automatic, AtomicBoolean stop) {
        Context c = context.getApplicationContext();
        for (Area a : areas) if (a.dir.isDirectory() && (!claim(a.name, automatic, stop) || !install(c, cat, updateCells(cat, a), a.name, a.home, a, automatic))) return false;
        return true;
    }
    public static Catalog cached(Context c) {
        try { return parse(c.getSharedPreferences("areas", 0).getString("index", "{}")); } catch (JSONException e) { return new Catalog(Collections.emptyList(), Collections.emptyMap(), "", "", ""); }
    }

    // ---------------------------------------------------------------- installed areas
    public static final class Area {
        public final String id, name, built; public final File dir; public final double[] bounds; public final List<String> cells;
        /** The boxes of the cells it was made of, [minLon, minLat, maxLon, maxLat], and its home point [lat, lon] (null if none). */
        public final List<double[]> boxes = new ArrayList<>(); public final double[] home;
        Area(File dir, JSONObject r) throws JSONException {
            this.dir = dir; id = r.getString("id"); built = r.optString("built");
            JSONArray b = r.getJSONArray("bounds"); bounds = new double[]{b.getDouble(0), b.getDouble(1), b.getDouble(2), b.getDouble(3)};
            ArrayList<String> c = new ArrayList<>(); JSONArray a = r.optJSONArray("cells"); if (a != null) for (int i = 0; i < a.length(); i++) c.add(a.getString(i)); cells = c;
            JSONArray x = r.optJSONArray("areas"); if (x != null) for (int i = 0; i < x.length(); i++) { JSONArray q = x.optJSONArray(i); if (q != null && q.length() == 4) boxes.add(new double[]{q.optDouble(0), q.optDouble(1), q.optDouble(2), q.optDouble(3)}); }
            name = AreaNames.of(r.optString("display_name", id), boxes);
            JSONArray h = r.optJSONArray("home"); home = h != null && h.length() == 2 ? new double[]{h.optDouble(0), h.optDouble(1)} : null;
        }
        public long diskBytes() { return AreaStore.diskBytes(dir); }
        public String kmLabel() {
            double lat = (bounds[1] + bounds[3]) / 2, lon = (bounds[0] + bounds[2]) / 2;
            return Math.round(GeoMath.distance(lat, bounds[0], lat, bounds[2]) / 1000) + " × " + Math.round(GeoMath.distance(bounds[1], lon, bounds[3], lon) / 1000) + " km";
        }
        public boolean outdated(Catalog cat) { return !cat.built.isEmpty() && !built.isEmpty() && cat.built.compareTo(built) > 0; }
    }
    public static File root(Context c) { return new File(c.getFilesDir(), "regions"); }
    public static List<Area> installed(Context c) {
        ArrayList<Area> out = new ArrayList<>(); File[] dirs = root(c).listFiles(); if (dirs == null) return out;
        for (File d : dirs) if (d.getName().startsWith("area-")) try (InputStream in = new FileInputStream(new File(d, "region.json"))) { out.add(new Area(d, new JSONObject(readAll(in)))); } catch (Exception ignored) {}
        out.sort(Comparator.comparing(a -> a.name));
        return out;
    }
    /**
     * Remove an area. Its folder is first renamed out of the way in one step, so the app never sees half of it, and the
     * files (thousands of tiles) are deleted in the background instead of freezing the screen.
     */
    public static void remove(Context c, Area a) {
        new Thread(() -> {
            // The router reads the folder's tiles: closed first, so the rename never happens under a route being calculated.
            // Off the main thread: the router's worker may be busy with a route or an area's roads at that moment.
            try { NavSession.get(c).forget(a.id).get(10, java.util.concurrent.TimeUnit.SECONDS); } catch (Exception ignored) {}
            File trash = trash(c, a.id); boolean moved = a.dir.renameTo(trash);
            NavSession.get(c).reload();
            // The map lists repaint without the area; a download running meanwhile keeps its progress (and its guard).
            State now = state; post(now != null && now.running ? now : new State(a.name, 0, 0, false, false, null));
            delete(moved ? trash : a.dir);
        }, "daanvia-remove").start();
    }
    /** Folders on their way out; Housekeeping clears any left behind. */
    static final String TRASH = "trash-";
    private static File trash(Context c, String id) { return new File(root(c), TRASH + id + "-" + System.nanoTime()); }

    // ---------------------------------------------------------------- download
    public interface Listener { void onArea(State s); }
    public static final class State {
        public final String name, error; public final long done, total; public final boolean running, finished;
        /** Downloaded and checked; replaces the installed area when the ride ends. */
        public final boolean waiting;
        /** Started by MapUpdates, not by the rider: it shows its progress but never interrupts with a notice. */
        public final boolean automatic;
        State(String name, long done, long total, boolean running, boolean finished, String error) { this(name, done, total, running, finished, error, false, false); }
        State(String name, long done, long total, boolean running, boolean finished, String error, boolean waiting, boolean automatic) { this.name = name; this.done = done; this.total = total; this.running = running; this.finished = finished; this.error = error; this.waiting = waiting; this.automatic = automatic; }
        public int percent() { return total <= 0 ? 0 : (int)Math.min(100, done * 100 / total); }
        public String progressLabel() { return waiting ? "Ready · updates when the ride ends" : percent() + "% · " + Math.round(done / 1048576.0) + " of " + Math.max(1, Math.round(total / 1048576.0)) + " MB"; }
    }
    private static final List<Listener> listeners = new ArrayList<>();
    private static volatile State state; private static final AtomicBoolean cancel = new AtomicBoolean();
    private static Handler main;
    public static State state() { return state; }
    /**
     * A finished download is announced once (the "ready" notice, leaving the area picker). True the first time for that
     * download; after that it is history, so opening the picker later doesn't send the rider straight back out. An
     * automatic update is never announced. Main thread.
     */
    public static boolean announce(State s) { if (s == null || !s.finished || s.automatic || s == announced) return false; announced = s; return true; }
    private static State announced;
    public static void listen(Listener l) { synchronized (listeners) { listeners.add(l); } }
    public static void unlisten(Listener l) { synchronized (listeners) { listeners.remove(l); } }
    public static void cancel() { declined = true; cancel.set(true); }
    /** The rider cancelled the latest download. */
    static boolean declined() { return declined; }
    private static volatile boolean declined;
    /** Ends an automatic update. One that is only waiting for a ride to end goes on: it is complete. True if one was stopped. */
    static synchronized boolean stopAutomatic() {
        State s = state; if (s == null || !s.running || !s.automatic || s.waiting) return false;
        cancel.set(true); return true;
    }
    /** While the rider is choosing an area to download, automatic updates keep out of the way; afterwards any held back start again. */
    static synchronized void hold(Context c, boolean on) {
        held = on;
        if (on) heldBack |= stopAutomatic(); else if (heldBack) { heldBack = false; MapUpdates.soon(c); }
    }
    private static boolean held, heldBack;
    private static synchronized Handler main() { if (main == null) main = new Handler(Looper.getMainLooper()); return main; }
    private static void post(State s) { state = s; main().post(() -> { List<Listener> copy; synchronized (listeners) { copy = new ArrayList<>(listeners); } for (Listener l : copy) l.onArea(s); }); }

    /** Takes the one download slot. False if a download has it, once {@code stop} is set, or for an automatic update on hold. */
    private static synchronized boolean claim(String name, boolean automatic, AtomicBoolean stop) {
        if (automatic && held) { heldBack = true; return false; }
        if (stop.get() || state != null && state.running) return false;
        declined = false; cancel.set(false); post(new State(name, 0, 1, true, false, null, false, automatic)); return true;
    }
    /** Download the selection as a new area, or (with {@code replace}) refresh an existing one. One at a time. */
    public static void download(Context context, Catalog chosen, List<Cell> chosenCells, String name, double[] home, Area replace) {
        if (!claim(name, false, new AtomicBoolean())) return;
        Context c = context.getApplicationContext();
        // This area now has the newest maps: any others follow, or directions between them would stop working.
        new Thread(() -> { if (install(c, chosen, chosenCells, name, home, replace, false)) MapUpdates.soon(c); }, "daanvia-area").start();
    }
    /** Downloads, checks and installs an area in the slot taken by claim, on the calling thread. True if it is installed. */
    private static boolean install(Context c, Catalog chosen, List<Cell> chosenCells, String name, double[] home, Area replace, boolean automatic) {
        // The squares may have been picked from the index saved on the phone. If the maps were rebuilt since, take
        // the newer build, square by square: an older generation's files are eventually deleted (and before
        // generations, files were replaced in place and no longer matched their checksums).
        Catalog cat = chosen; List<Cell> cells = chosenCells;
        try { Catalog fresh = fetch(c); if (newer(fresh, chosen)) { cat = fresh; cells = same(fresh, chosenCells); } } catch (Exception ignored) {}
        if (cells.isEmpty()) { post(new State(name, 0, 1, false, false, "The maps were just updated. Choose your area again.", false, automatic)); return false; }
        ArrayList<Part> parts = new ArrayList<>(); StringBuilder what = new StringBuilder();
        for (String n : needs(cells)) { Base b = cat.base.get(n); if (b != null) parts.add(new Part(b.file, b.sha256, b.bytes, -1)); }
        for (int i = 0; i < cells.size(); i++) { Cell x = cells.get(i); parts.add(new Part(x.file, x.sha256, x.bytes, i)); }
        for (Part p : parts) what.append(p.file).append(' ').append(p.sha256).append('\n');
        String files = UUID.nameUUIDFromBytes(what.toString().getBytes(StandardCharsets.UTF_8)).toString();
        long all = bytes(cat, cells); post(new State(name, 0, all, true, false, null, false, automatic));
        File begun = begun(root(c), files); String id = replace != null ? replace.id : begun != null ? begun.getName().replace(BUILDING, "") : "area-" + System.currentTimeMillis();
        File tmp = new File(root(c), id + BUILDING), target = new File(root(c), id);
        Merger merge = null; Fetcher fetcher = null;
        try {
            // Choosing another area gives up an unfinished one. An update by itself doesn't: the rider may still go on with theirs.
            File[] others = root(c).listFiles((dir, n) -> n.endsWith(BUILDING)); if (others != null) for (File o : others) if (o.equals(tmp) ? !o.equals(begun) : !automatic) delete(o);
            // Old and new copies are side by side until the swap; an update nobody asked for mustn't fill up the phone.
            if (free(c) + diskBytes(tmp) < unpacked(all) + (automatic ? SPARE : SPARE / 4)) throw new IOException("Not enough storage");
            if (!tmp.isDirectory() && !tmp.mkdirs()) throw new IOException("Not enough storage");
            double[] bounds = {180, 90, -180, -90}; double[][] boxes = new double[cells.size()][]; JSONArray areas = new JSONArray(), ids = new JSONArray();
            for (int i = 0; i < boxes.length; i++) {
                Cell x = cells.get(i); boxes[i] = x.box;
                bounds[0] = Math.min(bounds[0], x.box[0]); bounds[1] = Math.min(bounds[1], x.box[1]); bounds[2] = Math.max(bounds[2], x.box[2]); bounds[3] = Math.max(bounds[3], x.box[3]);
                areas.put(new JSONArray().put(x.box[0]).put(x.box[1]).put(x.box[2]).put(x.box[3])); ids.put(x.id);
            }
            JSONObject had = progress(tmp); int next = had == null ? 0 : had.getInt("parts"); long done = 0; for (Part p : parts.subList(0, next)) done += p.bytes;
            merge = new Merger(tmp, boxes, had);
            fetcher = new Fetcher(files(base(c), cat), new File(c.getCacheDir(), "area-download/" + id), parts.subList(next, parts.size()), done, d -> post(new State(name, d, all, true, false, null, false, automatic)));
            for (; next < parts.size(); next++) {
                File z = fetcher.next(); cancelled(); merge.add(z, parts.get(next).cell); z.delete();
                done += parts.get(next).bytes;
                JSONObject now = new JSONObject().put("files", files).put("parts", next + 1).put("lengths", merge.lengths()).put("done", done).put("total", all);
                if (replace == null) now.put("name", name).put("cells", ids).put("home", home == null ? null : new JSONArray().put(home[0]).put(home[1]));
                File saved = new File(tmp, PROGRESS), fresh = new File(tmp, PROGRESS + ".new");
                try (FileOutputStream o = new FileOutputStream(fresh)) { o.write(now.toString().getBytes(StandardCharsets.UTF_8)); }
                if (!fresh.renameTo(saved)) throw new IOException("Not enough storage");
            }
            merge.finish(); merge = null; cancelled();
            if (!new File(tmp, "valhalla").isDirectory()) throw new IOException("The map file is incomplete");
            double[] h = home != null ? home : new double[]{(bounds[1] + bounds[3]) / 2, (bounds[0] + bounds[2]) / 2};
            JSONObject region = new JSONObject().put("id", id).put("display_name", name).put("bounds", new JSONArray().put(bounds[0]).put(bounds[1]).put(bounds[2]).put(bounds[3]))
                .put("areas", areas).put("cells", ids).put("home", new JSONArray().put(h[0]).put(h[1])).put("built", cat.built).put("generation", cat.generation)
                .put("source", "OpenStreetMap").put("license", "ODbL-1.0").put("attribution", "© OpenStreetMap contributors");
            JSONObject demo = demo(new File(tmp, "places.json"), h); if (demo != null) region.put("demo", demo);
            try (FileOutputStream o = new FileOutputStream(new File(tmp, "region.json"))) { o.write(region.toString(2).getBytes(StandardCharsets.UTF_8)); }
            new File(tmp, PROGRESS).delete();
            // A ride reads the installed area's routing tiles and road squares as it goes: an update waits for the ride to end.
            NavSession nav = NavSession.get(c);
            if (target.exists() && nav.active) { post(new State(name, all, all, true, false, null, true, automatic)); awaitRideEnd(() -> nav.active, cancel, 3000); }
            try { nav.forget(id).get(10, java.util.concurrent.TimeUnit.SECONDS); } catch (Exception ignored) {}  // closed before the folder is swapped under it
            File old = trash(c, id); boolean hadOld = target.exists();
            swap(tmp, target, old);
            if (hadOld) new Thread(() -> delete(old), "daanvia-remove").start();
            post(new State(name, all, all, false, true, null, false, automatic));
            nav.reload(hadOld && !nav.regionId.isEmpty() ? nav.regionId : id);  // an update leaves the rider on the area they are looking at
            return true;
        } catch (Exception e) {
            if (merge != null) try { merge.close(); } catch (IOException ignored) {}
            if (merge != null) try { merge.close(); } catch (IOException ignored) {}
            // Cut off by the connection, or by Android ending an automatic update: what is here already is kept for next time.
            JSONObject had = progress(tmp); boolean later = had != null && !declined && (e instanceof Lost || cancel.get());
            if (!later) delete(tmp);
            String why = cancel.get() ? "Download cancelled" : later ? "Stopped at " + percent(had) + "%. When you’re connected again, it goes on from there."
                : e instanceof IOException && !(e instanceof Lost) && e.getMessage() != null && !e.getMessage().contains("://") ? e.getMessage() : "Download failed. Check your connection and try again.";
            post(new State(name, 0, all, false, false, why, false, automatic)); return false;
        } finally { if (fetcher != null) fetcher.close(); }
    }

    // A download's folder until it is complete. It notes after every file how far it got, so one that is cut off goes on
    // from there: a big area is hundreds of files, and Android gives an automatic update ten minutes at a time.
    private static final String BUILDING = ".building", PROGRESS = "progress.json";
    private static final long KEEP_MS = 3 * 24 * 3600_000L;
    /** How far the download in this folder got; null when it can't be gone on with. */
    private static JSONObject progress(File folder) {
        try {
            JSONObject p = new JSONObject(readFile(new File(folder, PROGRESS))), lengths = p.getJSONObject("lengths");
            for (String f : Merger.FILES) if (new File(folder, f).length() < lengths.getLong(f)) return null;  // the phone went off before it was all written
            return p;
        } catch (IOException | JSONException none) { return null; }
    }
    /** The folder of an unfinished download of exactly these files, or null. */
    static File begun(File root, String files) {
        File[] all = root.listFiles((dir, n) -> n.endsWith(BUILDING)); if (all == null) return null;
        for (File f : all) { JSONObject p = progress(f); if (p != null && files.equals(p.optString("files"))) return f; }
        return null;
    }
    private static long percent(JSONObject progress) { return progress.optLong("done") * 100 / Math.max(1, progress.optLong("total")); }
    /** A new area whose download was cut off, to go on with. */
    static final class Unfinished {
        final String name; final List<Cell> cells; final double[] home; final long percent, left;
        Unfinished(JSONObject p, List<Cell> cells) { name = AreaNames.of(p.optString("name"), boxes(cells)); this.cells = cells; JSONArray h = p.optJSONArray("home"); home = h == null ? null : new double[]{h.optDouble(0), h.optDouble(1)}; percent = percent(p); left = p.optLong("total") - p.optLong("done"); }
    }
    /** The area a rider's download was cut off in; null without one, or when the maps have been rebuilt since. */
    static Unfinished unfinished(File root, Catalog cat) {
        File[] all = root.listFiles((dir, n) -> n.endsWith(BUILDING)); if (all == null) return null;
        for (File f : all) {
            JSONObject p = unfinished(f) ? progress(f) : null; JSONArray ids = p == null ? null : p.optJSONArray("cells"); if (ids == null) continue;
            HashSet<String> want = new HashSet<>(); for (int i = 0; i < ids.length(); i++) want.add(ids.optString(i));
            ArrayList<Cell> cells = new ArrayList<>(); for (Cell c : cat.cells) if (want.contains(c.id)) cells.add(c);
            if (cells.size() == want.size()) return new Unfinished(p, cells);
        }
        return null;
    }
    /** An unfinished download from the last few days, kept so it can go on. */
    static boolean unfinished(File folder) { return folder.getName().endsWith(BUILDING) && System.currentTimeMillis() - new File(folder, PROGRESS).lastModified() < KEEP_MS; }

    /** One file of a download: square number {@code cell}, or with -1 routing tiles several squares share. */
    static final class Part {
        final String file, sha256; final long bytes; final int cell;
        Part(String file, String sha256, long bytes, int cell) { this.file = file; this.sha256 = sha256; this.bytes = bytes; this.cell = cell; }
    }
    /** A file that couldn't be downloaded, after several tries. */
    static final class Lost extends IOException { Lost(Throwable why) { super(why.getMessage(), why); } }
    /**
     * Downloads files a few at a time and hands them over in order. Most are small and there can be hundreds, so waiting
     * for the server's answer to one at a time would add up.
     */
    static final class Fetcher implements Closeable {
        private static final int AT_ONCE = 4, TRIES = 5;
        private final String from; private final File dir; private final Iterator<Part> parts; private final LongConsumer progress;
        private final ExecutorService pool = Executors.newFixedThreadPool(AT_ONCE); private final ArrayDeque<Future<File>> coming = new ArrayDeque<>();
        private volatile boolean closed; private long done;
        Fetcher(String from, File dir, List<Part> parts, long done, LongConsumer progress) { this.from = from; this.dir = dir; this.parts = parts.iterator(); this.done = done; this.progress = progress; dir.mkdirs(); more(); }
        private void more() { while (coming.size() < AT_ONCE && parts.hasNext()) { Part p = parts.next(); coming.add(pool.submit(() -> fetch(p))); } }
        File next() throws IOException, InterruptedException {
            try { File f = coming.remove().get(); more(); return f; }
            catch (ExecutionException e) { if (e.getCause() instanceof Missing) throw (Missing)e.getCause(); throw new Lost(e.getCause()); }
        }
        private synchronized void got(long more) { done += more; progress.accept(done); }
        private boolean stopped() { return closed || cancel.get(); }
        private File fetch(Part p) throws IOException, InterruptedException {
            File to = new File(dir, p.file);
            for (int tries = 1; ; tries++) {
                long[] seen = {0};
                try {
                    Http.download(from + p.file, to, p.sha256, this::stopped, (d, t) -> { got(d - seen[0]); seen[0] = d; }, 10000, 30000);
                    got(to.length() - seen[0]); return to;
                } catch (IOException e) {
                    got(-seen[0]); if (e instanceof Http.Status && ((Http.Status)e).code == 404) throw new Missing();
                    if (stopped() || tries == TRIES) throw e;
                }
                // A moment without signal (a tunnel, Wi-Fi to mobile data) passes by itself: 2, 4, 8, then 16 seconds.
                for (long left = 1000L << tries; left > 0 && !stopped(); left -= 200) Thread.sleep(200);
            }
        }
        public void close() { closed = true; pool.shutdownNow(); delete(dir); }
    }

    /** A later build than {@code than} (an empty "built" is oldest). */
    static boolean newer(Catalog cat, Catalog than) { return cat.built.compareTo(than.built) > 0; }
    interface Riding { boolean now(); }
    /** Returns once no ride is on; throws if {@code stop} is set meanwhile (the download was cancelled). */
    static void awaitRideEnd(Riding riding, AtomicBoolean stop, long pollMs) throws IOException, InterruptedException {
        while (riding.now()) { if (stop.get()) throw new IOException("Download cancelled"); Thread.sleep(pollMs); }
        if (stop.get()) throw new IOException("Download cancelled");
    }
    /** Puts {@code fresh} in place of {@code target} with renames only: the old copy goes to {@code aside} first and comes back if the swap fails. */
    static void swap(File fresh, File target, File aside) throws IOException {
        boolean hadOld = target.exists();
        if (hadOld && !target.renameTo(aside)) throw new IOException("Could not save the map");
        if (!fresh.renameTo(target)) { if (hadOld) aside.renameTo(target); throw new IOException("Could not save the map"); }
    }

    /** The practice ride for the area: from its middle to a named place about 3 km away. */
    static JSONObject demo(File places, double[] home) {
        try {
            JSONObject best = null; double score = Double.MAX_VALUE;
            try (InputStream in = new BufferedInputStream(new FileInputStream(places), 1 << 16)) {
                MapJson j = new MapJson(in); j.begin('[');
                while (j.more()) {
                    String name = ""; double lat = Double.NaN, lon = Double.NaN; j.begin('{');
                    while (j.more()) switch (j.key()) { case "name": if (j.peek() == '"') name = j.string(); else j.skip(); break; case "lat": lat = j.number(); break; case "lon": lon = j.number(); break; default: j.skip(); }
                    double off = Math.abs(GeoMath.distance(home[0], home[1], lat, lon) - 3000);
                    if (off < score) { score = off; best = new JSONObject().put("name", name).put("lat", lat).put("lon", lon); }
                }
            }
            if (best == null) return null;
            return new JSONObject().put("name", best.optString("name")).put("from", new JSONArray().put(home[0]).put(home[1])).put("to", new JSONArray().put(best.getDouble("lat")).put(best.getDouble("lon")));
        } catch (Exception e) { return null; }
    }

    /**
     * Merges cell and base zips into one area folder: graph tiles keep their paths under valhalla/, roads, land and water
     * are filed by square (MapCells), and each list of points (places, parking, lots, gates; every point is in exactly one
     * cell) is joined by concatenating the cells' arrays. Roads are cut at each cell's edge and run ~110 m past it, so
     * next to a shared edge both cells' short pieces are kept and simply draw over each other.
     */
    static final class Merger implements Closeable {
        static final String[] FILES = {"places.json", "parking.json", "lots.json", "gates.json"};
        private final File dir; private final Map<String, Writer> out = new HashMap<>(); private final Map<String, Boolean> any = new HashMap<>(); private final String root; private final MapCells.Builder map;
        /** {@code had}: how far an interrupted merge in this folder got (see progress), or null to start afresh. */
        Merger(File dir, double[][] boxes, JSONObject had) throws IOException {
            this.dir = dir; root = dir.getCanonicalPath() + File.separator; map = new MapCells.Builder(dir, boxes, had != null);
            for (String f : FILES) {
                long length = had == null ? 0 : had.optJSONObject("lengths").optLong(f);
                FileOutputStream o = new FileOutputStream(new File(dir, f), true); o.getChannel().truncate(length);
                Writer w = new BufferedWriter(new OutputStreamWriter(o, StandardCharsets.UTF_8), 1 << 16); if (length == 0) w.write("["); out.put(f, w); any.put(f, length > 1);
            }
        }
        /** Adds a zip: square number {@code cell}, or shared routing tiles. */
        void add(File zip, int cell) throws IOException {
            try (ZipInputStream z = new ZipInputStream(new BufferedInputStream(new FileInputStream(zip)))) {
                ZipEntry e; byte[] b = new byte[1 << 16];
                while ((e = z.getNextEntry()) != null) {
                    if (e.isDirectory()) continue;
                    String name = e.getName().replace('\\', '/');
                    if (name.startsWith("valhalla/")) {
                        File f = new File(dir, name); if (!f.getCanonicalPath().startsWith(root)) throw new IOException("Bad map file");
                        f.getParentFile().mkdirs();
                        try (OutputStream o = new BufferedOutputStream(new FileOutputStream(f), 1 << 16)) { int n; while ((n = z.read(b)) > 0) o.write(b, 0, n); }
                    } else if (MapCells.SOURCES.contains(name)) map.add(name, z, cell);
                    // Streamed, as text it could be tens of MB. The reader is not closed: that would close the zip.
                    else if (out.containsKey(name) && inner(new InputStreamReader(z, StandardCharsets.UTF_8), out.get(name), any.get(name))) any.put(name, true);
                }
            }
            map.flush();
        }
        /** The joined files' sizes once everything added so far is written. */
        JSONObject lengths() throws IOException, JSONException { JSONObject o = new JSONObject(); for (String f : FILES) { out.get(f).flush(); o.put(f, new File(dir, f).length()); } return o; }
        void finish() throws IOException { for (Writer w : out.values()) w.write("]"); close(); map.finish(""); }
        /**
         * Copies the array contents between a file's wrapper (after the first '[', before the last ']'), trimmed, to
         * {@code w}, with a ',' first when {@code comma}. True if anything was written (an empty array writes nothing).
         * Only the text since the latest ']' is held back, as it may be the last one; everything else goes straight
         * through. A file with no closing ']' is broken and throws.
         */
        static boolean inner(Reader in, Writer w, boolean comma) throws IOException {
            Trim t = new Trim(w, comma); char[] b = new char[1 << 16]; int n; boolean open = false, closed = false;
            StringBuilder held = new StringBuilder();
            while ((n = in.read(b)) > 0) for (int i = 0; i < n; i++) {
                char ch = b[i];
                if (!open) open = ch == '[';
                else if (ch == ']') { closed = true; for (int k = 0; k < held.length(); k++) t.put(held.charAt(k)); held.setLength(0); held.append(ch); }  // not the last ']' after all
                else if (held.length() > 0) held.append(ch);
                else t.put(ch);
            }
            if (open && !closed) throw new IOException("The map file is damaged");
            return t.done();
        }
        /** Writes content trimmed: leading spaces dropped, spaces held until more content follows, so trailing ones go too. */
        private static final class Trim {
            private final Writer w; private final boolean comma; private final char[] o = new char[1 << 16]; private int on; private boolean wrote;
            private final StringBuilder space = new StringBuilder();
            Trim(Writer w, boolean comma) { this.w = w; this.comma = comma; }
            void put(char x) throws IOException {
                if (x <= ' ') { if (wrote) space.append(x); return; }
                if (!wrote) { wrote = true; if (comma) out(','); }
                for (int k = 0; k < space.length(); k++) out(space.charAt(k));
                space.setLength(0); out(x);
            }
            private void out(char x) throws IOException { if (on == o.length) { w.write(o, 0, on); on = 0; } o[on++] = x; }
            boolean done() throws IOException { if (on > 0) w.write(o, 0, on); on = 0; return wrote; }
        }
        public void close() throws IOException { for (Writer w : out.values()) w.close(); }
    }

    // ---------------------------------------------------------------- io
    /** HTTP 404. */
    static final class Missing extends IOException { Missing() { super("That map isn’t available yet"); } }
    /** The map index (a few MB at most); a 404 as Missing. */
    private static String index(String url) throws IOException {
        try { return Http.getText(url, 10000, 30000, 32L << 20); } catch (Http.Status e) { if (e.code == 404) throw new Missing(); throw e; }
    }
    /** A whole file as text, closing it again (readAll leaves the stream open: a zip is read entry by entry). */
    static String readFile(File f) throws IOException { try (InputStream in = new FileInputStream(f)) { return readAll(in); } }
    static String readAll(InputStream in) throws IOException { return Http.readAll(in); }
    public static long diskBytes(File f) { if (f.isFile()) return f.length(); long s = 0; File[] k = f.listFiles(); if (k != null) for (File x : k) s += diskBytes(x); return s; }
    /** The squares of {@code picked} in a newer index: the same ids, or the quarters a busy square was split into. */
    static List<Cell> same(Catalog fresh, List<Cell> picked) {
        ArrayList<Cell> out = new ArrayList<>();
        for (Cell p : picked) {
            boolean found = false; for (Cell f : fresh.cells) if (f.id.equals(p.id)) { out.add(f); found = true; break; }
            if (!found) for (Cell f : fresh.cells) { double lon = (f.box[0] + f.box[2]) / 2, lat = (f.box[1] + f.box[3]) / 2;
                if (lon >= p.box[0] && lon <= p.box[2] && lat >= p.box[1] && lat <= p.box[3] && !out.contains(f)) out.add(f); }
        }
        return out;
    }
    private static void cancelled() throws IOException { if (cancel.get()) throw new IOException("Download cancelled"); }
    public static void delete(File f) { File[] k = f.listFiles(); if (k != null) for (File x : k) delete(x); f.delete(); }
}
