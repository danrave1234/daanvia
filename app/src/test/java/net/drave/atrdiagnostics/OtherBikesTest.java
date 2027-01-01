package net.drave.atrdiagnostics;

import static org.junit.Assert.*;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONObject;
import org.junit.Test;

/** What lets Daanvia talk to displays of other brands: the app's name, unknown requests, and Moto Morini's QR code. */
public class OtherBikesTest {
    private static List<String> names(String ssid, String took) { List<String> n = new ArrayList<>(); for (BikeApp a : BikeApp.order(ssid, took)) n.add(a.id); return n; }
    private static final String CARBIT = "net.easyconn.easyride.wws", CFMOTO = "com.cfmoto.cfmotointernational";

    @Test public void aBikeHearsTheNameItIsLikeliestToKnowFirst() {
        assertEquals(List.of(CARBIT, CFMOTO), names("qj-5G-1234", "")); assertEquals(List.of(CARBIT, CFMOTO), names("", "")); assertEquals(List.of(CARBIT, CFMOTO), names(null, null));
        assertEquals(List.of(CFMOTO, CARBIT), names("CFMOTO-f46457", "")); assertEquals(List.of(CFMOTO, CARBIT), names("DIRECT-CF-cfmoto-805120", ""));
    }
    @Test public void theNameABikeTookBeforeGoesFirst() {
        assertEquals(List.of(CFMOTO, CARBIT), names("qj-5G-1234", CFMOTO)); assertEquals(List.of(CARBIT, CFMOTO), names("CFMOTO-f46457", CARBIT)); assertEquals(List.of(CARBIT, CFMOTO), names("qj-5G-1234", "an.older.name"));
    }
    @Test public void theFirstHelloIsWhatTheQjAlwaysGot() throws Exception {
        Pxc hello = Pxc.read(new ByteArrayInputStream(BikeApp.CARBIT.hello())); JSONObject o = new JSONObject(hello.text());
        assertEquals(Pxc.PROBE, hello.command); assertEquals("Android", o.getString("phoneType")); assertEquals(CARBIT, o.getString("packageName")); assertEquals(2, o.length());
        assertEquals(47, BikeApp.CARBIT.version); assertFalse(BikeApp.CARBIT.echoesClientSet);
    }
    @Test public void onlyAClearYesLetsTheAppIn() throws Exception {
        assertTrue(BikeApp.letIn(new Pxc(Pxc.ACK, "{\"status\":true}".getBytes()))); assertFalse(BikeApp.letIn(new Pxc(Pxc.ACK, "{\"status\":false}".getBytes()))); assertFalse(BikeApp.letIn(new Pxc(Pxc.ACK, "{}".getBytes())));
        try { BikeApp.letIn(new Pxc(0x10001, new byte[0])); fail("took another message for an answer"); } catch (IOException expected) { assertTrue(expected.getMessage().contains("0x10001")); }
    }
    @Test public void onlyRequestsAreAnswered() {
        assertTrue(Pxc.wantsAnswer(0x10780)); assertTrue(Pxc.wantsAnswer(0x1fffe));
        for (int c : new int[]{0x10781, 0x201c0, 0x201c1, 0x30010, 0x70000000, 0x10, 0, -2}) assertFalse(Integer.toHexString(c), Pxc.wantsAnswer(c));
    }
    @Test public void unknownVideoMessagesAreAnsweredUnlessTheStreamIsGarbage() throws Exception {
        for (int[] c : new int[][]{{200, 1}, {80, 1}, {0xffe, 1}, {201, 0}, {0, 0}, {0x1000, 0}, {0xfffe, 0}})
            assertEquals("" + c[0], c[1] == 1, MediaWire.read(new ByteArrayInputStream(MediaWire.encode(c[0], 7, new byte[3]))).wantsAnswer());
    }
    private static QrProfile morini(String wifi) throws Exception { return QrProfile.parse("http://admin.motomorini.com/app/download?" + wifi); }
    @Test public void motoMorinisCodeIsRead() throws Exception {
        QrProfile p = morini("Wifi=XCAPE-12ab#87654321#02:00:00:00:00:0A&MachineID=SECRET99&ProductID=7");
        assertEquals("XCAPE-12ab", p.ssid); assertEquals("87654321", p.password); assertEquals("02:00:00:00:00:0A", p.mac); assertEquals("WPA2", p.security); assertEquals("Moto Morini", p.model);
        p = morini("MachineID=1&wifi=X+Cape%20650#pass+word#02000000000a"); assertEquals("X+Cape 650", p.ssid); assertEquals("pass+word", p.password); assertEquals("02:00:00:00:00:0a", p.mac);
        p = morini("Wifi=XCAPE%2387654321%23"); assertEquals("XCAPE", p.ssid); assertEquals("87654321", p.password);
    }
    @Test public void aMorinisPartsMayBeOddButNotUnsafe() throws Exception {
        assertEquals("", morini("Wifi=XCAPE#87654321#unknown&MachineID=1").mac); assertEquals("87654321", morini("Wifi=XCAPE#87654321#unknown").password);
        assertEquals("87654321", morini("Wifi=XCAPE#87654321").password); assertEquals("8765#4321", morini("Wifi=XCAPE#8765#4321#02:00:00:00:00:0A").password); assertEquals("100%sure", morini("Wifi=XCAPE#100%sure#").password);
        for (String bad : new String[]{"Wifi=#87654321#", "Wifi=XCAPE#short#", "Wifi=XCAPE", "MachineID=1", "Wifi=X%0AY#87654321#", "Wifi=" + "%41".repeat(2600) + "#87654321#", "Wifi=XCAPE#" + "a".repeat(8000)})
            try { morini(bad); fail("accepted " + bad); } catch (Exception expected) {}
        try { QrProfile.parse("javascript:x?Wifi=XCAPE#87654321#"); fail("accepted another scheme"); } catch (Exception expected) {}
    }
    @Test public void carbitsCodeIsReadAsBefore() throws Exception {
        QrProfile p = QrProfile.parse("http://www.carbit.com.cn/downsdk/657/658/_sdk?modelid=37416&sn=peTz&action=9&ssid=CFMOTO-f46457&pwd=59a9cddc94&auth=wpa2-psk&mac=02:00:00:00:00:01&name=CFMOTO-f46457");
        assertEquals("CFMOTO-f46457", p.ssid); assertEquals("59a9cddc94", p.password); assertEquals("02:00:00:00:00:01", p.mac); assertEquals("37416", p.model); assertEquals("9", p.action);
    }
}
