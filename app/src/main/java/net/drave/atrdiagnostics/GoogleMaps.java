package net.drave.atrdiagnostics;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Intent;
import android.net.Uri;
import android.os.SystemClock;

/**
 * The way to Google Maps and back. It knows new places (and new roads) before OpenStreetMap does. Without a paid key
 * Daanvia can't search it itself, so it hands the search to Google Maps and takes the place back: from Share › Daanvia
 * there, or from a link the rider copied, noticed when they come back.
 */
final class GoogleMaps {
    static final long WINDOW_MS = 15 * 60_000L;
    private final Activity a; private long openedAt, openedWall, lastClipAt; private String lastClip;
    GoogleMaps(Activity a) { this.a = a; }

    /** Open Google Maps, at the search for {@code query} when there is one. False when the phone has nothing to open it with. */
    boolean open(String query) {
        openedAt = SystemClock.elapsedRealtime(); openedWall = System.currentTimeMillis();
        String url = query.trim().isEmpty() ? "https://www.google.com/maps" : "https://www.google.com/maps/search/?api=1&query=" + Uri.encode(query.trim());
        try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); return true; }
        catch (Exception e) { openedAt = 0; return false; }
    }
    /** The rider went to Google Maps from here in the last 15 minutes. */
    boolean recent() { return openedAt > 0 && SystemClock.elapsedRealtime() - openedAt < WINDOW_MS; }
    /** The place came back (shared or copied): the hand-off is over. */
    void forget() { openedAt = 0; }
    /**
     * Back from Google Maps: a place link the rider copied there, or null. Only right after the handoff, so the
     * clipboard is left alone otherwise.
     */
    String copiedPlace() {
        String text = null;
        try { ClipboardManager cm = a.getSystemService(ClipboardManager.class);
            // The description says what's there and when, without reading it (reading shows Android's "pasted" notice):
            // only text copied after Google Maps was opened is looked at.
            ClipDescription d = cm == null ? null : cm.getPrimaryClipDescription();
            if (d == null || !d.hasMimeType("text/*") || d.getTimestamp() < openedWall) return null;
            // Each copy is read once, whatever it holds: not again at every return to this screen (each read shows the notice).
            if (d.getTimestamp() == lastClipAt) return null; lastClipAt = d.getTimestamp();
            ClipData clip = cm.getPrimaryClip();
            if (clip != null && clip.getItemCount() > 0 && clip.getItemAt(0).getText() != null) text = clip.getItemAt(0).getText().toString(); } catch (Exception ignored) {}
        if (text == null || text.equals(lastClip)) return null; lastClip = text;
        if (!SearchPanel.googleMapsLink(text) || ShareLinks.parse(text) == null) return null;
        openedAt = 0; return text;
    }
}
