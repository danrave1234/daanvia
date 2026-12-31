package net.drave.atrdiagnostics;

import android.Manifest;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.*;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.nio.charset.StandardCharsets;

import static net.drave.atrdiagnostics.Gabi.Role.*;

/** Settings, in six short pages: the bike, what its display shows, the map, downloads, help and about. */
public final class SettingsActivity extends Activity implements DashboardLink.Host {
    public void askPermissions(String[] permissions, int requestCode) { requestPermissions(permissions, requestCode); }
    private NavSession s; private Gabi.Themer theme; private Gabi.Kit k; private DashboardLink link;
    /** The update row and the map list are rebuilt often (twice a second during a download): their rows get themes of their own, cleared each time. */
    private Gabi.Themer updateTheme, mapsTheme; private Gabi.Kit uk, mk;
    private static final int BIKE = 0, DISPLAY = 1, MAP = 2, DOWNLOADS = 3, HELP = 4, ABOUT = 5;
    private static final String[] NAMES = {"Bike", "Display", "Map", "Downloads", "Help", "About"};
    private GabiPage page; private final FrameLayout[] tabs = new FrameLayout[NAMES.length]; private LinearLayout[] pages; private int tab = -1;
    // bike
    private Gabi.Line bikeLine, scanLine, setupLine; private TextView bikeButton, scanButton; private LinearLayout bikeBox, permissionBanner; private View progress; private ValueAnimator progressAnim;
    private LinearLayout colorBox; private TextView colorDone;
    // display
    private TftPreview preview; private TextView fitNote, screenText, editButton, fitButton; private LinearLayout fitControls, displayButtons, shapeRow; private Gabi.Line pictureLine, appsLine;
    private boolean fitting; private float[] old; private String oldLayout;
    // downloads
    private LinearLayout mapList; private Gabi.Line storageLine, closuresLine; private AreaStore.Catalog catalog; private String confirmRemove;
    // Download progress arrives every 256 KB; the list (which measures each area on disk) is redrawn at most twice a second.
    private long mapsPaintedAt; private final java.util.HashMap<String, Long> sizes = new java.util.HashMap<>();
    private final AreaStore.Listener areaListener = st -> { long now = android.os.SystemClock.elapsedRealtime(); if (st.running && now - mapsPaintedAt < 500) return; mapsPaintedAt = now; if (!st.running) { sizes.clear(); loadAreas(); } paintMaps(); };
    /**
     * The installed areas, read (each one's region.json) off the main thread when the screen opens and after a download
     * ends or an area is removed; progress repaints reuse it.
     */
    private List<AreaStore.Area> areas = new ArrayList<>(); private boolean areasLoaded; private int areasAsked;
    // help and about
    private Gabi.Line logLine; private TextView licenseText; private LinearLayout updateBox; private final AppUpdate.Listener updateListener = st -> paintUpdate();
    private final BroadcastReceiver changes = new BroadcastReceiver() { public void onReceive(Context c, Intent i) { if (preview != null) preview.invalidate(); paint(); } };

    public void onCreate(Bundle state) {
        super.onCreate(state);
        s = NavSession.get(this); theme = new Gabi.Themer(Gabi.resolve(this, s.lat, s.lon, s.fixAt > 0)); k = new Gabi.Kit(this, theme);
        uk = new Gabi.Kit(this, updateTheme = theme.child()); mk = new Gabi.Kit(this, mapsTheme = theme.child());
        page = new GabiPage(this, k, "Settings"); page.pin(buildTabs());
        pages = new LinearLayout[]{bikePage(), displayPage(), mapPage(), downloadsPage(), helpPage(), aboutPage()};
        for (LinearLayout p : pages) page.content.addView(p);
        // Opened for one thing (the home screen's update notice, the ride's menu, a ride reminder): straight to its page.
        String show = getIntent().getStringExtra("show");
        open(state != null ? state.getInt("tab") : "display".equals(show) ? DISPLAY : "update".equals(show) ? ABOUT : BIKE);
        if (state == null && "coloros".equals(show) && colorBox != null) page.scroll.post(() -> page.scroll.smoothScrollTo(0, Math.max(0, colorBox.getTop() - k.dp(8))));

        link = DashboardLink.attach(this, this);
        if (getIntent().getBooleanExtra("navigation_connect", false) && link.profileReady()) link.sendNavigation();
        if (state == null && "scan".equals(show)) scanCamera();
        paint();
    }
    protected void onSaveInstanceState(Bundle b) { super.onSaveInstanceState(b); b.putInt("tab", tab); }

    // ---------------------------------------------------------------- the six pages
    private View buildTabs() {
        LinearLayout row = k.row(0); row.setPadding(0, k.dp(2), 0, k.dp(8));
        for (int i = 0; i < NAMES.length; i++) {
            int n = i; FrameLayout f = tabs[i] = new FrameLayout(this); TextView t = k.text(NAMES[i], 13.5f, 700, MUTED); t.setPadding(0, k.dp(10), 0, k.dp(8));
            f.addView(t, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER)); f.setPadding(k.dp(4), 0, k.dp(4), 0); f.setContentDescription(NAMES[i]);
            Gabi.press(f, () -> open(n)); row.addView(f, new LinearLayout.LayoutParams(-2, -2, 1));
        }
        theme.add(p -> paintTabs());
        // Side by side on every phone; only very large system text makes the row scroll.
        HorizontalScrollView bar = new HorizontalScrollView(this); bar.setHorizontalScrollBarEnabled(false); bar.setFillViewport(true); bar.addView(row, new FrameLayout.LayoutParams(-1, -2)); return bar;
    }
    private void open(int n) {
        if (n == tab) return;
        tab = n; for (int i = 0; i < pages.length; i++) pages[i].setVisibility(i == n ? View.VISIBLE : View.GONE);
        paintTabs(); page.scroll.scrollTo(0, 0); pages[n].setAlpha(0f); pages[n].animate().alpha(1f).setDuration(180).start();
    }
    private void paintTabs() {
        for (int i = 0; i < tabs.length; i++) {
            TextView t = (TextView)tabs[i].getChildAt(0); boolean on = i == tab; Gabi.Palette p = theme.palette; tabs[i].setSelected(on); t.setTextColor(on ? p.accent : p.muted);
            android.graphics.drawable.LayerDrawable line = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{Gabi.round(on ? p.accent : 0, k.dp(1))});
            line.setLayerHeight(0, k.dp(2)); line.setLayerGravity(0, Gravity.BOTTOM | Gravity.FILL_HORIZONTAL); t.setBackground(line);
        }
    }
    private LinearLayout column(View... cards) { LinearLayout c = k.column(12); for (View v : cards) c.addView(v); return c; }

    private LinearLayout bikePage() {
        LinearLayout use = GabiPage.lines(k);
        use.addView(toggleRow(IconDrawable.TFT, "Use a bike display", "Off, Daanvia is navigation on your phone only. It doesn't look for a bike, and the bike buttons and display settings are hidden. Your saved bike is kept for when you turn this on again.",
            "Off hides everything about the bike", BikeUse.on(this), this::useBike));

        permissionBanner = k.column(10); permissionBanner.setPadding(k.dp(14), k.dp(12), k.dp(14), k.dp(12)); k.fill(permissionBanner, 16, DANGER_SOFT); permissionBanner.setVisibility(View.GONE);
        permissionBanner.addView(k.text("Android needs Nearby devices and precise location for the Wi-Fi connection. Daanvia does not collect GPS positions for this.", 13, 550, INK));
        permissionBanner.addView(k.ghost("Open app settings", () -> startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())))));

        LinearLayout bike = GabiPage.lines(k);
        bikeButton = k.mini("", ACCENT, ON_ACCENT, this::onBike);
        bikeLine = k.line(IconDrawable.BIKE, "", null, "", null, bikeButton); k.hot(bikeLine);
        FrameLayout track = new FrameLayout(this); k.fill(track, 2, CHIP); progress = new View(this); k.fill(progress, 2, ACCENT); track.addView(progress, new FrameLayout.LayoutParams(k.dp(80), -1));
        progressAnim = ValueAnimator.ofFloat(-0.3f, 1.1f); progressAnim.setDuration(1200); progressAnim.setRepeatCount(ValueAnimator.INFINITE); progressAnim.setInterpolator(Gabi.EASE_IN_OUT);
        progressAnim.addUpdateListener(a -> progress.setTranslationX((float)a.getAnimatedValue() * track.getWidth()));
        bikeBox = k.column(0); bikeBox.addView(bikeLine.row); bikeBox.addView(track, new LinearLayout.LayoutParams(-1, k.dp(3))); bike.addView(bikeBox);
        scanButton = k.mini("Scan", CHIP, INK, this::scanCamera);
        scanLine = k.line(IconDrawable.QR, "Scan the QR code", k.info("Park first. Close Carbit Ride and keep the QR screen open on the bike display. Wi-Fi on, hotspot off. Photo reads the code from a picture you took of it."),
            "Park first, close Carbit Ride, keep Wi-Fi on", null, scanButton, k.mini("Photo", CHIP, INK, this::scanPhoto)); bike.addView(scanLine.row);
        // Everything Daanvia needs from Android, on one screen (SetupActivity).
        setupLine = k.line(IconDrawable.CHECK, "Get ready to ride", null, "", () -> startActivity(new Intent(this, SetupActivity.class)), k.opens()); bike.addView(setupLine.row);

        LinearLayout c = column(use, permissionBanner, bike);
        String brand = KeepAlive.colorOs();
        if (brand != null) {
            // OPPO, OnePlus and realme phones (ColorOS) close apps mid-ride even when Android allows them to run, so their
            // riders get the phone's own settings step by step, highlighted, until they say they've done it.
            colorBox = k.column(8); colorBox.setPadding(k.dp(14), k.dp(12), k.dp(14), k.dp(12)); k.fill(colorBox, 16, ACCENT_SOFT);
            colorBox.addView(k.text("On your " + brand + " phone", 15, 700, INK));
            colorBox.addView(k.text(brand + " phones have their own battery manager that can close Daanvia in the middle of a ride, even when Android allows it to keep running. The bike display then goes blank. To stop it:", 13, 500, INK_SOFT));
            colorBox.addView(k.text("1.  Tap Open battery settings below.\n2.  Open Battery usage (or Battery) and turn on Allow background activity, and Allow foreground activity if you see it.\n3.  Turn on Allow auto launch, if your phone shows it.\n4.  Open your recent apps and lock Daanvia: swipe down on its card, or tap ⋮ on it and choose Lock.", 13, 550, INK));
            colorBox.addView(k.primary("Open battery settings", this::openAppInfo));
            colorBox.addView(k.ghost("I've done this", () -> { getSharedPreferences("ui", 0).edit().putBoolean("coloros_done", true).apply(); paintColorOs(); }));
            colorDone = k.text("", 12.5f, 600, ACCENT); colorDone.setPadding(k.dp(14), k.dp(6), k.dp(14), k.dp(6)); Gabi.press(colorDone, () -> { getSharedPreferences("ui", 0).edit().putBoolean("coloros_done", false).apply(); paintColorOs(); });
            c.addView(colorBox); c.addView(colorDone); paintColorOs();
        }
        return c;
    }

    private LinearLayout displayPage() {
        LinearLayout screen = GabiPage.lines(k), top = k.column(0); screen.addView(top);
        preview = new TftPreview(this, s); LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(-1, -2); pl.topMargin = k.dp(10); pl.gravity = Gravity.CENTER_HORIZONTAL; top.addView(preview, pl);
        displayButtons = k.row(8); displayButtons.setPadding(0, k.dp(10), 0, 0);
        editButton = k.mini("Edit layout", CHIP, INK, this::editLayout); fitButton = k.mini("Fit to edges", CHIP, INK, this::beginFit);
        for (TextView b : new TextView[]{editButton, fitButton}) { b.setMinHeight(k.dp(38)); displayButtons.addView(b, new LinearLayout.LayoutParams(0, -2, 1)); }
        top.addView(displayButtons);
        fitNote = k.text("End the ride first, then change these while parked.", 12.5f, 600, ACCENT); fitNote.setGravity(Gravity.CENTER); fitNote.setPadding(0, k.dp(8), 0, 0); fitNote.setVisibility(View.GONE); top.addView(fitNote);
        fitControls = k.column(6); fitControls.setPadding(0, k.dp(10), 0, 0); fitControls.setVisibility(View.GONE); top.addView(fitControls);
        // What the bike reported about its screen when it last connected (see NavSession.screenReport).
        screenText = k.text("", 12, 500, MUTED); screenText.setGravity(Gravity.CENTER); LinearLayout about = k.named(screenText, k.info("This is what Daanvia sends to your bike’s screen. When you’re not riding, every part is filled in so you can see where it goes. During a ride it shows the real thing. It’s drawn here on the phone, so colors may look a little different on the bike."));
        about.setGravity(Gravity.CENTER); about.setPadding(0, k.dp(8), 0, k.dp(8)); top.addView(about);
        shapeRow = toggleRow(IconDrawable.TFT, "Match the bike's screen shape", "This bike's panel is a different shape from the video it asks for. On, Daanvia draws for the panel so nothing looks stretched. Turn it off if the display looks squeezed.",
            null, getSharedPreferences("ui", 0).getBoolean("matchshape", true), on -> { getSharedPreferences("ui", 0).edit().putBoolean("matchshape", on).apply(); s.signal(); repaintPreview(); });
        screen.addView(shapeRow);

        LinearLayout shows = GabiPage.lines(k);
        boolean simple = getSharedPreferences("ui", 0).getBoolean("directionsonly", false), wall = getSharedPreferences("ui", 0).getBoolean("wallpaper", false);
        shows.addView(choice("What the bike shows", "Directions only shows the next turn and your trip on a plain screen, without the moving map. The phone does about a third of the work, so it runs cooler and the battery lasts longer on long rides. Wallpaper shows your own picture instead of the map, with the turn and trip cards over it only during a ride.",
            new String[]{"Map", "Directions only", "Wallpaper"}, wall ? 2 : simple ? 1 : 0, i -> {
                if (i == 2 && !Wallpaper.exists(this)) { Wallpaper.choose(this, WALLPAPER); return; }
                showOnBike(i);
            }));
        pictureLine = k.line(IconDrawable.TFT, "Choose picture", null, "Set its size and place in Edit layout", () -> Wallpaper.choose(this, WALLPAPER), k.opens());
        pictureLine.row.setVisibility(wall ? View.VISIBLE : View.GONE); shows.addView(pictureLine.row);
        boolean notifying = RideNotifications.enabled(this) && RideNotifications.allowed(this);
        shows.addView(choice("Notifications on the bike", "While the bike display is connected, a card shows on it for a few seconds: who it’s from and the start of the message. Calls & social covers incoming calls, texts, Messenger, Facebook, Instagram, TikTok, WhatsApp, Viber, Telegram and other chat and social apps. Everything adds every other app, except silent ones, music and downloads. Needs Android’s Notification access. Nothing is saved or sent anywhere.",
            new String[]{"Off", "Calls & social", "Everything"}, !notifying ? 0 : RideNotifications.scope(this) == RideNotifications.EVERYTHING ? 2 : 1, i -> {
                RideNotifications.setEnabled(this, i != 0);
                if (i != 0) RideNotifications.setScope(this, i == 2 ? RideNotifications.EVERYTHING : RideNotifications.SOCIAL);
                preview.invalidate();  // its notification card shows only while notifications are on
                if (i != 0 && !RideNotifications.allowed(this)) RideNotifications.explainThenOpen(this);
            }));
        appsLine = k.line(IconDrawable.BAG, "Choose apps", null, "", () -> startActivity(new Intent(this, NotifyAppsActivity.class)), k.opens()); shows.addView(appsLine.row);
        shows.addView(toggleRow(IconDrawable.MOON, "Rest the phone while riding", "When the bike display is showing directions and you haven’t touched the phone for 15 seconds, the phone switches to a dark screen with just the next turn"
            + (KeepAlive.keepScreenOn() ? ", kept on but dim: your " + KeepAlive.colorOs() + " phone would close Daanvia soon after the screen went off." : " and may turn off, to save battery.")
            + " Tap it to bring the map back. On the ride screen, More › Rest phone screen does it right away.",
            null, getSharedPreferences("ui", 0).getBoolean("bikemode", true), on -> getSharedPreferences("ui", 0).edit().putBoolean("bikemode", on).apply()));
        return column(screen, shows);
    }

    private LinearLayout mapPage() {
        String[] keys = {Gabi.THEME_AUTO, Gabi.THEME_DAY, Gabi.THEME_NIGHT}; String cur = Gabi.themeSetting(this); int sel = 0; for (int i = 0; i < 3; i++) if (keys[i].equals(cur)) sel = i;
        LinearLayout look = GabiPage.lines(k);
        look.addView(choice("Theme", "Auto switches to the night map after sunset where you are riding, and back at sunrise.", new String[]{"Auto", "Day", "Night"}, sel,
            i -> { Gabi.setThemeSetting(this, keys[i]); theme.set(Gabi.resolve(this, s.lat, s.lon, s.fixAt > 0)); }));
        LinearLayout gps = GabiPage.lines(k); Runnable check = () -> startActivity(new Intent(this, SupportActivity.class));
        gps.addView(k.line(IconDrawable.LOC, "GPS check", null, "How accurate it is right now", check, k.mini("Check", CHIP, INK, check)).row);
        gps.addView(k.line(IconDrawable.COMPASS, "Recalibrate GPS", k.info("Recalibrate clears the satellite data your phone saved and downloads fresh data, so GPS locks on again from scratch. Use it when your location is stuck, far off, or slow to find you."),
            "When your location is stuck or far off", null, k.mini("Start", CHIP, INK, this::recalibrateGps)).row);
        return column(look, gps);
    }

    private LinearLayout downloadsPage() {
        LinearLayout maps = GabiPage.lines(k); mapList = k.lines(); mapList.setVisibility(View.GONE); maps.addView(mapList);
        Gabi.Line more = k.line(IconDrawable.DOWNLOAD, "Download another area", k.info("Downloaded areas live on your phone, so the map, search and directions work without signal. Download the places you ride. They update by themselves on Wi-Fi. Remove ones you no longer need to free up space."),
            "Frame where you ride on the map", () -> { startActivity(new Intent(this, HomeActivity.class).putExtra("select_area", true).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP)); finish(); }, k.opens());
        k.hot(more); maps.addView(more.row);
        LinearLayout space = GabiPage.lines(k);
        storageLine = k.line(IconDrawable.PHONE, "Space on this phone", k.info(() -> storageDetail + "Free up clears leftovers and what was saved from online maps and searches. Your downloaded areas stay."), "Measuring…", null, k.mini("Free up", CHIP, INK, this::freeUp));
        space.addView(storageLine.row);
        closuresLine = k.line(IconDrawable.INFO, "Road closures and roadworks", null, "", null); space.addView(closuresLine.row);
        return column(maps, space);
    }

    private LinearLayout helpPage() {
        LinearLayout help = GabiPage.lines(k);
        help.addView(k.line(IconDrawable.PLAY, "Practice ride", null, "Try the directions while parked, on the bike too",
            () -> { startActivity(new Intent(this, HomeActivity.class).putExtra("demo", true).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP)); finish(); }, k.opens()).row);
        help.addView(k.line(IconDrawable.TOOLS, "Support and test tools", null, "Connection, test pattern, mirroring, logs", () -> startActivity(new Intent(this, SupportActivity.class)), k.opens()).row);
        LinearLayout logs = GabiPage.lines(k);
        logs.addView(toggleRow(IconDrawable.SHARE, "Send diagnostics", (BuildInfo.PLAY ? "Daanvia sends" : "During the beta, Daanvia sends") + " its connection and ride log every few minutes, and a report if it crashes, so problems like a bike display that drops can be fixed. It never includes where you are or where you’re going, passwords or device addresses: only the log lines, the app version, the phone model, the Android version and a random id.",
            "To the developer", LogUpload.enabled(this), on -> { LogUpload.setEnabled(this, on); paintLog(); }));
        // Whether the log is actually getting through: rides of 14 Nov never reached the developer, and nothing showed it.
        logLine = k.line(IconDrawable.CLOCK, "", null, "", null, k.mini("Send now", CHIP, INK, () -> { logLine.title.setText("Sending…"); logLine.sub(null); LogUpload.sendNow(this, this::paintLog); })); logs.addView(logLine.row); paintLog();
        return column(help, logs);
    }
    /** "Last sent just now", and under it what is waiting or went wrong. */
    private void paintLog() { String[] p = LogUpload.status(this).split(" · ", 2); logLine.title.setText(p[0].equals("Off") ? "Nothing is sent" : p[0]); logLine.sub(p.length > 1 ? p[1] : null); }

    private LinearLayout aboutPage() {
        LinearLayout version = GabiPage.lines(k); updateBox = k.column(0); version.addView(updateBox);
        LinearLayout more = GabiPage.lines(k);
        more.addView(k.line(IconDrawable.SHARE, "Share navigation report", null, "Places and pairing details are left out",
            () -> startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, shareable(s.report())), "Share navigation report")), k.opens()).row);
        more.addView(k.line(IconDrawable.SHIELD, "Privacy policy", null, "What Daanvia sends and why", () -> openLink(Intent.ACTION_VIEW, PRIVACY), k.opens()).row);
        more.addView(k.line(IconDrawable.MAIL, "Contact the developer", null, CONTACT, () -> openLink(Intent.ACTION_SENDTO, "mailto:" + CONTACT + "?subject=" + Uri.encode("Daanvia " + BuildInfo.VERSION)), k.opens()).row);
        more.addView(k.line(IconDrawable.INFO, "Licenses and map data", null, "© OpenStreetMap contributors · ODbL", this::toggleLicenses, k.opens()).row);
        licenseText = k.text("", 11, 500, MUTED); licenseText.setTypeface(android.graphics.Typeface.MONOSPACE); licenseText.setPadding(0, k.dp(10), 0, k.dp(10)); licenseText.setVisibility(View.GONE); licenseText.setTextIsSelectable(true);
        more.addView(licenseText);
        return column(version, more);
    }

    private void useBike(boolean on) { BikeUse.set(this, on); if (!on) permissionBanner.setVisibility(View.GONE); paint(); }
    private static final int WALLPAPER = 32;
    /** What the bike display shows: 0 the map, 1 directions only, 2 the rider's picture. */
    private void showOnBike(int i) {
        getSharedPreferences("ui", 0).edit().putBoolean("directionsonly", i == 1).putBoolean("wallpaper", i == 2).apply();
        pictureLine.row.setVisibility(i == 2 ? View.VISIBLE : View.GONE); s.signal(); repaintPreview();
    }
    private void wallpaperChosen(int result, Intent data) {
        // Nothing chosen the first time: there is no picture to show, so the choice goes back to what it was.
        if (result != RESULT_OK || data == null || data.getData() == null) { if (!Wallpaper.exists(this)) recreate(); return; }
        Uri picture = data.getData();
        new Thread(() -> {
            boolean ok; try { Wallpaper.save(this, picture); ok = true; } catch (Exception e) { ok = false; }
            boolean saved = ok; runOnUiThread(() -> {
                if (isDestroyed()) return;
                if (saved) { showOnBike(2); return; }
                android.widget.Toast.makeText(this, "That picture couldn’t be opened. Try another one.", android.widget.Toast.LENGTH_LONG).show();
                if (!Wallpaper.exists(this)) recreate();
            });
        }, "wallpaper").start();
    }
    /** NavSession reads these settings at most twice a second, so the preview draws again once it has the new value. */
    private void repaintPreview() { preview.postDelayed(preview::invalidate, 600); }
    /** "All on" or "2 turned off" under Choose apps. */
    private void paintApps() { int off = RideNotifications.hidden(this).size(); appsLine.sub(off == 0 ? "All on · turn off an app or one kind" : off + " turned off · tap to change"); }
    /** An option that is simply on or off: its name, an (i) that explains it, and a switch. Tapping the row flips it too. */
    private LinearLayout toggleRow(int icon, String title, String explanation, String sub, boolean on, java.util.function.Consumer<Boolean> change) {
        FrameLayout sw = k.toggle(on, change); LinearLayout r = k.line(icon, title, k.info(explanation), sub, null, sw).row; r.setOnClickListener(v -> sw.performClick()); return r;
    }
    /** A name with an (i) that explains it, over its two or three options. */
    private LinearLayout choice(String title, String explanation, String[] options, int selected, java.util.function.IntConsumer pick) {
        LinearLayout c = k.column(0); c.setPadding(0, k.dp(4), 0, k.dp(11)); c.setClipChildren(false);
        LinearLayout name = k.named(k.text(title, 15, 600, INK), k.info(explanation)); name.setMinimumHeight(k.dp(36)); c.addView(name);
        c.addView(k.segmented(options, selected, true, pick)); return c;
    }
    /**
     * The bike's name for the rider. The QR's model field is often just a number (a QJ's is its channel, 37501), which
     * means nothing to them.
     */
    private String bikeName() { String m = link.model(); return m == null || m.trim().isEmpty() || m.trim().matches("[0-9]+") ? "Your bike" : m.trim(); }
    /** "3 of 5 ready" under Get ready to ride. */
    private void paintSetup() { int[] p = SetupActivity.progress(this); setupLine.sub(p[0] == p[1] ? "All set" : p[0] + " of " + p[1] + " ready · tap to finish"); }
    private void openAppInfo() { startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))); }
    private void paintColorOs() {
        if (colorBox == null) return; boolean done = KeepAlive.colorOsDone(this);
        colorBox.setVisibility(done ? View.GONE : View.VISIBLE); colorDone.setVisibility(done ? View.VISIBLE : View.GONE);
        colorDone.setText("Set up for " + KeepAlive.colorOs() + ". Show the steps again");
    }
    protected void onStart() {
        super.onStart(); closuresLine.sub(Closures.status(this)); AppUpdate.listen(updateListener); paintUpdate(); AreaStore.listen(areaListener); catalog = AreaStore.cached(this); paintMaps(); loadAreas(); refreshCatalog();
        androidx.core.content.ContextCompat.registerReceiver(this, changes, new IntentFilter(NavSession.EVENT), androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED); paint(); }
    protected void onStop() { AppUpdate.unlisten(updateListener); AreaStore.unlisten(areaListener); try { unregisterReceiver(changes); } catch (Exception ignored) {} super.onStop(); }
    protected void onDestroy() { if (fitting) cancelFit(); progressAnim.cancel(); link.detach(this); super.onDestroy(); }
    public void finish() { super.finish(); overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out); }

    /** Text for the share sheet, cut to what Android reliably passes between apps (as Support's report does). */
    private static String shareable(String report) { return report.length() <= 60000 ? report : report.substring(0, 60000) + "\n(cut short)"; }
    private void paintScreen() {
        if (s.panelW <= 0) { screenText.setText("Connect once to learn your screen’s size and speed"); shapeRow.setVisibility(View.GONE); return; }
        StringBuilder b = new StringBuilder("Bike screen ").append(s.panelW).append(" × ").append(s.panelH);
        if (s.videoW > 0 && (s.videoW != s.panelW || s.videoH != s.panelH)) b.append(" · video ").append(s.videoW).append(" × ").append(s.videoH);
        if (s.bikeFps > 0) b.append(" · ").append(s.bikeFps).append(" frames a second");
        if (!s.screenType.isEmpty()) b.append(" · ").append(s.screenType);
        screenText.setText(b);
        boolean differs = s.videoW > 0 && Math.abs((float)s.panelW / s.panelH - (float)s.videoW / s.videoH) > 0.03f;
        shapeRow.setVisibility(differs ? View.VISIBLE : View.GONE);
    }
    private void paint() {
        if (link == null) return;
        paintScreen(); paintSetup(); paintApps();
        boolean ready = link.profileReady(), live = StreamService.navigationActive, busy = link.searching(), use = BikeUse.on(this);
        tabs[DISPLAY].setVisibility(use ? View.VISIBLE : View.GONE); if (!use && tab == DISPLAY) open(BIKE);
        bikeBox.setVisibility(use ? View.VISIBLE : View.GONE); scanLine.row.setVisibility(use && !busy ? View.VISIBLE : View.GONE);
        bikeLine.title.setText(ready ? bikeName() : "No bike saved yet");
        bikeLine.sub(live ? "Connected. Daanvia is on the bike display" : ready || busy ? link.status() : "Scan the QR code on its display");
        ((View)progress.getParent()).setVisibility(busy ? View.VISIBLE : View.GONE);
        // The searching bar moves only while it shows; running all the time it redrew Settings every frame.
        if (busy) { if (!progressAnim.isStarted()) progressAnim.start(); } else progressAnim.cancel();
        bikeButton.setVisibility(ready || busy ? View.VISIBLE : View.GONE); bikeButton.setText(busy ? "Stop" : live ? "Show map" : "Connect");
        // With no bike saved, scanning is the one thing to do.
        Gabi.Palette p = theme.palette; scanButton.setTextColor(ready ? p.ink : p.onAccent); scanButton.setBackground(Gabi.ripple(p, Gabi.round(ready ? p.chip : p.accent, k.dp(17)), k.dp(17)));
        displayButtons.setVisibility(fitting ? View.GONE : View.VISIBLE); displayButtons.setAlpha(s.active ? 0.45f : 1f);
        fitNote.setVisibility(!fitting && s.active ? View.VISIBLE : View.GONE);
    }
    private void onBike() {
        if (link.searching()) { link.stop(); return; }
        if (StreamService.navigationActive) { finish(); return; }
        link.sendNavigation(); paint();
    }
    private void editLayout() { if (s.active) { Gabi.shake(displayButtons); return; } startActivity(new Intent(this, TftLayoutActivity.class)); }

    // ---- fit
    private void beginFit() {
        if (s.active) { Gabi.shake(displayButtons); return; }
        fitting = true; s.calibration = true; old = new float[]{s.insetLeft, s.insetTop, s.insetRight, s.insetBottom, s.textScale}; oldLayout = s.layout;
        fitControls.removeAllViews();
        fitControls.addView(k.text("The grid shows on the bike. Move each edge until all four corners are visible and the circle is round.", 12.5f, 500, MUTED));
        String[] layouts = {"Map focus", "Large turns"};
        fitControls.addView(k.segmented(layouts, "Large turns".equals(s.layout) ? 1 : 0, true, i -> { s.layout = layouts[i]; s.signal(); }));
        String[] names = {"Left edge", "Top edge", "Right edge", "Bike footer", "Text size"};
        for (int i = 0; i < 5; i++) {
            final int n = i;
            LinearLayout r = k.row(8);
            TextView name = k.text(names[i], 13, 600, INK_SOFT); r.addView(name, new LinearLayout.LayoutParams(k.dp(92), -2));
            SeekBar bar = k.slider(i == 4 ? 40 : 30, i == 4 ? Math.round((s.textScale - 1) * 100) : Math.round(old[i] * 100));
            r.addView(bar, new LinearLayout.LayoutParams(0, -2, 1));
            TextView val = k.num(value(i, bar.getProgress()), 12.5f, 650, MUTED); val.setGravity(Gravity.END); r.addView(val, new LinearLayout.LayoutParams(k.dp(44), -2));
            bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                public void onStartTrackingTouch(SeekBar b) {} public void onStopTrackingTouch(SeekBar b) {}
                public void onProgressChanged(SeekBar b, int v, boolean user) {
                    if (n == 0) s.insetLeft = v / 100f; else if (n == 1) s.insetTop = v / 100f; else if (n == 2) s.insetRight = v / 100f; else if (n == 3) s.insetBottom = v / 100f; else s.textScale = 1 + v / 100f;
                    val.setText(value(n, v)); s.signal();
                }
            });
            fitControls.addView(r);
        }
        LinearLayout btns = k.row(8);
        btns.addView(k.ghost("Reset", () -> { s.insetLeft = s.insetTop = s.insetRight = s.insetBottom = 0; s.textScale = 1; s.saveFit(); endFit(); }), new LinearLayout.LayoutParams(0, -2, 1));
        btns.addView(k.ghost("Cancel", this::cancelFit), new LinearLayout.LayoutParams(0, -2, 1));
        btns.addView(k.primary("Save", () -> { s.saveFit(); endFit(); }), new LinearLayout.LayoutParams(0, -2, 1.4f));
        fitControls.addView(btns);
        Gabi.show(fitControls, true, k.dp(12)); s.signal(); paint();
    }
    private static String value(int n, int v) { return n == 4 ? (100 + v) + "%" : v + "%"; }
    private void cancelFit() { s.insetLeft = old[0]; s.insetTop = old[1]; s.insetRight = old[2]; s.insetBottom = old[3]; s.textScale = old[4]; s.layout = oldLayout; endFit(); }
    private void endFit() { fitting = false; s.calibration = false; fitControls.setVisibility(View.GONE); s.signal(); paint(); }

    /** App version, with check, download progress and install. */
    private void paintUpdate() {
        if (updateBox == null) return;
        updateBox.removeAllViews(); updateTheme.clear();
        AppUpdate.State st = AppUpdate.state();
        String sub; String action = null; Runnable run = null;
        if (BuildInfo.PLAY) { sub = "Updates come from Google Play"; action = "Open"; run = () -> AppUpdate.openPlay(this); }
        else if (st == null) { sub = "Tap to check for updates"; action = "Check"; run = () -> AppUpdate.check(this, false); }
        else if (st.checking) sub = "Checking for updates…";
        else if (st.downloading) sub = "Downloading " + st.release.version + " · " + st.percent() + "%";
        else if (st.error != null) { sub = st.error; action = st.available() ? "Update" : "Check"; run = st.available() ? () -> AppUpdate.install(this) : () -> AppUpdate.check(this, false); }
        else if (st.available()) { sub = "Version " + st.release.version + " is available · " + st.release.sizeLabel(); action = st.ready ? "Install" : "Update"; run = () -> AppUpdate.install(this); }
        else { sub = "You have the latest version"; action = "Check"; run = () -> AppUpdate.check(this, false); }
        Gabi.Line l;
        if (action == null) l = uk.line(IconDrawable.DOWNLOAD, "Daanvia " + BuildInfo.VERSION, null, sub, null);
        else {
            TextView[] a = new TextView[1]; Runnable go = run; boolean news = st != null && st.available();
            a[0] = uk.mini(action, news ? ACCENT : CHIP, news ? ON_ACCENT : INK, () -> { if (s.active) { Gabi.shake(a[0]); return; } go.run(); });
            l = uk.line(IconDrawable.DOWNLOAD, "Daanvia " + BuildInfo.VERSION, null, sub, null, a[0]);
        }
        updateBox.addView(l.row);
        // Been through the phone's installer and still on this version: what may be in the way, and the other way to get it.
        if (st != null && st.blocked) {
            TextView help = uk.text(AppUpdate.BLOCKED_HELP, 12.5f, 500, MUTED); help.setPadding(0, 0, 0, uk.dp(10)); updateBox.addView(help);
            updateBox.addView(uk.ghost("Get it from the website", () -> AppUpdate.openWebsite(this)));
        }
    }
    private void loadAreas() {
        int ask = ++areasAsked; Context app = getApplicationContext();
        new Thread(() -> { List<AreaStore.Area> found = AreaStore.installed(app); runOnUiThread(() -> {
            if (isDestroyed() || ask != areasAsked) return; areas = found; areasLoaded = true; paintMaps(); }); }, "area-list").start();
    }
    /**
     * A newer map index, for the Update buttons: at most every 6 hours, like the home screen's own check (whose time it
     * reads but doesn't set, so the home screen still starts the update). Otherwise the index saved on the phone is used.
     */
    private void refreshCatalog() {
        SharedPreferences p = getSharedPreferences("areas", 0); long now = System.currentTimeMillis();
        if (now - Math.max(p.getLong("update_checked", 0), p.getLong("settings_checked", 0)) < 6 * 3600_000L) return;
        Context app = getApplicationContext(); java.lang.ref.WeakReference<SettingsActivity> screen = new java.lang.ref.WeakReference<>(this);
        new Thread(() -> {
            AreaStore.Catalog fresh; try { fresh = AreaStore.fetch(app); } catch (Exception e) { return; }
            p.edit().putLong("settings_checked", System.currentTimeMillis()).apply();
            SettingsActivity a = screen.get(); if (a != null) a.runOnUiThread(() -> { if (a.isDestroyed()) return; a.catalog = fresh; a.paintMaps(); });
        }, "daanvia-map-index").start();
    }
    /** Downloaded areas with size, km and update/remove, plus the download in progress. */
    private void paintMaps() {
        if (mapList == null) return;
        mapList.removeAllViews(); mapsTheme.clear();
        AreaStore.State st = AreaStore.state();
        if (st != null && st.running) {
            mapList.addView(mk.line(IconDrawable.DOWNLOAD, (st.automatic ? "Updating " : "Downloading ") + st.name, null, st.progressLabel(), null, mk.mini("Cancel", CHIP, INK, AreaStore::cancel)).row);
        }
        List<AreaStore.Area> list = areas; boolean busy = st != null && st.running;
        for (AreaStore.Area a : list) {
            boolean update = a.outdated(catalog), confirming = a.id.equals(confirmRemove);
            Long bytes = sizes.get(a.dir.getPath()); if (bytes == null) measureSizes(list);
            String sub = a.kmLabel() + (bytes == null ? "" : " · " + Math.max(1, Math.round(bytes / 1048576.0)) + " MB") + (update ? " · updates on Wi-Fi" : "");
            ArrayList<View> end = new ArrayList<>(); if (update) end.add(mk.mini("Update", CHIP, INK, () -> updateArea(a)));
            // No Remove while a download runs: it may be this very area's update, swapping its folder.
            if (!busy) {
                TextView[] del = new TextView[1]; del[0] = mk.mini(confirming ? "Remove?" : "Remove", null, confirming ? DANGER : MUTED, () -> {
                    AreaStore.State now = AreaStore.state();
                    if (s.active || (now != null && now.running)) { Gabi.shake(del[0]); return; }
                    if (!confirming) { confirmRemove = a.id; paintMaps(); return; }
                    confirmRemove = null; AreaStore.remove(this, a); sizes.clear();
                    List<AreaStore.Area> left = new ArrayList<>(areas); left.remove(a); areas = left; paintMaps();
                });
                end.add(del[0]);
            }
            mapList.addView(mk.line(IconDrawable.MAP, a.name, null, sub, null, end.toArray(new View[0])).row);
        }
        if (st == null || !st.running) paintStorage();
        if (areasLoaded && list.isEmpty() && !busy) mapList.addView(mk.line(IconDrawable.MAP, "No areas downloaded yet", null, "Download the area you ride in", null).row);
        mapList.setVisibility(mapList.getChildCount() > 0 ? View.VISIBLE : View.GONE);
    }
    /** An area's size means walking thousands of tile files: done off the main thread, then the list is painted again. */
    private boolean measuring;
    private void measureSizes(List<AreaStore.Area> areas) {
        if (measuring) return; measuring = true;
        new Thread(() -> {
            java.util.HashMap<String, Long> found = new java.util.HashMap<>(); for (AreaStore.Area a : areas) found.put(a.dir.getPath(), a.diskBytes());
            runOnUiThread(() -> { measuring = false; if (isDestroyed()) return; sizes.putAll(found); paintMaps(); });
        }, "area-sizes").start();
    }
    /** Measuring walks every tile file: once per visit (and after a change), not at each repaint of the map list. */
    private boolean measuringStorage; private long storageAt; private String storageDetail = "";
    private void paintStorage() {
        long now = android.os.SystemClock.elapsedRealtime();
        if (measuringStorage || now - storageAt < 30000) return; measuringStorage = true; storageAt = now;
        new Thread(() -> { long[] u = Housekeeping.usage(this); runOnUiThread(() -> { measuringStorage = false; if (isDestroyed()) return;
            storageLine.title.setText(mb(u[0] + u[1] + u[2]) + " on this phone"); storageLine.sub(mb(u[0]) + " is downloaded areas");
            storageDetail = mb(u[0]) + " of downloaded areas" + (u[2] >= 1048576 ? ", " + mb(u[2]) + " saved from online maps and searches" : "") + (u[1] >= 1048576 ? ", " + mb(u[1]) + " for everything else" : "") + ". "; }); }).start();
    }
    private static String mb(long b) { return Math.max(0, Math.round(b / 1048576.0)) + " MB"; }
    private void recalibrateGps() {
        if (s.active) { android.widget.Toast.makeText(this, "End the ride first. Recalibrating restarts GPS from scratch.", android.widget.Toast.LENGTH_LONG).show(); return; }
        if (!Here.allowed(this)) { android.widget.Toast.makeText(this, "Allow location for Daanvia first.", android.widget.Toast.LENGTH_LONG).show(); return; }
        boolean ok = Here.recalibrate(this); s.fixAt = 0; s.accuracy = 999; s.signal();
        android.widget.Toast.makeText(this, ok ? "GPS reset. Go outside; it can take a minute to lock." : "Fresh GPS data requested. Go outside to lock.", android.widget.Toast.LENGTH_LONG).show();
    }
    private void freeUp() {
        AreaStore.State st = AreaStore.state();
        if (s.active || (st != null && st.running)) { storageLine.sub("Finish the ride or download first"); return; }
        storageLine.sub("Cleaning up…");
        new Thread(() -> {
            long freed = Housekeeping.run(this, true) + Housekeeping.savedOnline(this) - new java.io.File(getFilesDir(), "places-cache.json").length();
            runOnUiThread(() -> {
                // The saved online map is rebuilt as the rider looks around with signal; downloaded areas stay.
                org.maplibre.android.MapLibre.getInstance(this);
                org.maplibre.android.offline.OfflineManager.getInstance(this).clearAmbientCache(new org.maplibre.android.offline.OfflineManager.FileSourceCallback() {
                    public void onSuccess() { done(); } public void onError(String message) { done(); }
                    private void done() { storageAt = 0; paintStorage(); android.widget.Toast.makeText(SettingsActivity.this, freed < 1048576 ? "Already tidy" : "Freed " + mb(freed), android.widget.Toast.LENGTH_SHORT).show(); }
                });
            });
        }).start();
    }
    private void updateArea(AreaStore.Area a) {
        // The update replaces the files the ride is navigating with.
        if (s.active) { android.widget.Toast.makeText(this, "End the ride first, then update the map.", android.widget.Toast.LENGTH_LONG).show(); return; }
        if (!AreaStore.update(this, catalog, a)) android.widget.Toast.makeText(this, "This area's map has changed. Remove it and download it again.", android.widget.Toast.LENGTH_LONG).show();
    }
    /** The privacy page given to Google Play, and the public support address on the store listing. */
    static final String PRIVACY = "https://daanvia-app.vercel.app/privacy", CONTACT = "danravekeh123@gmail.com";
    private void openLink(String action, String uri) {
        try { startActivity(new Intent(action, Uri.parse(uri))); }
        catch (ActivityNotFoundException e) { Toast.makeText(this, uri.startsWith("mailto:") ? "No email app on this phone. Write to " + CONTACT : "No browser on this phone. The page is " + PRIVACY, Toast.LENGTH_LONG).show(); }
    }
    private void toggleLicenses() {
        if (licenseText.getVisibility() == View.VISIBLE) { licenseText.setVisibility(View.GONE); return; }
        StringBuilder b = new StringBuilder("Map data © OpenStreetMap contributors, ODbL 1.0. https://www.openstreetmap.org/copyright\n\n");
        try { for (String f : getAssets().list("licenses")) { b.append("── ").append(f).append(" ──\n"); try (InputStream in = getAssets().open("licenses/" + f)) { ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] buf = new byte[8192]; int n; while ((n = in.read(buf)) > 0) o.write(buf, 0, n); b.append(o.toString(StandardCharsets.UTF_8.name())).append("\n\n"); } } }
        catch (IOException ignored) {}
        licenseText.setText(b); Gabi.show(licenseText, true, k.dp(8));
    }

    // ---- QR
    private void scanCamera() {
        link.resetForScan();
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) requestPermissions(new String[]{Manifest.permission.CAMERA}, 20);
        else startActivityForResult(new Intent(this, ScanActivity.class), 30);
    }
    private void scanPhoto() {
        link.resetForScan();
        startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE), 31);
    }
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == WALLPAPER) { wallpaperChosen(result, data); return; }
        if (result != RESULT_OK || data == null) return;
        if (request == 30) link.acceptQr(data.getStringExtra("qr"));
        if (request == 31 && data.getData() != null) link.decodePhoto(data.getData());
    }
    public void onRequestPermissionsResult(int r, String[] p, int[] results) {
        super.onRequestPermissionsResult(r, p, results);
        if (r == 20) { if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) scanCamera(); else link.note("Camera access denied. You can choose a QR photo instead."); }
        if (r == DashboardLink.PERMISSIONS) { permissionBanner.setVisibility(View.GONE); link.onPermissionsResult(); }
    }

    // ---- DashboardLink.Host
    public void onStatus(String status) { paint(); }
    public void onLog() {}
    public void onChanged() { paint(); }
    public void onPermissionsMissing() { Gabi.show(permissionBanner, true, k.dp(8)); }
    public void onNavigationStarted() { startActivity(new Intent(this, HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP)); }
}
