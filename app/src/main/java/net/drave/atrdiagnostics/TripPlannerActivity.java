package net.drave.atrdiagnostics;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.json.JSONException;
import org.json.JSONObject;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import static net.drave.atrdiagnostics.Gabi.Role.*;

/**
 * Planning a trip with stops, kept out of the map's screen: the whole trip's time, distance and arrival on top, then each
 * stop with when the rider gets there, then the ways to add one. Everything is worked out again at each change, on the
 * maps on the phone. Android's document picker owns GPX access.
 */
public final class TripPlannerActivity extends Activity {
    /** The planner is open, so a place shared from Google Maps is a stop for this trip (see ShareActivity). Main thread. */
    static boolean open;
    private static final String AWAY = "planner_google";
    /** The planner is open, or was when the rider left it for Google Maps and Android closed Daanvia meanwhile. */
    static boolean waiting(Activity a) { return open || System.currentTimeMillis() - a.getSharedPreferences("ui", 0).getLong(AWAY, 0) < GoogleMaps.WINDOW_MS; }

    private static final int IMPORT = 91, EXPORT = 92;
    private Gabi.Kit k; private NavSession s; private GabiPage page; private Here here; private GoogleMaps google;
    private final ArrayList<TripStop> stops = new ArrayList<>();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private LinearLayout overview, stopsCard, dock, found; private EditText title; private TextView total, meta, problem, getMap, empty, notice; private TripStopList list;
    private final ArrayList<View> nearTiles = new ArrayList<>(); private String near;
    /** Stops changed since the trip was opened or saved; Back warns once before leaving them. */
    private boolean dirty; private long backWarnedAt;
    /** Counts the changes to the stops, so an answer for how they were before is dropped. */
    private int revision; private RoutePlan plan; private boolean working;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        s = NavSession.get(this); k = new Gabi.Kit(this, new Gabi.Themer(Gabi.resolve(this, s.lat, s.lon, s.fixAt > 0))); here = new Here(this, s); google = new GoogleMaps(this);
        page = new GabiPage(this, k, "Plan a trip"); page.back = this::leave;
        page.action(k.circle(IconDrawable.MORE, 44, CHIP, INK, this::more));
        buildOverview(); buildStops(); buildWays(); buildDock();
        try {
            String raw = state != null ? state.getString("stops") : getIntent().getStringExtra("stops"), name = state != null ? state.getString("title") : getIntent().getStringExtra("title");
            if (raw != null) stops.addAll(TripStop.parse(raw));
            if (name != null && !name.equals(autoName())) title.setText(name);
            dirty = state != null ? state.getBoolean("dirty") : getIntent().getBooleanExtra("added", false);
        } catch (JSONException | IllegalArgumentException e) { notice(e.getMessage()); }
        open = true; changed(dirty);
        if (state == null && getIntent().hasExtra(ShareActivity.SHARED)) addShared(getIntent().getStringExtra(ShareActivity.SHARED));
    }

    // ---------------------------------------------------------------- the page
    private void buildOverview() {
        overview = GabiPage.card(k); overview.setPadding(k.dp(16), k.dp(8), k.dp(10), k.dp(14)); overview.setDividerDrawable(null);
        // The trip's own name once the rider types one; until then it is named after where it goes.
        title = new EditText(this); title.setBackground(null); title.setSingleLine(); title.setTextSize(15); title.setTypeface(Gabi.font(this, 650)); title.setPadding(0, 0, 0, 0); title.setMinHeight(k.dp(40));
        title.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES); title.setImeOptions(EditorInfo.IME_ACTION_DONE); title.setCompoundDrawablePadding(k.dp(7)); title.setContentDescription("Trip name");
        k.t.add(p -> { title.setTextColor(p.inkSoft); title.setHintTextColor(p.inkSoft); IconDrawable pen = new IconDrawable(IconDrawable.PEN, p.muted); pen.setBounds(0, 0, k.dp(15), k.dp(15)); title.setCompoundDrawablesRelative(null, null, pen, null); });
        title.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence x, int b, int c, int d) {} public void onTextChanged(CharSequence x, int b, int c, int d) {}
            public void afterTextChanged(Editable e) { nameHint(); if (title.hasFocus() && !stops.isEmpty()) { dirty = true; syncBack(); } }
        });
        title.setOnEditorActionListener((v, act, e) -> { hideKeyboard(); return true; });
        overview.addView(title, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout row = k.row(10); total = k.single(k.num("—", 38, 800, INK)); total.setLetterSpacing(-0.03f); row.addView(total, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(k.info("Your stops in order, starting where you are now. Times are offline estimates for a scooter: they don’t know today’s traffic, and they don’t count how long you stay at a stop.")); overview.addView(row);
        meta = k.num("", 14, 600, MUTED); overview.addView(meta);
        problem = k.text("", 14, 550, INK_SOFT); problem.setPadding(0, k.dp(6), k.dp(6), 0); overview.addView(problem);
        getMap = k.mini("Download the map", ACCENT_SOFT, ACCENT, () -> startActivity(new Intent(this, HomeActivity.class).putExtra("select_area", true).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP)));
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(-2, -2); gp.topMargin = k.dp(10); overview.addView(getMap, gp);
        page.content.addView(overview);
        empty = k.text("Add your stops in the order you’ll ride them. Daanvia shows the whole trip’s time and distance, and when you’ll reach each stop.", 15, 500, INK_SOFT); empty.setPadding(k.dp(4), 0, k.dp(4), k.dp(4)); page.content.addView(empty);
    }
    private void buildStops() {
        list = new TripStopList(k, page.scroll, new TripStopList.Host() {
            public void move(int from, int to) { stops.add(to, stops.remove(from)); changed(true); }
            public void remove(int at) { TripStop gone = stops.remove(at); changed(true); notice("Removed " + gone.name, "Undo", () -> { stops.add(Math.min(at, stops.size()), gone); changed(true); }); }
        });
        stopsCard = GabiPage.card(k); stopsCard.setPadding(0, 0, 0, 0); stopsCard.setClipChildren(false); stopsCard.addView(list, new LinearLayout.LayoutParams(-1, -2)); page.content.addView(stopsCard); page.content.setClipChildren(false);
    }
    private void buildWays() {
        LinearLayout card = GabiPage.card(k); card.setPadding(k.dp(14), k.dp(13), k.dp(14), k.dp(14)); card.addView(k.text("Add a stop", 15, 700, INK));
        LinearLayout ways = k.row(7); ways.setGravity(Gravity.FILL_VERTICAL);
        ways.addView(way(IconDrawable.SEARCH, "Search", this::searchOnMap), new LinearLayout.LayoutParams(0, -1, 1));
        ways.addView(way(IconDrawable.SHARE, "Google Maps", this::openGoogle), new LinearLayout.LayoutParams(0, -1, 1));
        for (String kind : new String[]{"fuel", "rest"}) {
            View tile = way("fuel".equals(kind) ? IconDrawable.FUEL : IconDrawable.FOOD, "fuel".equals(kind) ? "Fuel" : "Food, rest", () -> nearby(kind)); tile.setTag(kind); nearTiles.add(tile);
            ways.addView(tile, new LinearLayout.LayoutParams(0, -1, 1));
        }
        card.addView(ways); found = k.column(0); found.setVisibility(View.GONE); card.addView(found); page.content.addView(card);
        k.t.add(p -> paintWays());
    }
    private View way(int icon, String label, Runnable action) {
        LinearLayout t = k.column(5); t.setGravity(Gravity.CENTER); t.setMinimumHeight(k.dp(66)); t.setPadding(k.dp(2), k.dp(8), k.dp(2), k.dp(8)); k.fill(t, 15, CHIP);
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(k.dp(20), k.dp(20)); ip.gravity = Gravity.CENTER_HORIZONTAL; t.addView(k.icon(icon, 20, ACCENT), ip);
        TextView name = k.text(label, 12.5f, 650, INK_SOFT); name.setGravity(Gravity.CENTER); t.addView(name, new LinearLayout.LayoutParams(-1, -2));
        t.setContentDescription("Add a stop: " + label); Gabi.press(t, action); return t;
    }
    /** The list of places open under the tiles belongs to this tile. */
    private void paintWays() { for (View t : nearTiles) { boolean on = t.getTag().equals(near); t.setSelected(on); t.setBackground(Gabi.round(on ? k.t.palette.accentSoft : k.t.palette.chip, k.dp(15), k.t.palette.accent, on ? k.dp(2) : 0)); } }
    private void buildDock() {
        dock = k.row(0); k.fill(dock, 28, ACCENT); dock.setClipToOutline(true);
        TextView show = k.primary("Show on map", this::showOnMap), save = k.primary("Save trip", this::save); save.setTextSize(15);
        View divider = new View(this); divider.setAlpha(.25f);
        k.t.add(p -> { show.setBackground(Gabi.ripple(p, null, 0)); save.setBackground(Gabi.ripple(p, null, 0)); divider.setBackgroundColor(p.onAccent); });
        dock.addView(show, new LinearLayout.LayoutParams(0, -2, 1.6f)); dock.addView(divider, new LinearLayout.LayoutParams(k.dp(1), k.dp(24))); dock.addView(save, new LinearLayout.LayoutParams(0, -2, 1));
        notice = k.text("", 13.5f, 600, INK); notice.setPadding(k.dp(16), k.dp(12), k.dp(16), k.dp(12)); notice.setVisibility(View.GONE); k.glass(notice, 18);
        k.t.add(p -> notice.setBackground(Gabi.round(p.night ? 0xFF1E2935 : 0xFFFFFFFF, k.dp(18), p.stroke, k.dp(1))));
        page.dock(dock, notice);
    }

    // ---------------------------------------------------------------- the trip
    private String autoName() { return stops.isEmpty() ? "My ride" : "Trip to " + stops.get(stops.size() - 1).name; }
    /** The name it goes by until the rider types one. None beside a typed name: it would keep the field as wide as itself. */
    private void nameHint() { title.setHint(title.length() > 0 ? null : autoName()); }
    private String tripName() { String typed = title.getText().toString().trim(); return typed.isEmpty() ? autoName() : typed; }
    /** The stops are different now: draw them, and work the trip out again. {@code edited} by the rider, so worth a warning before leaving. */
    private void changed(boolean edited) {
        dirty = edited; revision++; plan = null; nameHint();
        list.show(stops); closeNearby(); syncBack();
        boolean any = !stops.isEmpty(); overview.setVisibility(any ? View.VISIBLE : View.GONE); stopsCard.setVisibility(any ? View.VISIBLE : View.GONE); empty.setVisibility(any ? View.GONE : View.VISIBLE); dock.setAlpha(any ? 1f : 0.45f);
        work();
    }
    /** Where the trip starts: the rider's fix, else the phone's last known spot; null when neither is known. */
    private double[] start() {
        if (s.fixAt > 0) return new double[]{s.lat, s.lon};
        android.location.Location last = Here.allowed(this) ? LocationFeed.lastKnown(this) : null;
        return last == null ? null : new double[]{last.getLatitude(), last.getLongitude()};
    }
    private void work() {
        main.removeCallbacks(tick); double[] at = start(); int token = revision;
        working = !stops.isEmpty() && at != null; problem.setText(""); getMap.setVisibility(View.GONE);
        if (working) s.preview(new ArrayList<>(stops), at[0], at[1], () -> token == revision, trip -> main.post(() -> {
            if (token != revision || isDestroyed()) return;
            working = false; plan = trip.plan; list.times(plan, NavSession.OFFLINE_TIME_ALLOWANCE);
            problem.setText(trip.problem == null ? "" : trip.problem); getMap.setVisibility(trip.missingMap ? View.VISIBLE : View.GONE); paintOverview();
        }));
        else if (!stops.isEmpty()) problem.setText(Here.allowed(this) ? "Finding where you are…" : "Allow location for Daanvia to see times and distances.");
        paintOverview(); main.postDelayed(tick, 3000);
    }
    private void paintOverview() {
        // The last result stays, faded, while the next one is worked out: the numbers change once, not to a dash and back.
        total.setAlpha(working ? 0.4f : 1f); String count = stops.size() == 1 ? "1 stop" : stops.size() + " stops";
        if (plan != null) { double seconds = plan.seconds * NavSession.OFFLINE_TIME_ALLOWANCE; total.setText(Gabi.minutes(seconds)); meta.setText(Gabi.distance(plan.meters) + " · " + count + " · arrive " + Gabi.clock(seconds) + (plan.ferry ? " · ferry" : "")); }
        else { if (!working) total.setText("—"); meta.setText(working ? "Working out the trip…" : count); }
        problem.setVisibility(problem.length() == 0 ? View.GONE : View.VISIBLE);
    }
    /** Arrival times move on with the clock; and a trip that waited for the rider's location starts once it's known. */
    private final Runnable tick = new Runnable() { public void run() {
        if (plan != null) { paintOverview(); list.times(plan, NavSession.OFFLINE_TIME_ALLOWANCE); main.postDelayed(this, 30_000); }
        else if (!working && !stops.isEmpty() && start() != null && problem.getText().toString().startsWith("Finding")) work();
        else main.postDelayed(this, 3000);
    } };
    private boolean room(int more) { if (stops.size() + more <= TripStop.MAX) return true; notice("A trip can have up to " + TripStop.MAX + " stops"); return false; }

    // ---------------------------------------------------------------- adding a stop
    private Intent home() { return new Intent(this, HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP); }
    /** Search for the stop on the map, with its pins, saved places and distances, like the map's own search. The stops go along and come back. */
    private void searchOnMap() {
        if (!room(1)) return;
        try { Intent i = home().putExtra("pick_stop", TripStop.json(stops).toString()).putExtra("trip_name", title.getText().toString().trim()); dirty = false; startActivity(i); finish(); }
        catch (JSONException e) { notice(e.getMessage()); }
    }
    private void openGoogle() {
        if (!room(1)) return;
        SharedPreferences ui = getSharedPreferences("ui", 0); ui.edit().putLong(AWAY, System.currentTimeMillis()).apply();
        if (!google.open("")) { ui.edit().remove(AWAY).apply(); notice("Google Maps isn’t available on this phone"); }
    }
    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused); if (!focused || !google.recent()) return;
        String copied = google.copiedPlace(); if (copied != null) notice("Add the place you copied from Google Maps?", "Add", () -> addShared(copied));
    }
    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); String text = i.getStringExtra(ShareActivity.SHARED); if (text != null) addShared(text); }
    /** A place or directions shared from Google Maps while planning: their stops join this trip. */
    private void addShared(String text) {
        google.forget(); ShareLinks.Place shared = ShareLinks.parse(text);
        if (shared == null) { notice("That share has no place in it. In Google Maps, open the place and tap Share."); return; }
        if (!shared.located()) notice("Opening the shared place…");
        io.execute(() -> {
            ShareLinks.Place found = shared;
            if (!shared.located()) try { found = ShareLinks.resolve(shared); } catch (IOException noSignal) { /* stays unresolved */ }
            ShareLinks.Place p = found; main.post(() -> {
                if (isDestroyed()) return;
                if (!p.located()) { notice("Couldn’t get the exact spot from Google Maps. Try again with signal, or use Search."); return; }
                List<TripStop> more = !p.stops.isEmpty() ? p.stops : Collections.singletonList(new TripStop(p.name.equals(ShareLinks.UNNAMED) ? "Place from Google Maps" : p.name, p.lat, p.lon));
                if (!room(more.size())) return;
                stops.addAll(more); changed(true); notice(more.size() == 1 ? "Added " + more.get(0).name : "Added " + more.size() + " stops from Google Maps");
            });
        });
    }
    private void closeNearby() { near = null; found.removeAllViews(); found.setVisibility(View.GONE); paintWays(); }
    /** Fuel, or food and rest stops, around the rider, each with what it adds to the way to the first stop. */
    private void nearby(String kind) {
        if (kind.equals(near)) { closeNearby(); return; }
        double[] at = start(); if (at == null) { notice("Daanvia doesn’t know where you are yet"); return; }
        if (!room(1)) return;
        closeNearby(); near = kind; paintWays(); found.setVisibility(View.VISIBLE); boolean fuel = "fuel".equals(kind); note("Looking around you…"); int token = revision; TripStop next = stops.isEmpty() ? null : stops.get(0);
        io.execute(() -> {
            try {
                List<TripStop> places = named(NearbyStops.find(this, kind, at[0], at[1]));
                if (next == null) { List<NavSession.Detour> plain = new ArrayList<>(); for (TripStop p : places) plain.add(new NavSession.Detour(p, GeoMath.distance(at[0], at[1], p.lat, p.lon), 0)); main.post(() -> showNearby(kind, token, plain, false)); }
                else s.detours(next, places, at[0], at[1], added -> main.post(() -> showNearby(kind, token, added, true)));
            } catch (Exception e) { main.post(() -> { if (token == revision && kind.equals(near)) { found.removeAllViews(); note(fuel ? "No fuel stations saved around here. Connect to the internet to look for them." : "No food or rest stops saved around here. Connect to the internet to look for them."); } }); }
        });
    }
    /** Each place with the road it is on, to tell one Caltex from the next; the same one mapped twice only once. */
    private List<TripStop> named(List<TripStop> places) {
        List<TripStop> out = new ArrayList<>();
        for (TripStop p : places) {
            TripStop n = new TripStop(Branches.label(p.name, p.lat, p.lon, s.roadIndex, null), p.lat, p.lon); boolean again = false;
            for (TripStop o : out) again |= o.name.equals(n.name) && GeoMath.distance(o.lat, o.lon, n.lat, n.lon) < 150;
            if (!again) out.add(n);
        }
        return out;
    }
    private void note(String text) { TextView v = k.text(text, 13, 500, MUTED); v.setPadding(k.dp(2), k.dp(12), 0, 0); found.addView(v); }
    private void showNearby(String kind, int token, List<NavSession.Detour> places, boolean detours) {
        if (isDestroyed() || token != revision || !kind.equals(near)) return;
        found.removeAllViews(); boolean fuel = "fuel".equals(kind);
        if (places.isEmpty()) { note(fuel ? "No fuel stations found within 5 km of you." : "No food or rest stops found within 5 km of you."); return; }
        LinearLayout rows = k.lines(); rows.setPadding(0, k.dp(6), 0, 0); found.addView(rows);
        for (NavSession.Detour d : places.subList(0, Math.min(5, places.size()))) {
            String adds = !detours ? Gabi.distance(d.meters) + " from you" : d.seconds < 30 ? "On your way" : "Adds about " + Gabi.minutes(d.seconds) + " · " + Gabi.distance(d.meters);
            Runnable add = () -> { stops.add(0, d.stop); changed(true); notice("Added " + d.stop.name + " as your first stop"); };
            rows.addView(k.line(fuel ? IconDrawable.FUEL : IconDrawable.FOOD, d.stop.name, null, adds, add, k.mini("Add", ACCENT_SOFT, ACCENT, add)).row);
        }
        note("Within 5 km of you. Check if it’s open before you go.");
    }

    // ---------------------------------------------------------------- leaving, saving, opening
    private void showOnMap() {
        if (stops.isEmpty()) { Gabi.shake(dock); notice("Add a stop first"); return; }
        if (s.active) { notice("End the ride before changing its stops"); return; }
        try { Intent i = home().putExtra("trip", TripStop.json(stops).toString()).putExtra("trip_name", tripName()); dirty = false; startActivity(i); finish(); }
        catch (JSONException e) { notice(e.getMessage()); }
    }
    private SharedPreferences trips() { return getSharedPreferences("trips", 0); }
    private JSONObject saved() { try { return new JSONObject(trips().getString("saved", "{}")); } catch (JSONException e) { return new JSONObject(); } }
    private void save() {
        if (stops.isEmpty()) { Gabi.shake(dock); notice("Add a stop first"); return; }
        hideKeyboard(); String name = tripName();
        if (!saved().has(name)) { store(name); return; }
        new AlertDialog.Builder(this).setTitle("Replace " + name + "?").setMessage("You already have a saved trip with this name.").setNegativeButton("Cancel", null).setPositiveButton("Replace", (d, w) -> store(name)).show();
    }
    private void store(String name) {
        try { trips().edit().putString("saved", saved().put(name, TripStop.json(stops)).toString()).apply(); dirty = false; syncBack(); notice("Saved " + name + ". Open it from the ⋯ menu."); }
        catch (JSONException e) { notice(e.getMessage()); }
    }
    private void more() {
        new AlertDialog.Builder(this).setItems(new String[]{"Open a saved trip", "Import a GPX file", "Export as a GPX file"}, (d, which) -> {
            if (which == 0) openSaved();
            else if (which == 1) replacing(() -> startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), IMPORT));
            else if (stops.isEmpty()) notice("Add a stop first");
            else startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/gpx+xml").putExtra(Intent.EXTRA_TITLE, "daanvia-trip.gpx"), EXPORT);
        }).show();
    }
    /** Before another trip takes this one's place: ask, if it has changes that aren't saved. */
    private void replacing(Runnable go) {
        if (!dirty || stops.isEmpty()) { go.run(); return; }
        new AlertDialog.Builder(this).setTitle("Replace this trip?").setMessage("Its stops aren’t saved.").setNegativeButton("Keep it", null).setPositiveButton("Replace", (d, w) -> go.run()).show();
    }
    private void openSaved() {
        JSONObject saved = saved(); List<String> names = new ArrayList<>(); saved.keys().forEachRemaining(names::add); Collections.sort(names);
        if (names.isEmpty()) { notice("No saved trips yet"); return; }
        new AlertDialog.Builder(this).setTitle("Open a trip").setItems(names.toArray(new String[0]), (d, which) -> replacing(() -> {
            try { List<TripStop> trip = TripStop.parse(saved.getJSONArray(names.get(which)).toString()); stops.clear(); stops.addAll(trip); title.setText(names.get(which).equals(autoName()) ? "" : names.get(which)); changed(false); }
            catch (JSONException | IllegalArgumentException e) { notice(e.getMessage()); }
        })).setNeutralButton("Delete a trip", (d, w) -> deleteSaved(names)).show();
    }
    /** Pick a saved trip to delete, then confirm. */
    private void deleteSaved(List<String> names) {
        new AlertDialog.Builder(this).setTitle("Delete which trip?").setItems(names.toArray(new String[0]), (d, which) -> { String name = names.get(which);
            new AlertDialog.Builder(this).setTitle("Delete " + name + "?").setMessage("This removes the saved trip from this phone.").setNegativeButton("Keep", null)
                .setPositiveButton("Delete", (d2, w2) -> { JSONObject saved = saved(); saved.remove(name); trips().edit().putString("saved", saved.toString()).apply(); notice("Deleted " + name); }).show();
        }).setNegativeButton("Cancel", null).show();
    }
    @Override protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data); if (result != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData(); List<TripStop> now = new ArrayList<>(stops); String name = tripName();
        io.execute(() -> {
            try {
                if (code == IMPORT) {
                    List<TripStop> read; try (InputStream in = getContentResolver().openInputStream(uri)) { if (in == null) throw new IOException("Couldn’t read that file"); read = GpxTrips.read(in); }
                    main.post(() -> { stops.clear(); stops.addAll(read); title.setText(""); changed(true); notice("Imported " + (read.size() == 1 ? "1 stop" : read.size() + " stops")); });
                } else if (code == EXPORT) {
                    try (OutputStream out = getContentResolver().openOutputStream(uri, "wt")) { if (out == null) throw new IOException("Couldn’t save the file"); GpxTrips.write(out, name, now); }
                    main.post(() -> notice("Saved as a GPX file"));
                }
            } catch (Exception e) { main.post(() -> notice(e.getMessage() == null ? "Couldn’t use that file" : e.getMessage())); }
        });
    }

    // ---------------------------------------------------------------- notices, keyboard, Back
    private final Runnable hideNotice = () -> Gabi.show(notice, false, k.dp(12));
    private void notice(String text) { notice(text, null, null); }
    /** A short message above the buttons; with an action, tapping it runs the action. */
    private void notice(String text, String label, Runnable action) {
        notice.setText(action == null ? text : text + "  ·  " + label); notice.setOnClickListener(action == null ? null : v -> { hideNotice.run(); action.run(); }); notice.setClickable(action != null);
        Gabi.show(notice, true, k.dp(12)); main.removeCallbacks(hideNotice); main.postDelayed(hideNotice, action == null ? 4000 : 9000);
    }
    private void hideKeyboard() { title.clearFocus(); getSystemService(InputMethodManager.class).hideSoftInputFromWindow(page.root.getWindowToken(), 0); }
    private static final long BACK_WINDOW = 4000;
    /** Leaving with stops that aren't saved: warn once; a second Back within a few seconds leaves. */
    private boolean warnOnBack() { return dirty && !stops.isEmpty() && SystemClock.elapsedRealtime() - backWarnedAt > BACK_WINDOW; }
    private void warnBack() { backWarnedAt = SystemClock.elapsedRealtime(); notice("Your stops aren’t saved. Tap Save trip, or go back again to leave them."); syncBack(); main.postDelayed(this::syncBack, BACK_WINDOW + 50); }
    private void leave() { if (warnOnBack()) warnBack(); else finish(); }
    /** Android 13+: Back is only intercepted while a warning is due, so every other Back keeps the system's predictive animation. */
    private Object backCallback; private boolean backRegistered;
    private void syncBack() {
        if (Build.VERSION.SDK_INT < 33 || isFinishing()) return;
        if (backCallback == null) backCallback = (android.window.OnBackInvokedCallback)this::warnBack;
        boolean want = warnOnBack(); if (want == backRegistered) return; backRegistered = want;
        android.window.OnBackInvokedDispatcher d = getOnBackInvokedDispatcher(); android.window.OnBackInvokedCallback cb = (android.window.OnBackInvokedCallback)backCallback;
        if (want) d.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, cb); else d.unregisterOnBackInvokedCallback(cb);
    }
    /** Android 10-12, and 13-15 while the app hasn't opted into predictive back: the system still calls this instead. */
    @SuppressWarnings("deprecation") @SuppressLint("GestureBackNavigation")
    @Override public void onBackPressed() { if (warnOnBack()) { warnBack(); return; } super.onBackPressed(); }

    @Override protected void onStart() { super.onStart(); here.sync(); }
    @Override protected void onResume() { super.onResume(); getSharedPreferences("ui", 0).edit().remove(AWAY).apply(); }
    @Override protected void onStop() { here.stop(); super.onStop(); }
    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        try { out.putString("stops", TripStop.json(stops).toString()); out.putString("title", title.getText().toString().trim()); out.putBoolean("dirty", dirty); } catch (JSONException ignored) {}
    }
    @Override protected void onDestroy() { open = false; revision++; main.removeCallbacksAndMessages(null); io.shutdownNow(); super.onDestroy(); }
}
