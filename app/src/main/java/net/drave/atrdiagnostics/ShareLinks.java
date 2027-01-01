package net.drave.atrdiagnostics;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads what a rider shares from Google Maps (or any geo: link): a place's name and coordinates, so they can ride there or
 * keep it offline (for example a private "Balay ni Drave"), or the stops of directions. Google's short links need one
 * online redirect lookup, and its links to a place by number one more; everything else is parsed locally.
 */
public final class ShareLinks {
    private ShareLinks() {}

    public static final class Place {
        public final String name; public final double lat, lon; public final String unresolved;
        /** Shared directions: every stop after the start, two or more. Empty for a place. */
        final List<TripStop> stops;
        Place(String name, double lat, double lon, String unresolved) { this(name, lat, lon, unresolved, Collections.emptyList()); }
        private Place(String name, double lat, double lon, String unresolved, List<TripStop> stops) { this.name = name; this.lat = lat; this.lon = lon; this.unresolved = unresolved; this.stops = stops; }
        public boolean located() { return unresolved == null && !Double.isNaN(lat); }
    }

    /** The name of a place shared without one. */
    static final String UNNAMED = "Shared place";
    private static final Pattern URL = Pattern.compile("(https?://\\S+|geo:\\S+)", Pattern.CASE_INSENSITIVE);
    /** Loose text needs 3+ decimals so zoom levels and prices are not read as coordinates; explicit parameters do not. */
    private static final String NUM = "(-?\\d{1,3}\\.\\d{3,})", ANY = "(-?\\d{1,3}(?:\\.\\d+)?)";
    private static final Pattern DATA = Pattern.compile("!3d" + NUM + "!4d" + NUM);
    private static final Pattern AT = Pattern.compile("@" + NUM + "," + NUM);
    private static final Pattern PARAM = Pattern.compile("[?&](?:q|ll|query|destination|center|daddr|sll)=(?:loc:)?" + ANY + "(?:,|%2C)\\s*" + ANY, Pattern.CASE_INSENSITIVE);
    private static final Pattern GEO = Pattern.compile("geo:" + ANY + "," + ANY, Pattern.CASE_INSENSITIVE);
    private static final Pattern GEO_Q = Pattern.compile("[?&]q=" + ANY + "(?:,|%2C)" + ANY + "(?:\\(([^)]*)\\))?", Pattern.CASE_INSENSITIVE);
    private static final Pattern PLAIN = Pattern.compile("(?<![\\d.])" + NUM + "\\s*,\\s*" + NUM + "(?![\\d.])");
    private static final Pattern PLACE = Pattern.compile("/maps/place/([^/@?]+)");
    private static final Pattern DIRECTIONS = Pattern.compile("/maps/dir/([^?#]*)");
    /** A place's number at Google: the second half of its "0x…:0x…" id, or spelled out as cid. */
    private static final Pattern ID = Pattern.compile("(?:!1s|[?&]ftid=)0x[0-9a-f]+(?::|%3A)0x([0-9a-f]{1,16})", Pattern.CASE_INSENSITIVE), CID = Pattern.compile("[?&]cid=(\\d{1,20})");
    private static final Pattern CONTINUE = Pattern.compile("[?&]continue=([^&]+)");

    /** Parse shared text. Returns null if it holds no link or coordinates at all. */
    public static Place parse(String text) {
        if (text == null || text.trim().isEmpty()) return null;
        text = text.trim();
        Matcher u = URL.matcher(text);
        String url = u.find() ? u.group(1) : null;
        String name = (url == null ? "" : text.replace(url, "")).replaceAll("\\s+", " ").trim();
        if (url == null) {
            double[] c = coords(text, ANYWHERE);
            String label = PLAIN.matcher(text).replaceAll(" ").replaceAll("\\s+", " ").trim();
            return c == null ? null : new Place(label.isEmpty() ? UNNAMED : label, c[0], c[1], null);
        }
        return fromUrl(url, name);
    }

    static Place fromUrl(String url, String name) {
        Matcher cont = CONTINUE.matcher(url);
        if (url.contains("consent.google") && cont.find()) url = decode(cont.group(1));
        if (DIRECTIONS.matcher(url).find()) {
            // Never read as one place: the first coordinates in such a link are where the directions start.
            List<TripStop> stops = directions(url); TripStop end = stops.isEmpty() ? null : stops.get(stops.size() - 1);
            if (end == null) { double[] c = coords(url, PARAM); return c == null ? new Place(UNNAMED, Double.NaN, Double.NaN, url) : new Place(UNNAMED, c[0], c[1], null); }
            return new Place(end.name, end.lat, end.lon, null, stops.size() > 1 ? stops : Collections.emptyList());
        }
        if (name == null || name.isEmpty()) { Matcher p = PLACE.matcher(url); if (p.find()) name = shortName(decode(p.group(1))); }
        Matcher gq = GEO_Q.matcher(url);
        if (url.toLowerCase(java.util.Locale.ROOT).startsWith("geo:") && gq.find() && gq.group(3) != null && (name == null || name.isEmpty())) name = decode(gq.group(3)).trim();
        double[] c = coords(url, cid(url) == null ? ANYWHERE : EXACT);
        if (name == null || name.isEmpty()) name = UNNAMED;
        if (c != null) return new Place(name, c[0], c[1], null);
        return new Place(name, Double.NaN, Double.NaN, url);
    }

    /**
     * The stops of a directions link after its start, which a ride replaces with where the rider is. The names are in the
     * path and the positions in the data after it, in the same order. Empty when a stop has no position.
     */
    static List<TripStop> directions(String url) {
        Matcher m = DIRECTIONS.matcher(url); if (!m.find()) return Collections.emptyList();
        String path = m.group(1), data = ""; int at = path.indexOf("/@"), d = path.indexOf("/data=");
        if (d >= 0) data = decode(path.substring(d + 6));
        int end = at >= 0 && (d < 0 || at < d) ? at : d; String[] names = (end < 0 ? path : path.substring(0, end)).split("/", -1);
        List<double[]> spots = waypoints(data);
        ArrayList<TripStop> out = new ArrayList<>();
        for (int i = 1; i < names.length; i++) {
            String name = decode(names[i]).trim(); double[] typed = coords(name, PLAIN), c = spots.size() == names.length && spots.get(i) != null ? spots.get(i) : typed;
            if (name.isEmpty() && c == null && i == names.length - 1) break;  // a slash at the end
            if (c == null || out.size() == TripStop.MAX) return Collections.emptyList();
            out.add(new TripStop(typed != null || name.isEmpty() ? "Map pin" : shortName(name), c[0], c[1]));
        }
        return out;
    }
    /**
     * The position of each waypoint in a directions link's data, null where it gives none (the rider's own location). The
     * data is a list of fields split by "!", where "4m25" or "1m5" opens a group of that many fields: the waypoints are the
     * 1m groups inside the first pair of 4m groups.
     */
    private static List<double[]> waypoints(String data) {
        ArrayList<double[]> out = new ArrayList<>(); String[] f = data.split("!"); int i = 0;
        while (i + 1 < f.length && !(f[i].matches("4m\\d{1,4}") && f[i + 1].matches("4m\\d{1,4}"))) i++;
        for (i += 2; i < f.length && f[i].matches("1m\\d{1,4}"); ) {
            int n = Integer.parseInt(f[i].substring(2)), stop = Math.min(f.length, i + 1 + n); double[] at = null;
            for (int j = i + 1; j + 1 < stop && at == null; j++) {
                if (f[j].startsWith("3d") && f[j + 1].startsWith("4d")) at = coords(f[j].substring(2) + "," + f[j + 1].substring(2), EXACT_PAIR);
                else if (f[j].startsWith("1d") && f[j + 1].startsWith("2d")) at = coords(f[j + 1].substring(2) + "," + f[j].substring(2), EXACT_PAIR);
            }
            out.add(at); i = stop;
        }
        return out;
    }
    /** "SM Seaside City Cebu" from "SM Seaside City Cebu, Cebu South Coastal Rd, Cebu City, 6000 Cebu". A floor or house number keeps the part after it. */
    static String shortName(String full) {
        String[] parts = full.trim().split(",\\s*");
        return parts.length > 1 && (parts[0].isEmpty() || Character.isDigit(parts[0].charAt(0))) ? parts[0] + ", " + parts[1] : parts[0];
    }
    /** The place's number at Google in a link, or null. */
    static String cid(String url) {
        Matcher m = ID.matcher(url); if (m.find()) return Long.toUnsignedString(Long.parseUnsignedLong(m.group(1), 16));
        m = CID.matcher(url); return m.find() ? m.group(1) : null;
    }

    /** In the order Google Maps encodes them most precisely: place data, query, viewport, geo, plain text. */
    private static final Pattern[] ANYWHERE = {DATA, PARAM, GEO_Q, AT, GEO, PLAIN};
    /** Only what marks the place itself: a link that also gives its number has a better answer than the middle of the screen. */
    private static final Pattern[] EXACT = {DATA, PARAM, GEO_Q};
    private static final Pattern EXACT_PAIR = Pattern.compile("^" + ANY + "," + ANY + "$");
    private static double[] coords(String s, Pattern... patterns) {
        for (Pattern p : patterns) {
            Matcher m = p.matcher(s);
            while (m.find()) {
                double lat = Double.parseDouble(m.group(1)), lon = Double.parseDouble(m.group(2));
                if (Math.abs(lat) <= 90 && Math.abs(lon) <= 180 && !(lat == 0 && lon == 0)) return new double[]{lat, lon};
            }
        }
        return null;
    }

    /**
     * A place's own position, from the small page Google serves for embedding its map on a website. Links shared from the
     * Google Maps app name the place only by its number, and the full page they open never states where it is: its
     * numbers are the middle of the map and parts of its scripts.
     */
    private static Place lookUp(String cid, String name) throws IOException {
        String url = "https://maps.google.com/maps?cid=" + cid + "&output=embed";
        for (int hop = 0; hop < 4 && google(url); hop++) {
            HttpURLConnection c = open(url);
            try {
                String next = redirect(c, url); if (next != null) { url = next; continue; }
                if (c.getResponseCode() != 200) return null;
                ByteArrayOutputStream out = new ByteArrayOutputStream(); byte[] buf = new byte[8192]; int n;
                try (InputStream in = c.getInputStream()) { while ((n = in.read(buf)) > 0 && out.size() < 200_000) out.write(buf, 0, n); }
                return embedded(out.toString(StandardCharsets.UTF_8.name()), cid, name);
            } finally { c.disconnect(); }
        }
        return null;
    }
    /** The place with this number in an embed page: ["0x…:0x…","name, address",[lat,lon],"number"],"name". Null without it. */
    static Place embedded(String page, String cid, String name) {
        Matcher m = Pattern.compile("\\[" + NUM + "," + NUM + "\\],\"" + cid + "\"\\](?:,\"((?:[^\"\\\\]|\\\\.)*)\")?").matcher(page);
        if (!m.find()) return null;
        double[] at = coords(m.group(1) + "," + m.group(2), EXACT_PAIR); if (at == null) return null;
        if (name.equals(UNNAMED) && m.group(3) != null) try { String real = new org.json.JSONArray("[\"" + m.group(3) + "\"]").getString(0).trim(); if (!real.isEmpty()) name = real; } catch (org.json.JSONException ignored) {}
        return new Place(name, at[0], at[1], null);
    }
    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection)new URL(url).openConnection();
        c.setInstanceFollowRedirects(false); c.setConnectTimeout(8000); c.setReadTimeout(8000);
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) Daanvia");
        return c;
    }
    /** Where this answer sends the browser next, or null. */
    private static String redirect(HttpURLConnection c, String from) throws IOException {
        int code = c.getResponseCode(); String next = c.getHeaderField("Location");
        return code >= 300 && code < 400 && next != null ? new URL(new URL(from), next).toString() : null;
    }

    private static String decode(String s) { try { return URLDecoder.decode(s, StandardCharsets.UTF_8.name()); } catch (Exception e) { return s; } }

    static boolean google(String url) {
        try { String h = new URL(url).getHost().toLowerCase(java.util.Locale.ROOT); return h.matches("(.+\\.)?(google\\.[a-z]{2,3}(\\.[a-z]{2})?|goo\\.gl|g\\.co)"); }
        catch (Exception e) { return false; }
    }
    /** Follow a short link's redirects (online, once) until a link gives coordinates or the place's number. {@code p} itself when none does. Call off the main thread. */
    public static Place resolve(Place p) throws IOException {
        String url = p.unresolved;
        for (int hop = 0; hop < 8 && url != null; hop++) {
            Place found = fromUrl(url, p.name.equals(UNNAMED) ? "" : p.name);
            if (found.located()) return found;
            // Only Google's own map links are followed: shared text can hold any link, and opening it tells that site the phone's address.
            if (!google(url)) break;
            String cid = DIRECTIONS.matcher(url).find() ? null : cid(url);
            if (cid != null) { Place at = null; try { at = lookUp(cid, found.name); } catch (IOException noSignal) { /* its name is still worth searching for */ } return at != null ? at : found; }
            HttpURLConnection c = open(url);
            try { url = redirect(c, url); } finally { c.disconnect(); }
        }
        return p;
    }
}
