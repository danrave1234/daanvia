package net.drave.atrdiagnostics;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.speech.tts.TextToSpeech;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.util.ArrayList;
import java.util.List;

import static net.drave.atrdiagnostics.Gabi.Role.*;

/**
 * Get ready to ride: everything Daanvia needs from Android and the rider, on one screen with a reason and a button each,
 * ticked off as it's done. Opens once by itself when something is missing (HomeActivity), and from Settings. It replaces
 * the questions that used to pop up one at a time on different screens.
 */
public final class SetupActivity extends Activity {
    /** One thing to have ready. */
    private static final class Item {
        final int icon; final String title, why, action; final boolean optional; final java.util.function.Predicate<Context> done; final java.util.function.Consumer<SetupActivity> fix;
        /** {@code action}: the word on the row's button. */
        Item(int icon, String title, String why, String action, boolean optional, java.util.function.Predicate<Context> done, java.util.function.Consumer<SetupActivity> fix) {
            this.icon = icon; this.title = title; this.why = why; this.action = action; this.optional = optional; this.done = done; this.fix = fix;
        }
    }
    private static boolean granted(Context c, String permission) { return c.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED; }
    static boolean bikeSaved(Context c) { return !c.getSharedPreferences("saved-bike", 0).getString("qr", "").isEmpty(); }

    /** What this rider needs. Nothing for a bike is ever required: Daanvia works on the phone alone (BikeUse). */
    private static List<Item> items(Context context) {
        List<Item> l = new ArrayList<>(); boolean bike = BikeUse.on(context), saved = bikeSaved(context);
        l.add(new Item(IconDrawable.LOC, "Precise location", "For turn-by-turn directions. Stays on this phone; only online search and fuel stops send a spot rounded to about 100 m", "Allow", false,
            Here::precise, a -> a.ask(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION})));
        if (Build.VERSION.SDK_INT >= 33) {
            if (bike) l.add(new Item(IconDrawable.TFT, "Nearby devices", saved ? "Lets Daanvia find your bike's Wi-Fi" : "Optional: lets Daanvia find your bike's Wi-Fi", "Allow", !saved,
                c -> granted(c, Manifest.permission.NEARBY_WIFI_DEVICES), a -> a.ask(new String[]{Manifest.permission.NEARBY_WIFI_DEVICES})));
            l.add(new Item(IconDrawable.INFO, "Notifications", "Your next turn on the lock screen during rides, with an Exit button", "Allow", false,
                c -> granted(c, Manifest.permission.POST_NOTIFICATIONS), a -> a.ask(new String[]{Manifest.permission.POST_NOTIFICATIONS})));
        }
        l.add(new Item(IconDrawable.PLAY, "Keep running during rides", BuildInfo.PLAY ? "In the list, find Daanvia and choose Don't optimize, so directions don't stop with the screen off" : "So Android doesn't stop directions with the screen off", "Allow", false,
            KeepAlive::allowed, KeepAlive::ask));
        if (KeepAlive.colorOs() != null)
            l.add(new Item(IconDrawable.TOOLS, KeepAlive.colorOs() + " battery settings", "Your phone has its own battery manager that can close Daanvia mid-ride", "Allow", false,
                KeepAlive::colorOsDone, a -> a.startActivity(new Intent(a, SettingsActivity.class).putExtra("show", "coloros"))));
        if (bike) l.add(new Item(IconDrawable.BIKE, "Your bike", "Scan the QR code on your bike's display once. You can do this later, next to your bike", "Set up", true,
            SetupActivity::bikeSaved, a -> a.startActivity(new Intent(a, SettingsActivity.class))));
        // VoiceOutput notes whether an offline English voice is installed each time it starts (checkVoice, below).
        l.add(new Item(IconDrawable.VOICE, "Directions without signal", "Optional: an offline English voice, so spoken directions keep going with no signal", "Turn on", true,
            c -> c.getSharedPreferences("ui", 0).getBoolean("offline_voice_ready", true), SetupActivity::installVoice));
        if (bike) l.add(new Item(IconDrawable.MIRROR, "Notifications on the bike", "Optional: calls and messages shown on the bike display", "Turn on", true,
            c -> RideNotifications.enabled(c) && RideNotifications.allowed(c), a -> {
                RideNotifications.setEnabled(a, true);
                if (!RideNotifications.allowed(a)) RideNotifications.explainThenOpen(a);
            }));
        return l;
    }
    /** How many of the needed (not optional) items are done, and how many there are. */
    static int[] progress(Context c) {
        int done = 0, all = 0;
        for (Item i : items(c)) if (!i.optional) { all++; if (i.done.test(c)) done++; }
        return new int[]{done, all};
    }
    /** Something needed is missing. */
    static boolean missing(Context c) { int[] p = progress(c); return p[0] < p[1]; }

    private Gabi.Kit k; private LinearLayout list; private TextView summary, whereNote;

    public void onCreate(Bundle state) {
        super.onCreate(state);
        NavSession s = NavSession.get(this);
        k = new Gabi.Kit(this, new Gabi.Themer(Gabi.resolve(this, s.lat, s.lon, s.fixAt > 0)));
        GabiPage page = new GabiPage(this, k, "Get ready to ride");
        // First, because it decides what else is needed: a rider without a bike display is never asked for bike things.
        LinearLayout where = GabiPage.card(k);
        where.addView(k.text("Where do you want directions?", 15, 700, INK));
        where.addView(k.segmented(new String[]{"Phone only", "Phone and bike"}, BikeUse.on(this) ? 1 : 0, i -> { BikeUse.set(this, i == 1); paint(); }));
        whereNote = k.text("", 13, 500, MUTED); where.addView(whereNote);
        page.content.addView(where);
        summary = k.text("", 14, 600, MUTED); page.content.addView(summary);
        LinearLayout card = GabiPage.card(k); list = k.column(4); card.addView(list); page.content.addView(card);
        page.content.addView(k.primary("Done", this::finish));
    }
    protected void onResume() { super.onResume(); paint(); checkVoice(); }
    protected void onDestroy() { if (voiceCheck != null) { voiceCheck.close(); voiceCheck = null; } super.onDestroy(); }

    /** Whether an offline English voice is installed now, for the row above; again on return from Android's voice screen. */
    private VoiceOutput voiceCheck;
    private void checkVoice() {
        if (voiceCheck != null) return;
        voiceCheck = new VoiceOutput(this, message -> { if (voiceCheck != null) { voiceCheck.close(); voiceCheck = null; } if (!isFinishing()) paint(); });
    }
    /** The voice engine's own "install voice data" screen, else Android's text-to-speech settings. */
    private static void installVoice(SetupActivity a) {
        try { a.startActivity(new Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA)); return; } catch (Exception ignored) {}
        try { a.startActivity(new Intent("com.android.settings.TTS_SETTINGS")); } catch (Exception ignored) {}
    }

    private void paint() {
        list.removeAllViews();
        whereNote.setText(BikeUse.on(this) ? "Directions also show on a bike display that connects by scanning a QR code." : "Directions show on this phone. You can add a bike display later in Settings.");
        int[] p = progress(this);
        summary.setText(p[0] == p[1] ? "All set. You're ready to ride." : p[0] + " of " + p[1] + " ready. Tap each one to allow it.");
        for (Item i : items(this)) {
            boolean done = i.done.test(this);
            LinearLayout row = k.row(12); row.setPadding(0, k.dp(10), 0, k.dp(10)); row.setMinimumHeight(k.dp(64));
            FrameLayout tile = new FrameLayout(this); k.fill(tile, 14, done ? OK_SOFT : ACCENT_SOFT);
            tile.addView(k.icon(done ? IconDrawable.CHECK : i.icon, 20, done ? OK : ACCENT), new FrameLayout.LayoutParams(k.dp(20), k.dp(20), Gravity.CENTER));
            row.addView(tile, new LinearLayout.LayoutParams(k.dp(44), k.dp(44)));
            LinearLayout text = k.column(2);
            text.addView(k.text(i.title, 15, 700, INK)); text.addView(k.text(i.why, 13, 500, MUTED));
            row.addView(text, new LinearLayout.LayoutParams(0, -2, 1));
            if (done) row.addView(k.text("Done", 13, 700, OK));
            else { TextView go = k.single(k.chip(i.action, ACCENT_SOFT, ACCENT)); row.addView(go); Gabi.press(row, () -> i.fix.accept(this)); }
            list.addView(row);
        }
    }

    /** A permission question; once Android stops asking (refused twice), its app settings page instead. */
    private void ask(String[] permissions) {
        String key = "setup_asked_" + permissions[0];
        boolean askedBefore = getSharedPreferences("ui", 0).getBoolean(key, false);
        if (askedBefore && !shouldShowRequestPermissionRationale(permissions[0])) {
            try { startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))); } catch (Exception ignored) {}
            return;
        }
        getSharedPreferences("ui", 0).edit().putBoolean(key, true).apply();
        requestPermissions(permissions, 1);
    }
    public void onRequestPermissionsResult(int code, String[] p, int[] r) { super.onRequestPermissionsResult(code, p, r); paint(); }
    public void finish() { super.finish(); overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out); }
}
