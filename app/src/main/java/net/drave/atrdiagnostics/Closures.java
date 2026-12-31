package net.drave.atrdiagnostics;

import android.content.Context;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Daanvia's own list of closed roads and roadworks (closures/closures.json in the repository), for what the map data
 * doesn't know: a broken bridge, a detour. Fetched when there is signal and kept on the phone, so it works without.
 * Nothing about the rider is sent. Routes keep off closed roads; roadworks on a route are only mentioned.
 */
final class Closures {
    private Closures() {}
    private static final String URL = "https://raw.githubusercontent.com/danrave1234/daanvia/main/closures/closures.json";
    private static final long CHECK_MS = 6 * 3600_000L;
    /** The router takes at most 50 roads to keep off; the rider's own marks share them (NavSession.avoiding). */
    static final int MAX_AVOIDED = 40;

    static final class Closure {
        final String name; final double lat, lon; final boolean closed;
        Closure(String name, double lat, double lon, boolean closed) { this.name = name; this.lat = lat; this.lon = lon; this.closed = closed; }
    }

    /** The entries that still count on {@code today} (YYYY-MM-DD). An entry that can't be read is left out, not the whole list. */
    static List<Closure> parse(String json, String today) throws JSONException {
        JSONArray all = new JSONObject(json).getJSONArray("closures"); List<Closure> out = new ArrayList<>();
        for (int i = 0; i < all.length(); i++) {
            JSONObject o = all.optJSONObject(i); if (o == null) continue;
            String name = o.optString("name").trim(), status = o.optString("status"), until = o.optString("until");
            double lat = o.optDouble("lat"), lon = o.optDouble("lon");
            if (name.isEmpty() || !(Math.abs(lat) <= 90) || !(Math.abs(lon) <= 180) || !until.matches("\\d{4}-\\d{2}-\\d{2}") || until.compareTo(today) < 0) continue;
            if (status.equals("closed") || status.equals("works")) out.add(new Closure(name, lat, lon, status.equals("closed")));
        }
        return Collections.unmodifiableList(out);
    }

    private static List<Closure> kept = Collections.emptyList(); private static String keptFor = "";
    /** The list on this phone, without the entries that have run out; empty when none was fetched yet. */
    static synchronized List<Closure> current(Context c) {
        File f = file(c); String today = java.time.LocalDate.now().toString(), key = today + ":" + f.lastModified();
        if (key.equals(keptFor)) return kept;
        List<Closure> now = Collections.emptyList();
        if (f.isFile()) try { now = parse(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8), today); }
            catch (IOException | JSONException e) { android.util.Log.w("Daanvia", "Road closures unreadable", e); }
        kept = now; keptFor = key; return now;
    }
    /** Fetch the list again if the last look was over 6 hours ago. Off the main thread; without signal the old list stays. */
    static void refresh(Context c) {
        android.content.SharedPreferences p = c.getSharedPreferences("ui", 0); long now = System.currentTimeMillis(), last = p.getLong("closures_checked", 0);
        if (now >= last && now - last < CHECK_MS) return;
        try {
            String json = Http.getText(URL, 8000, 8000, 512 * 1024); parse(json, "0000-00-00");  // a broken file never replaces a good one
            File part = new File(c.getFilesDir(), "closures.part");
            try (FileOutputStream o = new FileOutputStream(part)) { o.write(json.getBytes(StandardCharsets.UTF_8)); }
            if (part.renameTo(file(c))) p.edit().putLong("closures_checked", now).apply();
        } catch (Exception offline) { android.util.Log.i("Daanvia", "Road closures not fetched: " + offline.getClass().getSimpleName()); }
    }
    /** For Settings: how many are listed and when the list was last fetched. */
    static String status(Context c) {
        long at = c.getSharedPreferences("ui", 0).getLong("closures_checked", 0);
        if (at == 0) return "Road closures: not downloaded yet. They come on their own when there’s signal.";
        int n = current(c).size(); return "Road closures and roadworks: " + (n == 0 ? "none listed" : n + " listed") + " · checked " + android.text.format.DateUtils.getRelativeTimeSpanString(at, System.currentTimeMillis(), 60_000L);
    }
    private static File file(Context c) { return new File(c.getFilesDir(), "closures.json"); }

    /**
     * Whether a point can matter to a trip: within 40 km of the straight line between its ends, or a third of the trip's
     * length for a long one, since roads don't run straight.
     */
    static boolean nearTrip(double lat, double lon, double fromLat, double fromLon, double toLat, double toLon) {
        double reach = Math.max(40_000, GeoMath.distance(fromLat, fromLon, toLat, toLon) / 3);
        return GeoMath.segmentDistance(lat, lon, new double[]{fromLat, fromLon}, new double[]{toLat, toLon}) <= reach;
    }
    /** The listed places a route runs over: within 30 m of its line, in the order they come. */
    static List<Closure> on(List<double[]> route, List<Closure> all) {
        List<Closure> out = new ArrayList<>(); if (all.isEmpty()) return out;
        for (int i = 0; i + 1 < route.size(); i++) for (Closure c : all) {
            double[] a = route.get(i), b = route.get(i + 1);
            if (!out.contains(c) && GeoMath.segmentDistance(c.lat, c.lon, a, b) <= 30) out.add(c);
        }
        return out;
    }
    /** What the route card says about them, or "" when the route has none. */
    static String notice(List<Closure> onRoute) {
        List<String> closed = new ArrayList<>(), works = new ArrayList<>();
        for (Closure c : onRoute) (c.closed ? closed : works).add(c.name);
        String out = closed.isEmpty() ? "" : "Reported closed on this route: " + String.join("; ", closed) + ". No way around it was found.";
        if (!works.isEmpty()) out += (out.isEmpty() ? "" : "\n") + "Roadworks on this route: " + String.join("; ", works) + ". Expect a detour.";
        return out;
    }
}
