package net.drave.atrdiagnostics;

import android.app.Activity;
import android.os.Handler;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import org.maplibre.android.camera.CameraPosition;
import org.maplibre.android.camera.CameraUpdateFactory;
import org.maplibre.android.geometry.LatLng;
import org.maplibre.android.maps.MapLibreMap;
import org.maplibre.android.style.sources.GeoJsonSource;
import java.util.concurrent.Executor;
import java.util.function.Supplier;

import static net.drave.atrdiagnostics.Gabi.Role.*;

/** Choosing a map area to download: a frame over the map, a town search to jump it, and the size and progress in the sheet. */
final class AreaPicker {
    interface Host {
        /** The home screen is choosing an area (Mode.SELECT). */
        boolean selecting();
        /** Switch the home screen to choosing an area. */
        void open();
        /** Back to the map (Mode.EXPLORE). */
        void leave();
        void notice(String text);
        void hideKeyboard();
        /** The map's download-squares source, null until the layers are installed. */
        GeoJsonSource cells();
    }

    private final Activity a; private final NavSession s; private final Gabi.Kit k; private final Handler ui; private final Executor net; private final HomeLayout lay; private final Supplier<SearchIndex> towns; private final Host host; private final FrameLayout root;
    private final Gabi.Themer townTheme; private final Gabi.Kit tk;
    private MapLibreMap map;
    /** The sheet's content while choosing, and the close button with the town search over the map. */
    final LinearLayout sheet, top;
    private final Frame frame; private LinearLayout townResults; private EditText townField; private TextView selTitle, selKm, selSize, selBtn; private View selBar; private FrameLayout selTrack;
    private AreaStore.Catalog catalog; private AreaStore.Selection selection; private double[] middle; private String catalogError;

    AreaPicker(Activity a, NavSession s, Gabi.Kit k, FrameLayout root, View mapView, Handler ui, Executor net, HomeLayout lay, Supplier<SearchIndex> towns, Host host) {
        this.a = a; this.s = s; this.k = k; this.ui = ui; this.net = net; this.lay = lay; this.towns = towns; this.host = host; this.root = root;
        tk = new Gabi.Kit(a, townTheme = k.t.child());
        frame = new Frame(); frame.setVisibility(View.GONE); root.addView(frame, root.indexOfChild(mapView) + 1, new FrameLayout.LayoutParams(-1, -1));
        top = buildTop(root); sheet = buildSheet();
        sheet.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            int full = t + (b - t) + k.dp(16); if (full <= sheetFull) return;
            sheetFull = full; frame.invalidate(); reselectSoon();
        });
    }
    void attach(MapLibreMap m) { map = m; }

    /**
     * The sheet's height when open, the tallest since choosing began. The frame keeps to it while the sheet slides or
     * folds: what's under the frame is what gets downloaded, so it can't change without the rider moving the map. Only
     * growing also stops a longer text from resizing the frame, which would change the text again.
     */
    private int sheetFull;
    /** Dims everything outside the download frame, Google Maps offline style, and draws its corners. */
    private final class Frame extends View {
        final android.graphics.Paint dim = new android.graphics.Paint(), edge = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG); final android.graphics.Path hole = new android.graphics.Path();
        final android.graphics.RectF rect = new android.graphics.RectF();
        Frame() { super(a); edge.setStyle(android.graphics.Paint.Style.STROKE); edge.setStrokeWidth(k.dp(3)); edge.setStrokeCap(android.graphics.Paint.Cap.ROUND); setWillNotDraw(false); }
        /** Measured on the whole screen: until it is first shown, this view has no size of its own. */
        android.graphics.RectF rect() {
            int width = root.getWidth(), height = root.getHeight();
            if (lay.landscape) { rect.set(lay.panelW + k.dp(36), lay.top + k.dp(24), width - lay.right - k.dp(90), height - lay.bottom - k.dp(36)); return rect; }
            // Under the town search, and above the sheet with what floats on it: the location button and the map's credit.
            float top = lay.top + k.dp(76), bottom = height - lay.bottom - k.dp(8) - (sheetFull > 0 ? sheetFull : k.dp(200)) - k.dp(66);
            rect.set(k.dp(28), top, width - k.dp(28), Math.max(top + k.dp(120), bottom)); return rect;
        }
        protected void onDraw(android.graphics.Canvas c) {
            android.graphics.RectF r = rect(); float rad = k.dp(18), arm = k.dp(26);
            dim.setColor(k.t.palette.night ? 0x99000000 : 0x66101820);
            hole.reset(); hole.setFillType(android.graphics.Path.FillType.EVEN_ODD); hole.addRect(0, 0, getWidth(), getHeight(), android.graphics.Path.Direction.CW); hole.addRoundRect(r, rad, rad, android.graphics.Path.Direction.CW);
            c.drawPath(hole, dim);
            edge.setColor(k.t.palette.accent);
            c.drawLine(r.left, r.top + arm, r.left, r.top + rad, edge); c.drawArc(r.left, r.top, r.left + 2 * rad, r.top + 2 * rad, 180, 90, false, edge); c.drawLine(r.left + rad, r.top, r.left + arm, r.top, edge);
            c.drawLine(r.right - arm, r.top, r.right - rad, r.top, edge); c.drawArc(r.right - 2 * rad, r.top, r.right, r.top + 2 * rad, 270, 90, false, edge); c.drawLine(r.right, r.top + rad, r.right, r.top + arm, edge);
            c.drawLine(r.right, r.bottom - arm, r.right, r.bottom - rad, edge); c.drawArc(r.right - 2 * rad, r.bottom - 2 * rad, r.right, r.bottom, 0, 90, false, edge); c.drawLine(r.right - rad, r.bottom, r.right - arm, r.bottom, edge);
            c.drawLine(r.left + arm, r.bottom, r.left + rad, r.bottom, edge); c.drawArc(r.left, r.bottom - 2 * rad, r.left + 2 * rad, r.bottom, 90, 90, false, edge); c.drawLine(r.left, r.bottom - rad, r.left, r.bottom - arm, edge);
        }
    }
    /** Top: close, and a town search to jump the frame. */
    private LinearLayout buildTop(FrameLayout root) {
        LinearLayout selTop = k.column(6); selTop.setVisibility(View.GONE);
        LinearLayout bar = k.row(10); bar.setPadding(k.dp(6), 0, k.dp(16), 0); k.glass(bar, 25);
        bar.addView(k.circle(IconDrawable.CLOSE, 40, CHIP, INK_SOFT, this::close));
        townField = new EditText(a); townField.setBackground(null); townField.setSingleLine(); townField.setTextSize(15.5f); townField.setTypeface(Gabi.font(a, 550)); townField.setHint("Find a city or town");
        townField.setImeOptions(EditorInfo.IME_ACTION_SEARCH); townField.setPadding(0, 0, 0, 0);
        k.t.add(p -> { townField.setTextColor(p.ink); townField.setHintTextColor(p.muted); });
        bar.addView(townField, new LinearLayout.LayoutParams(0, -1, 1));
        selTop.addView(bar, new LinearLayout.LayoutParams(-1, k.dp(52)));
        townResults = k.column(0); townResults.setPadding(k.dp(14), k.dp(4), k.dp(14), k.dp(4)); k.glass(townResults, 18); townResults.setVisibility(View.GONE);
        selTop.addView(townResults);
        townField.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence x, int b, int c, int d) {} public void onTextChanged(CharSequence x, int b, int c, int d) {}
            public void afterTextChanged(Editable e) { paintTowns(e.toString()); }
        });
        FrameLayout.LayoutParams tl = new FrameLayout.LayoutParams(-1, -2, Gravity.TOP); tl.leftMargin = tl.rightMargin = k.dp(14);
        root.addView(selTop, tl);
        return selTop;
    }
    private LinearLayout buildSheet() {
        LinearLayout c = k.column(0);
        LinearLayout head = k.row(8);
        selTitle = k.text("Download this area?", 19, 750, INK); head.addView(selTitle, new LinearLayout.LayoutParams(0, -2, 1));
        head.addView(k.info("Move and zoom the map so the frame covers where you ride, then download. Daanvia saves that area on your phone, so the map, search and directions work without signal. Take as big an area as you like: it only takes longer to download and more space on your phone. Manage downloaded areas in Settings › Downloads."));
        c.addView(head);
        selKm = k.num("", 15, 650, INK_SOFT); selKm.setPadding(0, k.dp(8), 0, 0); c.addView(selKm);
        selSize = k.text("", 13, 550, MUTED); selSize.setPadding(0, k.dp(4), 0, k.dp(14)); c.addView(selSize);
        selTrack = new FrameLayout(a); k.fill(selTrack, 3, CHIP); selBar = new View(a); k.fill(selBar, 3, ACCENT); selBar.setPivotX(0);
        selTrack.addView(selBar, new FrameLayout.LayoutParams(-1, -1)); selTrack.setVisibility(View.GONE);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-1, k.dp(6)); tp.bottomMargin = k.dp(14); c.addView(selTrack, tp);
        selBtn = k.primary("Download", this::download); c.addView(selBtn);
        return c;
    }
    private void paintTowns(String q) {
        townResults.removeAllViews(); townTheme.clear();
        SearchIndex towns = this.towns.get();
        if (towns == null || q.trim().isEmpty()) { townResults.setVisibility(View.GONE); return; }
        LatLng t = map.getCameraPosition().target;
        int[] hits = towns.query(q, t.getLatitude(), t.getLongitude(), 5);
        for (int h : hits) { double la = towns.lat[h], lo = towns.lon[h];
            townResults.addView(tk.listRow(IconDrawable.PIN, SearchPanel.highlight(towns.names[h], q, k.t.palette.accent), null, null, () -> { host.hideKeyboard(); townField.setText(""); look(la, lo); })); }
        townResults.setVisibility(hits.length == 0 ? View.GONE : View.VISIBLE);
    }

    // ---------------------------------------------------------------- opening and closing
    /** The frame and town search show only while choosing; the download squares leave the map with them. */
    void show(boolean selecting) {
        frame.setVisibility(selecting ? View.VISIBLE : View.GONE); Gabi.show(top, selecting, -k.dp(14)); sheetFull = 0;
        if (!selecting) { GeoJsonSource cells = host.cells(); if (cells != null) cells.setGeoJson(MapStyle.empty()); }
    }
    /** The screen's layout changed (bars, rotation): so does the frame, and what's under it. */
    void relayout() { frame.invalidate(); reselectSoon(); }
    private static final double ZOOM = 10.4;
    /** Move the map so this spot is in the middle of the frame. */
    void look(double lat, double lon) { map.animateCamera(CameraUpdateFactory.newLatLngZoom(framed(lat, lon, ZOOM), ZOOM), 1000); }
    /** The middle of the map that puts a spot in the middle of the frame, which sits higher than the middle of the screen. */
    private LatLng framed(double lat, double lon, double zoom) {
        android.graphics.RectF r = frame.rect();
        double[] at = offset(lat, lon, root.getWidth() / 2d - r.centerX(), root.getHeight() / 2d - r.centerY(), 512 * a.getResources().getDisplayMetrics().density * Math.pow(2, zoom));
        return new LatLng(at[0], at[1]);
    }
    /** The point {@code dx, dy} pixels right of and below a spot, on a map whose whole world is {@code world} pixels wide. */
    static double[] offset(double lat, double lon, double dx, double dy, double world) {
        double y = (1 - Math.log(Math.tan(Math.PI / 4 + Math.toRadians(lat) / 2)) / Math.PI) / 2 + dy / world;
        return new double[]{Math.toDegrees(Math.atan(Math.sinh(Math.PI * (1 - 2 * y)))), lon + dx / world * 360};
    }
    /** The rider's spot: the current fix, else the phone's last known location, else null. */
    double[] whereAmI() {
        if (s.fixAt > 0) return new double[]{s.lat, s.lon};
        if (!Here.allowed(a)) return null;
        android.location.Location last = null;
        try { android.location.LocationManager lm = (android.location.LocationManager)a.getSystemService(Activity.LOCATION_SERVICE);
            for (String pr : lm.getProviders(true)) { android.location.Location l = lm.getLastKnownLocation(pr); if (l != null && (last == null || l.getTime() > last.getTime())) last = l; } } catch (SecurityException ignored) {}
        return last == null ? null : new double[]{last.getLatitude(), last.getLongitude()};
    }
    /** Open the frame, on the rider's location when known. Nothing downloads until they tap Download. */
    void open(double[] at) {
        if (s.active) { host.notice("End the ride before downloading maps"); return; }
        // An earlier download that finished while the picker was closed is old news now: choosing starts afresh.
        AreaStore.announce(AreaStore.state());
        host.open();
        center(at);
        catalog = AreaStore.cached(a); begun = AreaStore.unfinished(AreaStore.root(a), catalog); reselect.run();
        net.execute(() -> {
            try { AreaStore.Catalog c = AreaStore.fetch(a); ui.post(() -> { if (a.isDestroyed()) return; catalog = c; catalogError = null; reselect.run(); }); }
            catch (Exception e) { boolean missing = e.getMessage() != null && e.getMessage().contains("isn’t available"); ui.post(() -> { if (a.isDestroyed()) return; catalogError = missing ? "Maps aren’t available to download yet." : "Connect to the internet to download a map."; if (catalog.cells.isEmpty() && host.selecting()) { selKm.setText(missing ? "Maps aren’t available to download yet." : "Connect to the internet to download a map."); selSize.setText("After that, Daanvia works without signal."); selBtn.setText("Try again"); selBtn.setAlpha(1f); selBtn.setOnClickListener(v -> open(null)); } }); }
        });
    }
    /** Frame the rider's spot: a known location now, else a quick fix if location is allowed, else the whole country. */
    void center(double[] at) {
        if (map == null) return;
        double[] h = at != null ? at : whereAmI(); double zoom = h == null ? 5.2 : ZOOM;
        map.animateCamera(CameraUpdateFactory.newCameraPosition(new CameraPosition.Builder(map.getCameraPosition()).target(h == null ? framed(12.3, 122.6, zoom) : framed(h[0], h[1], zoom))
            .zoom(zoom).tilt(0).bearing(0).padding(0, 0, 0, 0).build()), 900);
        if (h != null || at != null) return;
        if (!Here.allowed(a)) return;
        android.location.LocationManager lm = (android.location.LocationManager)a.getSystemService(Activity.LOCATION_SERVICE);
        String provider = lm.isProviderEnabled(android.location.LocationManager.NETWORK_PROVIDER) ? android.location.LocationManager.NETWORK_PROVIDER : android.location.LocationManager.GPS_PROVIDER;
        android.os.CancellationSignal stop = new android.os.CancellationSignal(); ui.postDelayed(stop::cancel, 15000);
        try { androidx.core.location.LocationManagerCompat.getCurrentLocation(lm, provider, stop, a.getMainExecutor(), loc -> {
            if (loc != null && !a.isDestroyed() && host.selecting() && map != null) look(loc.getLatitude(), loc.getLongitude()); }); }
        catch (SecurityException ignored) {}
    }
    /** Close: back to the map, unless there's no map at all yet. */
    void close() {
        host.hideKeyboard();
        if (s.noMap) { if (AreaStore.state() == null || !AreaStore.state().running) host.notice("Daanvia needs a downloaded area to give directions"); return; }
        host.leave();
    }

    // ---------------------------------------------------------------- the area under the frame
    /** A download that was cut off: offered first, until the rider moves the map to choose something else. */
    private AreaStore.Unfinished begun;
    void moved() { begun = null; }
    /** Size up the area under the frame again, a moment after the map moves. */
    void reselectSoon() { ui.removeCallbacks(reselect); ui.postDelayed(reselect, 90); }
    void reselectNow() { reselect.run(); }
    private final Runnable reselect = this::reselect;
    private void reselect() {
        if (!host.selecting() || map == null) return;
        AreaStore.State st = AreaStore.state(); if (st != null && st.running) { onArea(st); return; }
        selTrack.setVisibility(View.GONE);
        if (begun != null) { finish(begun); return; }
        selTitle.setText(s.noMap ? "Choose your map area" : "Download this area?");
        android.graphics.RectF r = frame.rect();
        org.maplibre.android.maps.Projection pr = map.getProjection();
        LatLng a1 = pr.fromScreenLocation(new android.graphics.PointF(r.left, r.top)), b = pr.fromScreenLocation(new android.graphics.PointF(r.right, r.bottom)), m = pr.fromScreenLocation(new android.graphics.PointF(r.centerX(), r.centerY()));
        double minLat = Math.min(a1.getLatitude(), b.getLatitude()), maxLat = Math.max(a1.getLatitude(), b.getLatitude()), minLon = Math.min(a1.getLongitude(), b.getLongitude()), maxLon = Math.max(a1.getLongitude(), b.getLongitude());
        if (catalog == null) catalog = AreaStore.cached(a);
        middle = new double[]{m.getLatitude(), m.getLongitude()};
        selection = AreaStore.select(catalog, minLat, minLon, maxLat, maxLon, middle[0], middle[1]);
        GeoJsonSource cells = host.cells(); if (cells != null) cells.setGeoJson(MapStyle.boxes(AreaStore.boxes(selection.cells)));
        selKm.setText(selection.kmLabel());
        boolean empty = selection.cells.isEmpty(); long free = AreaStore.free(a); boolean full = !empty && !selection.fits(free);
        Gabi.Palette p = k.t.palette;
        if (catalog.cells.isEmpty() && catalogError != null) { selKm.setText(catalogError); selSize.setText("Tap Try again when you have signal."); selSize.setTextColor(p.muted); selBtn.setText("Try again"); selBtn.setAlpha(1f); selBtn.setOnClickListener(v -> open(null)); return; }
        selSize.setText(catalog.cells.isEmpty() ? "Getting the list of maps…" : empty ? "There’s no map for this spot yet. Move the frame over land in the Philippines." : full ? "This area needs " + AreaStore.size(selection.onPhone()) + " on your phone, and " + AreaStore.size(free) + " is free. Make some space, or zoom in." :
            "Takes about " + AreaStore.size(selection.onPhone()) + " on your phone. Wi-Fi recommended.");
        selSize.setTextColor(full ? p.danger : p.muted);
        selBtn.setText(empty || full ? "Download" : "Download " + selection.sizeLabel());
        selBtn.setOnClickListener(v -> download());
        selBtn.setAlpha(empty || full ? 0.45f : 1f);
    }
    private void finish(AreaStore.Unfinished u) {
        selTitle.setText("Finish downloading?"); selKm.setText(u.name); selSize.setText(u.percent + "% is on your phone already. Move the map to choose another area."); selSize.setTextColor(k.t.palette.muted);
        GeoJsonSource cells = host.cells(); if (cells != null) cells.setGeoJson(MapStyle.boxes(AreaStore.boxes(u.cells)));
        selBtn.setText("Continue · " + AreaStore.size(u.left) + " left"); selBtn.setAlpha(1f); selBtn.setOnClickListener(v -> AreaStore.download(a, catalog, u.cells, u.name, u.home, null));
    }
    private void download() {
        if (selection == null || selection.cells.isEmpty() || !selection.fits(AreaStore.free(a))) { Gabi.shake(selBtn); return; }
        String name = selection.label.isEmpty() ? "My area" : selection.label.equals(AreaStore.COUNTRY) ? selection.label : selection.label + AreaNames.SUFFIX;
        name = AreaNames.of(name, AreaStore.boxes(selection.cells));
        AreaStore.download(a, catalog, selection.cells, name, middle, null);
    }
    /** Download progress on the frame's sheet, while choosing. */
    void onArea(AreaStore.State st) {
        frame.setKeepScreenOn(st.running && !st.automatic);  // with the screen off, Android soon stops a big download
        if (st.automatic && !st.running) { reselect.run(); return; }
        if (st.running) {
            selTitle.setText((st.automatic ? "Updating " : "Downloading ") + st.name); selKm.setText(st.progressLabel()); selSize.setText("Keep Daanvia open until it finishes."); selSize.setTextColor(k.t.palette.muted);
            selTrack.setVisibility(View.VISIBLE); selBar.setScaleX(Math.max(0.02f, st.percent() / 100f));
            selBtn.setText("Cancel"); selBtn.setAlpha(1f); selBtn.setOnClickListener(v -> AreaStore.cancel());
        } else if (st.finished) { selTitle.setText("Setting up " + st.name); selKm.setText("Almost ready…"); selBar.setScaleX(1f); }
        else if (st.error != null) { host.notice(st.error); begun = AreaStore.unfinished(AreaStore.root(a), catalog); reselect.run(); }
    }
}
