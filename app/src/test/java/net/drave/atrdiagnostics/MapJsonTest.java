package net.drave.atrdiagnostics;
import org.junit.Test;import static org.junit.Assert.*;
import java.io.*;import java.nio.charset.StandardCharsets;
public class MapJsonTest {
    private static MapJson json(String s) { return new MapJson(new ByteArrayInputStream(s.getBytes(StandardCharsets.UTF_8))); }
    @Test public void numbersReadExactly() throws Exception {
        MapJson j = json("[ 121.048625 , -14.651055,0, 7,-0.5,1e3,1.25E-2,12345678901234567890,0.00000123,123.1234567890123456789]"); j.begin('[');
        for (double want : new double[]{121.048625, -14.651055, 0, 7, -0.5, 1000, 0.0125, 12345678901234567890.0, 0.00000123, 123.1234567890123456789}) { assertTrue(j.more()); assertEquals(want, j.number(), Math.abs(want) * 1e-15); }
        assertFalse(j.more());
        j = json("[121.05199,14.6503,-14.123456,14.999999]"); j.begin('['); for (int want : new int[]{12105199, 1465030, -1412346, 1500000}) { j.more(); assertEquals(want, j.degrees()); }
    }
    @Test public void stringsKeepEveryCharacter() throws Exception {
        MapJson j = json("[\"Osme\u00f1a \\\"Blvd\\\" \\\\ \\/ \\n\", \"\\u00d1 \\ud83c\\udfcd\", \"\"]"); j.begin('[');
        j.more(); assertEquals("Osme\u00f1a \"Blvd\" \\ / \n", j.string()); j.more(); assertEquals("\u00d1 \ud83c\udfcd", j.string()); j.more(); assertEquals("", j.string()); assertFalse(j.more());
    }
    @Test public void anythingCanBeSteppedOver() throws Exception {
        MapJson j = json("{\"a\":{\"x\":[1,{\"y\":\"]}\"}],\"z\":null},\"b\":-1.5,\"c\":\"t\\\"}\",\"d\":true,\"e\":[],\"kind\":\"primary\",\"kind\":\"primary\"}"); j.begin('{');
        StringBuilder keys = new StringBuilder(); for (int i = 0; i < 5; i++) { assertTrue(j.more()); keys.append(j.key()); j.skip(); } assertEquals("abcde", keys.toString());
        j.more(); j.key(); String first = j.word(); j.more(); j.key(); assertSame("a repeated word is the same string", first, j.word()); assertFalse(j.more());
    }
    @Test public void flagsComeInManyForms() throws Exception {
        MapJson j = json("[1,0,true,false,null,\"2\",\"yes\",\"\",-3]"); j.begin('['); for (int want : new int[]{1, 0, 1, 0, 0, 2, 1, 0, -3}) { j.more(); assertEquals(want, j.flag()); }
    }
    @Test public void bigFilesComeInPieces() throws Exception {
        StringBuilder s = new StringBuilder("["); for (int i = 0; i < 40000; i++) s.append(i == 0 ? "" : ", ").append("\"n").append(i).append("\""); MapJson j = json(s.append("]").toString()); j.begin('[');
        for (int i = 0; i < 40000; i++) { assertTrue(j.more()); assertEquals("n" + i, j.string()); } assertFalse(j.more());
    }
    @Test public void aFileCutShortIsAnError() {
        for (String s : new String[]{"", "[", "[1,", "{\"a\"", "{\"a\":\"b", "[\"\\u00", "{\"a\":}", "[x]"}) try { MapJson j = json(s); char open = s.startsWith("{") ? '{' : '['; j.begin(open); while (j.more()) { if (open == '{') j.key(); if (j.peek() == '"') j.string(); else j.number(); } fail(s); } catch (IOException expected) {}
    }
}
