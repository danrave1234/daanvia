package net.drave.atrdiagnostics;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * Reads the JSON files of a downloaded map one value at a time, straight from the file. A big area's files run to
 * hundreds of megabytes, too much to hold as text or as JSON objects, and Android's own streaming reader makes a String
 * of every number, which is most of what these files are. Leaves the stream open: a zip is read entry by entry.
 */
final class MapJson {
    private final InputStream in; private final byte[] b = new byte[1 << 16]; private int at, end;
    private byte[] text = new byte[256]; private int length;
    MapJson(InputStream in) { this.in = in; }

    private static IOException damaged() { return new IOException("The map file is damaged"); }
    private boolean fill() throws IOException { end = Math.max(0, in.read(b)); at = 0; return end > 0; }
    private int read() throws IOException { if (at == end && !fill()) throw damaged(); return b[at++]; }
    /** The next character that isn't a space, left unread. */
    int peek() throws IOException {
        for (;;) { if (at == end && !fill()) throw damaged(); if (b[at] > ' ' || b[at] < 0) return b[at]; at++; }
    }
    /** Steps into an array or object. */
    void begin(char bracket) throws IOException { if (peek() != bracket) throw damaged(); at++; }
    /** Whether the array or object stepped into has another item. Steps over the comma before it, or out over the closing bracket. */
    boolean more() throws IOException {
        int c = peek(); if (c == ',') { at++; return true; }
        if (c == ']' || c == '}') { at++; return false; }
        return true;
    }
    /** The next key of an object. */
    String key() throws IOException { String k = word(); if (peek() != ':') throw damaged(); at++; return k; }

    String string() throws IOException { take(); return new String(text, 0, length, StandardCharsets.UTF_8); }
    private final String[] words = new String[64];
    /** A string that comes up again and again (a key, a road's kind), without making a new one each time. */
    String word() throws IOException {
        take(); int h = length; for (int i = 0; i < length; i++) h = h * 31 + text[i];
        int slot = (h ^ h >>> 8) & 63; String w = words[slot];
        if (w != null && w.length() == length) { int i = 0; while (i < length && w.charAt(i) == text[i]) i++; if (i == length) return w; }
        return words[slot] = new String(text, 0, length, StandardCharsets.UTF_8);
    }
    private void put(int x) { if (length == text.length) text = Arrays.copyOf(text, length * 2); text[length++] = (byte)x; }
    /** Reads a string into {@link #text} as UTF-8. */
    private void take() throws IOException {
        begin('"'); length = 0;
        for (;;) {
            int c = read(); if (c == '"') return;
            if (c != '\\') { put(c); continue; }
            switch (c = read()) {
                case 'b': put('\b'); break; case 'f': put('\f'); break; case 'n': put('\n'); break; case 'r': put('\r'); break; case 't': put('\t'); break;
                case 'u': {
                    int u = hex4(); if (Character.isHighSurrogate((char)u) && read() == '\\' && read() == 'u') u = Character.toCodePoint((char)u, (char)hex4());
                    for (byte x : new String(Character.toChars(u)).getBytes(StandardCharsets.UTF_8)) put(x);
                    break;
                }
                default: put(c);
            }
        }
    }
    private int hex4() throws IOException { int u = 0; for (int i = 0; i < 4; i++) { int d = Character.digit(read(), 16); if (d < 0) throw damaged(); u = u << 4 | d; } return u; }

    private static final double[] TENS = {1, 1e1, 1e2, 1e3, 1e4, 1e5, 1e6, 1e7, 1e8, 1e9, 1e10, 1e11, 1e12, 1e13, 1e14, 1e15, 1e16, 1e17};
    private long digits; private int decimals;
    /** Reads a number into {@link #digits} ÷ 10^{@link #decimals}. */
    private void scan() throws IOException {
        int c = peek(), count = 0, exponent = 0; boolean minus = c == '-', point = false, any = false; if (minus) at++;
        digits = 0; decimals = 0;
        while (at < end || fill()) {
            c = b[at];
            if (c >= '0' && c <= '9') { any = true; if (count < 17) { digits = digits * 10 + c - '0'; if (digits > 0) count++; if (point) decimals++; } else if (!point) exponent++; }
            else if (c == '.' && !point) point = true;
            else if (c == 'e' || c == 'E') {
                at++; int sign = 1, e = 0; c = peek(); if (c == '-' || c == '+') { at++; sign = c == '-' ? -1 : 1; }
                while ((at < end || fill()) && b[at] >= '0' && b[at] <= '9') e = Math.min(999, e * 10 + b[at++] - '0');
                exponent += sign * e; break;
            } else break;
            at++;
        }
        if (!any) throw damaged();
        decimals -= exponent; if (minus) digits = -digits;
    }
    double number() throws IOException { scan(); return decimals >= 0 && decimals < TENS.length ? digits / TENS[decimals] : digits * Math.pow(10, -decimals); }
    /** A coordinate in hundred-thousandths of a degree (about 1 m), what the maps are drawn to. */
    int degrees() throws IOException { return (int)Math.round(number() * 100000); }
    /** A number, true or false, or a number written as a string: 0 for none of these. */
    int flag() throws IOException {
        int c = peek();
        if (c == '"') { String s = string(); try { return Integer.parseInt(s.trim()); } catch (NumberFormatException e) { return s.isEmpty() ? 0 : 1; } }
        if (c == '-' || c >= '0' && c <= '9') return (int)number();
        skip(); return c == 't' ? 1 : 0;
    }

    /** Steps over a value of any kind. */
    void skip() throws IOException {
        int c = peek();
        if (c == '"') { take(); return; }
        if (c != '{' && c != '[') { while ((at < end || fill()) && b[at] != ',' && b[at] != ']' && b[at] != '}' && b[at] > ' ') at++; return; }
        int depth = 0;
        do {
            c = peek(); if (c == '"') { take(); continue; }
            at++; if (c == '{' || c == '[') depth++; else if (c == '}' || c == ']') depth--;
        } while (depth > 0);
    }
}
