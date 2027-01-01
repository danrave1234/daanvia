package net.drave.atrdiagnostics;

import org.json.*;

/**
 * Asks Overpass, OpenStreetMap's public read-only query service (free, no key), whether a lot is still mapped, with its
 * current tags and last edit date; a deleted lot comes back with no elements. (OpenStreetMap's own API is meant for
 * editors, not apps reading data.) Runs only when the rider opens a lot; never during a ride. Call off the main thread.
 */
public final class LiveCheck {
    public static final class Result {
        public final boolean reachable, exists; public final JSONObject tags; public final String edited;
        Result(boolean reachable, boolean exists, JSONObject tags, String edited) { this.reachable = reachable; this.exists = exists; this.tags = tags; this.edited = edited; }
    }
    private LiveCheck() {}

    public static Result check(String id) {
        final String element = element(id); if (element == null) return new Result(false, false, null, null);
        // Public Overpass servers are often busy: ask three at once and take the first answer, so the rider waits for the
        // quickest one instead of each in turn.
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(SERVERS.length);
        java.util.concurrent.CompletionService<Result> answers = new java.util.concurrent.ExecutorCompletionService<>(pool);
        for (String server : SERVERS) answers.submit(() -> ask(server, element));
        try { for (int i = 0; i < SERVERS.length; i++) { Result r = answers.take().get(); if (r.reachable) return r; } }
        catch (Exception ignored) {}
        finally { pool.shutdownNow(); }
        return new Result(false, false, null, null);
    }
    /**
     * What to ask for: "w1537911054" is a way. The parking on a route's card comes from a list that has the number only,
     * and a node, a way and a relation can share one, so all three are asked for. Null for a lot that isn't on OpenStreetMap.
     */
    static String element(String id) {
        if (id == null || !id.matches("[nwr]?[0-9]{1,18}")) return null;
        String number = id.replaceAll("^[nwr]", "");
        switch (id.charAt(0)) { case 'n': return "node(" + number + ")"; case 'w': return "way(" + number + ")"; case 'r': return "relation(" + number + ")"; default: return "(node(" + number + ");way(" + number + ");relation(" + number + ");)"; }
    }
    private static final String[] SERVERS = {"https://overpass-api.de/api/interpreter", "https://maps.mail.ru/osm/tools/overpass/api/interpreter", "https://overpass.private.coffee/api/interpreter"};
    private static Result ask(String server, String element) {
        try {
            String query = "[out:json][timeout:10];" + element + ";out tags meta;";
            // Busy or unreachable (any error, a non-200 answer included): this server is skipped.
            return parse(Http.postForm(server, query, 6000, 20000, 2 * 1024 * 1024, "Accept", "application/json"));
        } catch (Exception e) { return new Result(false, false, null, null); }
    }

    static Result parse(String body) throws JSONException {
        JSONArray els = new JSONObject(body).optJSONArray("elements");
        for (int i = 0; els != null && i < els.length(); i++) {
            JSONObject e = els.getJSONObject(i), tags = e.optJSONObject("tags"); String kind = tags == null ? "" : tags.optString("amenity"), ts = e.optString("timestamp", "");
            if (kind.equals("parking") || kind.equals("motorcycle_parking")) return new Result(true, true, tags, ts.length() >= 10 ? ts.substring(0, 10) : null);
        }
        return new Result(true, false, null, null);
    }
}
