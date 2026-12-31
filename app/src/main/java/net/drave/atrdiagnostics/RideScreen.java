package net.drave.atrdiagnostics;

import android.app.Activity;
import android.content.Intent;
import android.os.Handler;
import android.os.SystemClock;
import android.view.*;
import android.widget.*;
import org.json.JSONObject;
import org.maplibre.android.camera.CameraPosition;
import org.maplibre.android.camera.CameraUpdateFactory;
import org.maplibre.android.geometry.LatLng;
import org.maplibre.android.maps.MapLibreMap;
import org.maplibre.android.maps.MapView;

import static net.drave.atrdiagnostics.Gabi.Role.*;

/**
 * The live ride over the map: the turn card, the ETA bar with End and Blocked, the arrow that moves every frame with the
 * camera following it, and the dark resting screen ("bike mode") shown while the bike display has the directions.
 */
final class RideScreen {
    interface Host {
        /** The home screen is on the ride. */
        boolean riding();
        /** The map's style has loaded, so the camera and arrow can move. */
        boolean mapReady();
        void refresh();
        void notice(String text);
        /** Every frame of a ride, after the arrow moved: the route and the street squares follow it. */
        void onRideFrame(long now, double lat, double lon, int routeFrom);
        /** The frames stopped: the next fix redraws the location dot. */
        void puckStale();
        /** The resting screen now covers the map (true), or has gone (false): the map stops and starts drawing. */
        void mapHidden(boolean hidden);
    }

    private final Activity a; private final NavSession s; private final Gabi.Kit k; private final MapView mapView; private final Handler ui; private final HomeLayout lay; private final Host host;
    private MapLibreMap map;
    /** The turn card (what comes after the turn on its last line) and the ETA bar, placed by HomeActivity's layout. */
    LinearLayout top, bar;
    private LinearLayout thenRow; private View thenLine; private ImageView maneuverIcon, thenIcon; private TextView maneuverDist, maneuverStreet, thenText, etaMin, etaMeta, endBtn, blockBtn, tftBadge;
    private int shownManeuver = -1; private boolean endArmed, blockArmed;

    RideScreen(Activity a, NavSession s, Gabi.Kit k, FrameLayout root, MapView mapView, Handler ui, HomeLayout lay, Host host) {
        this.a = a; this.s = s; this.k = k; this.mapView = mapView; this.ui = ui; this.lay = lay; this.host = host;
        rideMotion = new RideMotion(s);
        // While the camera follows a ride the rider is always at the camera's focal point, so the arrow is drawn there
        // on screen: no lag behind the map, which updates its own layers a little later. Right above the map, under everything else.
        arrow = new ImageView(a); arrow.setImageBitmap(MapStyle.ridePuck(a)); arrow.setVisibility(View.GONE);
        root.addView(arrow, root.indexOfChild(mapView) + 1, new FrameLayout.LayoutParams(-2, -2));
        build(root); buildBikeMode(root);
    }
    void attach(MapLibreMap m) { map = m; }

    private void build(FrameLayout root) {
        LinearLayout card = top = k.column(0); card.setPadding(k.dp(14), k.dp(14), k.dp(14), k.dp(14)); k.glass(card, 26);
        LinearLayout maneuver = k.row(14); card.addView(maneuver, new LinearLayout.LayoutParams(-1, -2));
        FrameLayout tile = new FrameLayout(a); k.fill(tile, 18, ACCENT);
        maneuverIcon = k.icon(IconDrawable.STRAIGHT, 36, ON_ACCENT); ((IconDrawable)maneuverIcon.getDrawable()).stroke(2.6f);
        tile.addView(maneuverIcon, new FrameLayout.LayoutParams(k.dp(36), k.dp(36), Gravity.CENTER));
        maneuver.addView(tile, new LinearLayout.LayoutParams(k.dp(62), k.dp(62)));
        LinearLayout mt = k.column(3);
        maneuverDist = k.num("", 32, 800, INK); maneuverDist.setLetterSpacing(-0.02f); mt.addView(maneuverDist);
        maneuverStreet = k.single(k.text("", 15, 600, INK_SOFT)); mt.addView(maneuverStreet);
        maneuver.addView(mt, new LinearLayout.LayoutParams(0, -2, 1));
        card.setContentDescription("Repeat next direction"); Gabi.press(card, () -> { if (s.active) a.startService(new Intent(a, NavService.class).setAction("repeat")); });
        FrameLayout.LayoutParams ml = new FrameLayout.LayoutParams(-1, -2, Gravity.TOP); ml.leftMargin = ml.rightMargin = k.dp(10);
        root.addView(top, ml); top.setVisibility(View.GONE);

        thenLine = new View(a); k.t.add(p -> thenLine.setBackgroundColor(p.stroke));
        LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(-1, k.dp(1)); ll.topMargin = k.dp(10); card.addView(thenLine, ll);
        thenRow = k.row(6); thenRow.setPadding(0, k.dp(8), 0, 0);
        thenRow.addView(k.text("Then", 12.5f, 650, MUTED)); thenIcon = k.icon(IconDrawable.RIGHT, 16, INK); thenRow.addView(thenIcon);
        thenText = k.single(k.text("", 12.5f, 650, INK_SOFT)); thenRow.addView(thenText, new LinearLayout.LayoutParams(0, -2, 1));
        card.addView(thenRow); showThen(false);

        // The bar is one row: time and distance, Blocked, End. The "On bike" chip sits just above it, so the row never runs
        // out of width (side by side on a 6.7" phone they squeezed the text into a column, one word a line).
        bar = k.column(6);
        LinearLayout chips = k.row(6); chips.setPadding(k.dp(6), 0, 0, 0); bar.addView(chips);
        LinearLayout panel = k.row(12); panel.setPadding(k.dp(20), k.dp(10), k.dp(10), k.dp(10)); k.glass(panel, 30); bar.addView(panel);
        LinearLayout et = k.column(3);
        etaMin = k.single(k.num("", 25, 800, INK)); et.addView(etaMin);
        tftBadge = k.single(k.chip("On bike · Map", OK_SOFT, OK)); tftBadge.setTextSize(11.5f); chips.addView(tftBadge);
        // Tap: the bike shows its own screen with the turn arrow and distance (like Carbit's closed map), or the map again.
        tftBadge.setContentDescription("Switch the bike display between the map and turn arrows");
        Gabi.press(tftBadge, () -> {
            boolean own = !StreamService.ownScreen;
            if (!StreamService.showOwnScreen(own)) { host.notice("Connect the bike display first"); return; }
            paintBikeBadge(); host.notice(own ? "Bike shows turn arrows" : "Bike shows the map");
        });
        etaMeta = k.single(k.num("", 13, 600, MUTED)); et.addView(etaMeta);
        panel.addView(et, new LinearLayout.LayoutParams(0, -2, 1));
        endBtn = oneLine(k.pill("End", 800, DANGER, WHITE, this::onEnd));
        // The offline map can't know about closures: the rider marks the road ahead blocked and gets a way around it.
        blockBtn = oneLine(k.pill("Blocked", 800, CHIP, INK, this::onBlocked));
        endBtn.setPadding(k.dp(16), 0, k.dp(16), 0); blockBtn.setPadding(k.dp(10), 0, k.dp(10), 0);
        for (TextView b : new TextView[]{endBtn, blockBtn}) b.setMinWidth(k.dp(86));  // the same width; End grows for "Tap to end"
        LinearLayout buttons = k.row(8); buttons.addView(blockBtn); buttons.addView(endBtn); panel.addView(buttons);
        FrameLayout.LayoutParams el = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM); el.leftMargin = el.rightMargin = k.dp(10);
        root.addView(bar, el); bar.setVisibility(View.GONE);
    }

    // ---------------------------------------------------------------- showing and painting
    /** A button's label on one line, keeping its full height (setSingleLine would shrink it to one line of text). */
    private static TextView oneLine(TextView v) { v.setMaxLines(1); v.setEllipsize(android.text.TextUtils.TruncateAt.END); return v; }
    /** Fade the turn card and ETA bar in or out with the ride mode. */
    void show(boolean riding) {
        Gabi.show(top, riding, -k.dp(24)); if (!riding) showThen(false);
        Gabi.show(bar, riding, k.dp(24));
    }
    private void showThen(boolean on) {
        if (on == (thenRow.getVisibility() == View.VISIBLE)) return;
        thenRow.setVisibility(on ? View.VISIBLE : View.GONE); thenLine.setVisibility(on ? View.VISIBLE : View.GONE);
        top.setPadding(k.dp(14), k.dp(14), k.dp(14), k.dp(on ? 9 : 14));
    }
    /** "On bike · Map" or "On bike · Arrows" while the bike display is connected. */
    private void paintBikeBadge() {
        tftBadge.setVisibility(StreamService.navigationActive ? View.VISIBLE : View.GONE);
        String t = StreamService.ownScreen ? "On bike · Arrows" : "On bike · Map";
        if (!t.contentEquals(tftBadge.getText())) tftBadge.setText(t);
    }
    /** The ride mode was just entered: follow the rider and pop the first turn in. */
    void enter() { follow = true; shownManeuver = -1; }
    /** After a mode change: leave the resting screen with the ride, keep the screen on while riding, and count down to resting. */
    void settle(boolean riding) {
        if (!riding && bikeMode) leaveBikeMode();
        if (riding && (!bikeMode || KeepAlive.keepScreenOn())) a.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); else a.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (riding) armBikeMode();
        rideRefreshRate(riding);
    }
    /**
     * During a ride the map follows the rider on every refresh of the phone's display (rideFrame): on a 90 or 120 Hz
     * phone, 90-120 map frames a second for the whole ride. 60 looks just as smooth on a handlebar, halves that drawing,
     * and lets the panel itself run at 60 Hz. Safe: it is only a preference (a phone may keep its own rate), it is asked
     * only of phones whose display goes above 60 Hz, at their current resolution, and it is dropped when the ride ends.
     */
    private void rideRefreshRate(boolean riding) {
        Window w = a.getWindow(); WindowManager.LayoutParams lp = w.getAttributes();
        int want = riding ? sixtyHz() : 0;
        if (lp.preferredDisplayModeId == want) return;
        lp.preferredDisplayModeId = want; w.setAttributes(lp);
    }
    /** The display's 60 Hz mode at its current resolution, or 0 (see {@link #sixtyHz(int[], float[])}). */
    private int sixtyHz() {
        @SuppressWarnings("deprecation") Display d = a.getWindowManager().getDefaultDisplay();
        Display.Mode now = d.getMode(); java.util.ArrayList<Display.Mode> same = new java.util.ArrayList<>();
        for (Display.Mode m : d.getSupportedModes()) if (m.getPhysicalWidth() == now.getPhysicalWidth() && m.getPhysicalHeight() == now.getPhysicalHeight()) same.add(m);
        int[] ids = new int[same.size()]; float[] rates = new float[same.size()];
        for (int i = 0; i < ids.length; i++) { ids[i] = same.get(i).getModeId(); rates[i] = same.get(i).getRefreshRate(); }
        return sixtyHz(ids, rates);
    }
    /** Of display modes {@code ids} refreshing at {@code rates}: the one at about 60 Hz, or 0 when none goes faster than about 60. */
    static int sixtyHz(int[] ids, float[] rates) {
        int sixty = 0; boolean faster = false;
        for (int i = 0; i < ids.length; i++) { if (rates[i] > 65) faster = true; else if (Math.abs(rates[i] - 60) < 1) sixty = ids[i]; }
        return faster ? sixty : 0;
    }
    /** On every ride update. */
    void paint(boolean riding) { if (riding) paintRide(); if (bikeMode) paintBikeMode(); }
    int barHeight() { return bar.getHeight(); }

    private final Runnable disarmEnd = () -> { endArmed = false; endBtn.setText("End"); blockBtn.setVisibility(View.VISIBLE); };
    private final Runnable disarmBlock = () -> { blockArmed = false; blockBtn.setText("Blocked"); };
    /** First tap asks, second marks the road ahead blocked and finds a way around it (NavSession.blockAhead). */
    private void onBlocked() {
        if (!s.active || s.simulation) return;
        if (!blockArmed) { blockArmed = true; blockBtn.setText("Blocked?"); ui.removeCallbacks(disarmBlock); ui.postDelayed(disarmBlock, 4000); return; }
        ui.removeCallbacks(disarmBlock); disarmBlock.run();
        s.blockAhead(); host.notice("Finding a way around the blocked road");
    }
    private void onEnd() {
        if (!endArmed && !"Destination nearby".equals(s.instruction)) { endArmed = true; endBtn.setText("Tap to end"); blockBtn.setVisibility(View.GONE); ui.removeCallbacks(disarmEnd); ui.postDelayed(disarmEnd, 3000); return; }
        ui.removeCallbacks(disarmEnd); disarmEnd.run();
        // The bike display stays connected between rides; the notification's Stop still disconnects everything.
        s.stop(); a.stopService(new Intent(a, NavService.class)); host.refresh();
    }
    private void paintRide() {
        Gabi.show(blockBtn, !endArmed, 0);  // while End asks "Tap to end", Blocked makes room for it
        int idx = s.maneuver; TurnCard card = TurnCard.of(s.maneuvers, idx, s.instruction, s.destination);
        boolean stale = s.gpsStale(); Gabi.Palette p = k.t.palette;
        if (idx != shownManeuver) {
            shownManeuver = idx; top.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            View content = maneuverIcon; content.setScaleX(0.6f); content.setScaleY(0.6f); content.setRotation(-12);
            content.animate().scaleX(1).scaleY(1).rotation(0).setDuration(520).setInterpolator(new android.view.animation.OvershootInterpolator(2.4f)).start();
            maneuverStreet.setAlpha(0); maneuverStreet.setTranslationY(k.dp(8)); maneuverStreet.animate().alpha(1).translationY(0).setDuration(380).setInterpolator(Gabi.EASE_OUT).start();
        }
        icon(maneuverIcon, card.icon, p.onAccent, 2.6f);
        maneuverDist.setText(stale ? "GPS weak" : card.arriving ? "Arriving" : Gabi.distance(s.distanceToTurn));
        maneuverDist.setTextColor(stale ? p.danger : p.ink);
        maneuverStreet.setText(card.street);
        JSONObject next = card.next;
        if (next != null) { icon(thenIcon, Maneuvers.icon(next.optInt("type", 8)), p.ink, 2.2f); thenText.setText(TurnCard.thenLabel(next, s.destination)); }
        showThen(next != null);
        etaMin.setText(card.arriving ? "You’re here" : Gabi.minutes(s.seconds));
        if (!endArmed) endBtn.setText(card.arriving ? "Finish" : "End");
        etaMeta.setText(Gabi.distance(s.remaining) + " · " + Gabi.clock(s.seconds));
        paintBikeBadge();
    }
    /** Show the icon, keeping the one already there when nothing about it changed: this runs on every GPS fix. */
    private static void icon(ImageView v, int type, int color, float stroke) {
        android.graphics.drawable.Drawable d = v.getDrawable();
        if (d instanceof IconDrawable && ((IconDrawable)d).is(type, color, stroke)) return;
        v.setImageDrawable(new IconDrawable(type, color).stroke(stroke));
    }

    // ---------------------------------------------------------------- following the rider
    private boolean follow = true; private double shownLat, shownLon; private float shownBearing;
    boolean following() { return follow; }
    /** The locate button: the camera follows the rider again. */
    void recenter() { follow = true; }
    /** The rider moved the map: stop following until they tap locate. */
    void unfollow() { follow = false; }

    // During a ride the arrow moves every frame along the road at the rider's speed (the same motion as the bike
    // display), so it never trails a second behind the real position.
    private final RideMotion rideMotion; private boolean rideFrames; private long rideFrameAt; private final ImageView arrow;
    private final Choreographer.FrameCallback rideFrame = new Choreographer.FrameCallback() {
        public void doFrame(long nanos) {
            if (!rideFrames || a.isDestroyed()) return;
            if (!host.riding() || !s.active) { rideFrames = false; placeArrow(false); host.puckStale(); return; }
            long now = SystemClock.elapsedRealtime(); float gap = rideFrameAt == 0 ? 16f : Math.min(1000f, now - rideFrameAt); rideFrameAt = now;
            rideMotion.update(now, gap);
            if (host.mapReady() && rideMotion.lat != 0) {
                shownLat = rideMotion.lat; shownLon = rideMotion.lon; shownBearing = rideMotion.bearing;
                if (follow) follow();
                placeArrow(true);
                host.onRideFrame(now, shownLat, shownLon, rideMotion.routeFrom);
            }
            Choreographer.getInstance().postFrameCallback(this);
        }
    };
    boolean framesRunning() { return rideFrames; }
    void startFrames() { if (rideFrames || bikeMode) return; rideFrames = true; rideFrameAt = 0; Choreographer.getInstance().removeFrameCallback(rideFrame); Choreographer.getInstance().postFrameCallback(rideFrame); }
    /** The screen went away (onStop): no frames, no arrow, no falling asleep into the resting screen. */
    void stop() { rideFrames = false; placeArrow(false); ui.removeCallbacks(autoBikeMode); }
    /**
     * The ride arrow is a view over the map, moved by the renderer like any view. Following, it sits where follow()
     * puts the rider (the middle of the map below the top padding); after the rider pans away it sits on the rider's
     * spot on the map, turned to their heading.
     */
    private void placeArrow(boolean show) {
        if (!show || bikeMode) { if (arrow.getVisibility() != View.GONE) arrow.setVisibility(View.GONE); return; }
        float x, y;
        if (follow) {
            int w = mapView.getWidth(), h = mapView.getHeight(); float left = lay.landscape ? lay.panelW : 0, top = lay.landscape ? h * 0.3f : h * 0.42f;
            x = left + (w - left) / 2f; y = top + (h - top) / 2f; arrow.setRotation(0); arrow.setRotationX(38);
        } else {
            CameraPosition c = map.getCameraPosition(); android.graphics.PointF p = map.getProjection().toScreenLocation(new LatLng(shownLat, shownLon));
            x = p.x; y = p.y; arrow.setRotation((float)(shownBearing - c.bearing)); arrow.setRotationX((float)c.tilt);
        }
        arrow.setX(x - arrow.getWidth() / 2f); arrow.setY(y - arrow.getHeight() / 2f);
        if (arrow.getVisibility() != View.VISIBLE) arrow.setVisibility(View.VISIBLE);
    }
    private double followedLat, followedLon, followedZoom; private float followedBearing; private int followedH;
    private void follow() {
        int h = mapView.getHeight(); double zoom = s.remaining < 600 ? 17.4 : 16.8;
        // Called every frame: while the rider is stopped the camera is already there, and moving it again would still cost a camera pass.
        if (shownLat == followedLat && shownLon == followedLon && shownBearing == followedBearing && zoom == followedZoom && h == followedH) return;
        followedLat = shownLat; followedLon = shownLon; followedBearing = shownBearing; followedZoom = zoom; followedH = h;
        CameraPosition pos = new CameraPosition.Builder().target(new LatLng(shownLat, shownLon)).bearing(shownBearing).tilt(52)
            .zoom(zoom).padding(lay.landscape ? lay.panelW : 0, lay.landscape ? h * 0.3 : h * 0.42, 0, 0).build();
        map.moveCamera(CameraUpdateFactory.newCameraPosition(pos));
    }

    // ---------------------------------------------------------------- bike mode
    // While the bike display shows the directions, the phone can rest: a plain dark screen with the next turn, the
    // phone map hidden so it stops drawing, the screen dimmed and allowed to sleep. Tap to bring the map back.
    private FrameLayout bikeView; private ImageView bikeIcon; private TextView bikeHead, bikeDist, bikeStreet, bikeEta, bikeEnd; private boolean bikeMode; private float savedBrightness = -1;
    private final Runnable autoBikeMode = this::autoBikeMode;
    private void autoBikeMode() { if (host.riding() && s.active && StreamService.navigationActive && a.getSharedPreferences("ui", 0).getBoolean("bikemode", true)) enterBikeMode(); }
    /** Fall asleep 15 s after the last touch, once the bike display is live. */
    void armBikeMode() { ui.removeCallbacks(autoBikeMode); if (!bikeMode) ui.postDelayed(autoBikeMode, 15000); }
    void onUserInteraction(boolean riding) { if (riding && !bikeMode) armBikeMode(); }
    private void buildBikeMode(FrameLayout root) {
        // Its own kit on the night palette: the app's kit recolours its views on every theme change (sunrise mid-ride).
        Gabi.Kit nk = new Gabi.Kit(a, new Gabi.Themer(Gabi.NIGHT));
        // Always light text on black, whatever the map theme: this screen is meant to be dark.
        bikeView = new FrameLayout(a); bikeView.setBackgroundColor(0xFF000000); bikeView.setVisibility(View.GONE); bikeView.setElevation(nk.dp(60));
        LinearLayout col = nk.column(8); col.setGravity(Gravity.CENTER_HORIZONTAL);
        bikeHead = nk.text("", 14, 650, MUTED); bikeHead.setTextColor(0xFF8494A4); bikeHead.setGravity(Gravity.CENTER); col.addView(bikeHead);
        FrameLayout tile = new FrameLayout(a); tile.setBackground(Gabi.round(0xFFFFB020, nk.dp(26)));
        bikeIcon = nk.icon(IconDrawable.STRAIGHT, 56, ON_ACCENT); tile.addView(bikeIcon, new FrameLayout.LayoutParams(nk.dp(56), nk.dp(56), Gravity.CENTER));
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(nk.dp(96), nk.dp(96)); tp.topMargin = nk.dp(10); col.addView(tile, tp);
        bikeDist = nk.num("", 40, 800, INK); bikeDist.setTextColor(0xFFFFFFFF); bikeDist.setGravity(Gravity.CENTER); col.addView(bikeDist);
        bikeStreet = nk.text("", 17, 650, INK_SOFT); bikeStreet.setTextColor(0xFFC9D3DC); bikeStreet.setGravity(Gravity.CENTER); bikeStreet.setMaxLines(2); col.addView(bikeStreet);
        bikeEta = nk.num("", 14.5f, 600, MUTED); bikeEta.setTextColor(0xFF8494A4); bikeEta.setGravity(Gravity.CENTER); col.addView(bikeEta);
        LinearLayout actions = nk.row(10);
        TextView show = nk.pill("Show map", 750, null, WHITE, this::leaveBikeMode); show.setBackground(Gabi.round(0xFF1B242E, nk.dp(26)));
        actions.addView(show, new LinearLayout.LayoutParams(0, -2, 1));
        bikeEnd = nk.pill("End", 800, null, WHITE, () -> { onEnd(); bikeEnd.setText(endBtn.getText()); }); bikeEnd.setBackground(Gabi.round(0xFF5A1B1E, nk.dp(26)));
        actions.addView(bikeEnd, new LinearLayout.LayoutParams(0, -2, 1));
        // The buttons sit right under the directions, so nothing overlaps in landscape.
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(Math.min(nk.dp(460), a.getResources().getDisplayMetrics().widthPixels - nk.dp(40)), -2); ap.topMargin = nk.dp(22); col.addView(actions, ap);
        FrameLayout.LayoutParams cl = new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER); cl.leftMargin = cl.rightMargin = nk.dp(20);
        bikeView.addView(col, cl);
        bikeView.setOnClickListener(v -> leaveBikeMode());
        root.addView(bikeView, new FrameLayout.LayoutParams(-1, -1));
    }
    void enterBikeMode() {
        if (bikeMode || !host.riding() || !s.active) return;
        bikeMode = true; ui.removeCallbacks(autoBikeMode); rideFrames = false; placeArrow(false);
        paintBikeMode();
        bikeView.setAlpha(0f); bikeView.setVisibility(View.VISIBLE); bikeView.animate().alpha(1f).setDuration(400).withEndAction(() -> { if (bikeMode) { mapView.setVisibility(View.INVISIBLE); host.mapHidden(true); } }).start();
        Window w = a.getWindow(); WindowManager.LayoutParams lp = w.getAttributes(); savedBrightness = lp.screenBrightness; lp.screenBrightness = 0.05f; w.setAttributes(lp);
        // OPPO, OnePlus and realme close apps soon after the screen turns off (logs of 1 Nov: the screen was on 9% of the
        // ride when the phone closed Daanvia), so there the dark resting screen stays on. Elsewhere it may turn off.
        if (KeepAlive.keepScreenOn()) w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else w.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }
    private void leaveBikeMode() {
        if (!bikeMode) return;
        bikeMode = false; host.mapHidden(false); mapView.setVisibility(View.VISIBLE);
        bikeView.animate().alpha(0f).setDuration(250).withEndAction(() -> { if (!bikeMode) bikeView.setVisibility(View.GONE); }).start();
        Window w = a.getWindow(); WindowManager.LayoutParams lp = w.getAttributes(); lp.screenBrightness = savedBrightness; w.setAttributes(lp);
        if (host.riding() && s.active) { w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); host.puckStale(); startFrames(); armBikeMode(); }
    }
    /** The resting screen's heading: never says the bike has the directions when it doesn't. */
    static String restTitle(boolean onBike, boolean usesBike) {
        return onBike ? "Directions are on your bike display" : usesBike ? "Bike display not connected" : "Next turn";
    }
    private void paintBikeMode() {
        String title = restTitle(StreamService.navigationActive, BikeUse.ready(a));
        if (!title.contentEquals(bikeHead.getText())) bikeHead.setText(title);
        int onAccent = k.t.palette.onAccent;
        TurnCard card = TurnCard.of(s.maneuvers, s.maneuver, s.instruction, s.destination);
        icon(bikeIcon, card.icon, onAccent, 2.6f);
        bikeDist.setText(card.arriving ? "Arriving" : Gabi.distance(s.distanceToTurn));
        bikeStreet.setText(card.street);
        bikeEta.setText(Gabi.minutes(s.seconds) + " · " + Gabi.distance(s.remaining) + " · arrive " + Gabi.clock(s.seconds));
        if (!endArmed) bikeEnd.setText(card.arriving ? "Finish" : "End");
    }
}
