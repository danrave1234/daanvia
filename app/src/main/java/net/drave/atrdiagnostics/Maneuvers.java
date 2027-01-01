package net.drave.atrdiagnostics;

/** Maps Valhalla maneuver types to the turn icons shown on the phone. */
public final class Maneuvers {
    private Maneuvers() {}

    /** Keep left or right, a ramp, an exit or a slight turn: where two roads split and it's easy to take the wrong one. */
    public static boolean fork(int type) { return type == 9 || type == 16 || (type >= 17 && type <= 24); }
    /** The short command for a fork, said and shown first so it isn't lost behind the street name; null for other turns. */
    public static String forkCommand(int type) {
        switch (type) {
            case 9: case 18: case 20: case 23: return "Keep right";
            case 16: case 19: case 21: case 24: return "Keep left";
            case 17: case 22: return "Keep straight";
            default: return null;
        }
    }
    /** What the turn card says under the distance: for a fork, "Keep left · overpass · Street"; otherwise the street. */
    public static String label(org.json.JSONObject m, String street) {
        if (m == null) return street;
        String command = fork(m.optInt("type")) ? forkCommand(m.optInt("type")) : null;
        if (command == null) return street;
        String structure = m.optString("structure", "");
        return command + (structure.isEmpty() ? "" : " · " + structure) + (street == null || street.isEmpty() ? "" : " · " + street);
    }
    /**
     * The road a maneuver leads onto (else the one it begins on), as a rider reads it on a sign: the first of its names
     * with a word in it, so a road the router lists as "840 / Don Andres Soriano Avenue" is Don Andres Soriano Avenue,
     * not the national route number. A road known only by its number keeps it; empty when the map has no name at all.
     */
    public static String road(org.json.JSONObject m) {
        if (m == null) return "";
        String name = named(m.optJSONArray("street_names"));
        return name.isEmpty() ? named(m.optJSONArray("begin_street_names")) : name;
    }
    /** The first name with a word of three letters or more ("N8", "840" and "C-3" have none), else the first name. */
    private static String named(org.json.JSONArray names) {
        if (names == null || names.length() == 0) return "";
        for (int i = 0; i < names.length(); i++) { String n = names.optString(i, "").trim(); if (WORD.matcher(n).find()) return n; }
        return names.optString(0, "").trim();
    }
    private static final java.util.regex.Pattern WORD = java.util.regex.Pattern.compile("\\p{L}{3,}");
    /** That road, or the maneuver's own instruction when it has no name; {@code fallback} for no maneuver at all. */
    public static String streetOf(org.json.JSONObject m, String fallback) {
        if (m == null) return fallback;
        String place = m.optString("place"); if (!place.isEmpty()) return place;
        String road = road(m); if (!road.isEmpty()) return road;
        // Valhalla's instruction is a sentence ("Turn left."): on a card it reads better without the full stop.
        String said = m.optString("instruction", fallback);
        return said.endsWith(".") ? said.substring(0, said.length() - 1) : said;
    }
    static boolean arrival(org.json.JSONObject m) { int t = m.optInt("type"); return t >= 4 && t <= 6; }
    /**
     * In a trip the router calls every stop "your destination": each arrival gets its own stop's name ("place" in the
     * maneuver), on the cards and in what the voice says.
     */
    static void nameStops(org.json.JSONArray maneuvers, java.util.List<TripStop> stops) throws org.json.JSONException {
        for (int i = 0; i < maneuvers.length(); i++) {
            org.json.JSONObject m = maneuvers.getJSONObject(i); int leg = m.optInt("leg", -1);
            if (!arrival(m) || leg < 0 || leg >= stops.size()) continue;
            String place = stops.get(leg).name; m.put("place", place);
            for (String said : new String[]{"instruction", "verbal_pre_transition_instruction", "verbal_transition_alert_instruction", "verbal_succinct_transition_instruction"})
                if (m.has(said)) m.put(said, m.getString(said).replaceAll("(?i)your destination", java.util.regex.Matcher.quoteReplacement(place)));
        }
    }
    public static int icon(int valhallaType) {
        switch (valhallaType) {
            case 4: case 5: case 6: return IconDrawable.FLAG;                       // destination
            case 2: case 10: return IconDrawable.RIGHT;                             // start right, right
            case 3: case 15: return IconDrawable.LEFT;                              // start left, left
            case 9: case 18: case 20: case 23: return IconDrawable.SLIGHT_RIGHT;    // slight / ramp / exit / stay right
            case 16: case 19: case 21: case 24: return IconDrawable.SLIGHT_LEFT;
            case 11: return IconDrawable.SHARP_RIGHT;
            case 14: return IconDrawable.SHARP_LEFT;
            case 12: case 13: return IconDrawable.UTURN;
            case 26: case 27: return IconDrawable.ROUNDABOUT;
            case 25: case 37: case 38: return IconDrawable.MERGE;
            default: return IconDrawable.STRAIGHT;
        }
    }
}
