package net.drave.atrdiagnostics;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * The phone app a bike display is told it is talking to. A display can turn an app away by its name ({"status":false} to
 * the first hello), so the name it is likeliest to know goes first and the next one only after a refusal. The name it took
 * is kept with the saved bike. Nothing but what the bike reads changes.
 */
final class BikeApp {
    final String id, build; final int version;
    /** Whether the answer to the licence check gives the display's own "client_set" back, or leaves it empty. */
    final boolean echoesClientSet;
    private BikeApp(String id, int version, String build, boolean echoesClientSet) { this.id = id; this.version = version; this.build = build; this.echoesClientSet = echoesClientSet; }

    /**
     * Carbit Ride's worldwide edition, version 2.4, which most brands tell their riders to use. Under Daanvia's own name the
     * QJ dashboard showed its turn-arrow screen in Chinese and never kept the time; for Carbit Ride it does both.
     */
    static final BikeApp CARBIT = new BikeApp("net.easyconn.easyride.wws", 47, "V:2.4(47)-eee8ab8d1-ONLINE", false);
    /** CFMOTO's own app. Riders' open projects connect CFMOTO displays, and other brands' too, under this name; not tried by us. */
    static final BikeApp CFMOTO = new BikeApp("com.cfmoto.cfmotointernational", 126, "", true);

    /** The names to try on a bike, in order: the one it {@code took} before, then its brand's (told by the display's Wi-Fi name). */
    static List<BikeApp> order(String ssid, String took) {
        List<BikeApp> all = new ArrayList<>();
        if (ssid != null && ssid.toUpperCase(java.util.Locale.ROOT).contains("CFMOTO")) { all.add(CFMOTO); all.add(CARBIT); } else { all.add(CARBIT); all.add(CFMOTO); }
        for (BikeApp a : new ArrayList<>(all)) if (a.id.equals(took)) { all.remove(a); all.add(0, a); }
        return all;
    }
    /** The first message to a display. */
    byte[] hello() throws JSONException { return Pxc.encode(Pxc.PROBE, new JSONObject().put("phoneType", "Android").put("packageName", id).toString()); }
    /** Whether the display's answer lets this app in; anything but a yes or no throws. */
    static boolean letIn(Pxc reply) throws IOException, JSONException {
        if (reply.command != Pxc.ACK) throw new IOException("Unexpected answer 0x" + Integer.toHexString(reply.command) + " to the first hello");
        return new JSONObject(reply.text()).optBoolean("status", false);
    }
}
