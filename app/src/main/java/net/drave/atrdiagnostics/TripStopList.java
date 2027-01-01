package net.drave.atrdiagnostics;

import android.annotation.SuppressLint;
import android.graphics.Rect;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import static net.drave.atrdiagnostics.Gabi.Role.*;

/**
 * A trip's stops from top to bottom, with the road between them: when the rider reaches each one, and how long and far it
 * is from the one before. A stop is dragged by its handle, or held anywhere, to another place in the trip; tapping it
 * shows the same as buttons.
 */
@SuppressLint("ViewConstructor")
final class TripStopList extends LinearLayout {
    interface Host {
        /** The stop at {@code from} goes to {@code to}. */
        void move(int from, int to);
        void remove(int at);
    }
    private static final int ROW = 46, LEG = 26;
    private final Gabi.Kit k; private final Gabi.Themer theme; private final Host host; private final ScrollView scroll;
    private final List<View> blocks = new ArrayList<>(), grips = new ArrayList<>(); private final List<TextView> times = new ArrayList<>(), legs = new ArrayList<>(); private TextView now;
    private List<TripStop> stops = new ArrayList<>(); private RoutePlan plan; private double pace = 1;
    /** The stop whose buttons show, -1 for none. */
    private int opened = -1;

    TripStopList(Gabi.Kit kit, ScrollView scroll, Host host) {
        super(kit.c); setOrientation(VERTICAL); k = new Gabi.Kit(kit.c, theme = kit.t.child()); this.scroll = scroll; this.host = host;
        setPadding(k.dp(12), k.dp(6), k.dp(4), k.dp(6)); setClipChildren(false); setClipToPadding(false);
    }

    /** Draws the stops. Their times follow with {@link #times}, once the route is worked out. */
    void show(List<TripStop> list) {
        stops = new ArrayList<>(list); plan = null; opened = -1; build();
    }
    /** The route through the stops shown, null while there is none. */
    void times(RoutePlan plan, double pace) { this.plan = plan; this.pace = pace; paintTimes(); }

    private void build() {
        removeAllViews(); theme.clear(); blocks.clear(); grips.clear(); times.clear(); legs.clear();
        LinearLayout start = k.row(10); start.setMinimumHeight(k.dp(ROW)); start.addView(lane(TripStrip.dot(k, null)));
        start.addView(k.single(k.text("Where you are", 15.5f, 550, INK_SOFT)), new LayoutParams(0, -2, 1));
        now = k.num("", 14, 600, MUTED); start.addView(now); start.addView(new View(getContext()), new LayoutParams(k.dp(40), 1)); addView(start);
        for (int i = 0; i < stops.size(); i++) addView(block(i));
        paintTimes();
    }
    /** The dot's column: every dot and road sits on one line. */
    private FrameLayout lane(View v) {
        FrameLayout f = new FrameLayout(getContext()); f.addView(v, new FrameLayout.LayoutParams(v.getLayoutParams().width, v.getLayoutParams().height, Gravity.CENTER));
        f.setLayoutParams(new LayoutParams(k.dp(26), v.getLayoutParams().height)); return f;
    }
    private View block(int i) {
        TripStop stop = stops.get(i); boolean last = i == stops.size() - 1;
        LinearLayout block = k.column(0); blocks.add(block);
        LinearLayout leg = k.row(10); View road = new View(getContext()); road.setLayoutParams(new LayoutParams(k.dp(3), k.dp(LEG))); TripStrip.road(k, road); leg.addView(lane(road));
        TextView far = k.num("", 13, 550, MUTED); legs.add(far); leg.addView(far, new LayoutParams(0, -2, 1)); block.addView(leg, new LayoutParams(-1, k.dp(LEG)));
        LinearLayout body = k.column(0), row = k.row(10); row.setMinimumHeight(k.dp(ROW)); body.addView(row); block.setClipChildren(false);
        // A little wider than the row on the left, so its highlight goes around the dot.
        LayoutParams bp = new LayoutParams(-1, -2); bp.leftMargin = -k.dp(6); body.setPadding(k.dp(6), 0, 0, 0); block.addView(body, bp);
        row.addView(lane(TripStrip.dot(k, last ? "" : String.valueOf(i + 1))));
        row.addView(k.single(k.text(stop.name, 15.5f, 650, INK)), new LayoutParams(0, -2, 1));
        TextView time = k.num("", 14, 650, INK_SOFT); times.add(time); row.addView(time);
        FrameLayout grip = new FrameLayout(getContext()); grip.addView(k.icon(IconDrawable.GRIP, 18, MUTED), new FrameLayout.LayoutParams(k.dp(18), k.dp(18), Gravity.CENTER));
        // For touch only: a screen reader moves a stop with the buttons that open on a tap.
        grip.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS); grip.setVisibility(stops.size() > 1 ? VISIBLE : INVISIBLE);
        grips.add(grip); row.addView(grip, new LayoutParams(k.dp(40), k.dp(ROW)));
        Gabi.press(row, () -> { opened = opened == i ? -1 : i; build(); });
        row.setOnLongClickListener(v -> begin(i));
        if (i == opened) {
            theme.add(p -> body.setBackground(Gabi.round(p.chip, k.dp(16))));
            LinearLayout acts = k.row(7); acts.setPadding(k.dp(36), 0, 0, k.dp(8));
            if (i > 0) acts.addView(k.mini("Move up", CHIP, INK, () -> host.move(i, i - 1)));
            if (!last) acts.addView(k.mini("Move down", CHIP, INK, () -> host.move(i, i + 1)));
            acts.addView(k.mini("Remove", DANGER_SOFT, DANGER, () -> host.remove(i))); body.addView(acts);
        }
        return block;
    }
    private void paintTimes() {
        if (now == null) return;
        now.setText(Gabi.clock(0)); boolean fits = plan != null && plan.legSeconds.length == stops.size(); double at = 0;
        for (int i = 0; i < stops.size(); i++) {
            if (fits) at += plan.legSeconds[i] * pace;
            times.get(i).setText(fits ? Gabi.clock(at) : ""); legs.get(i).setText(fits ? Gabi.minutes(plan.legSeconds[i] * pace) + " · " + Gabi.distance(plan.legMeters[i]) : "");
        }
    }

    // ---------------------------------------------------------------- dragging
    private int from = -1, to; private boolean dragging; private float downY, fingerY; private int downScroll;
    private boolean begin(int at) {
        if (stops.size() < 2) return false;
        if (opened >= 0) { opened = -1; build(); }  // every stop the same height while one is moved past them
        from = to = at; dragging = true; getParent().requestDisallowInterceptTouchEvent(true);
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        for (TextView t : legs) t.animate().alpha(0).setDuration(120).start(); for (TextView t : times) t.animate().alpha(0).setDuration(120).start();
        View v = blocks.get(at); v.setTranslationZ(k.dp(8)); ((LinearLayout)v).getChildAt(1).setBackground(Gabi.round(k.t.palette.night ? 0xFF24303C : 0xFFF1EFE8, k.dp(16)));
        post(edge); return true;
    }
    private void drag() {
        int step = k.dp(ROW + LEG); float dy = fingerY - downY + scroll.getScrollY() - downScroll;
        dy = Math.max(-from * step, Math.min((stops.size() - 1 - from) * step, dy)); blocks.get(from).setTranslationY(dy);
        int at = from + Math.round(dy / step); if (at == to) return;
        to = at; performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        for (int i = 0; i < blocks.size(); i++) if (i != from) blocks.get(i).animate().translationY(i > from && i <= to ? -step : i < from && i >= to ? step : 0).setDuration(160).setInterpolator(Gabi.EASE_OUT).start();
    }
    private void drop(boolean keep) {
        dragging = false; removeCallbacks(edge); int a = from, b = to; from = -1;
        if (keep && a != b) host.move(a, b); else build();
    }
    /** Near the top or bottom of the screen the page scrolls under the finger. */
    private final Runnable edge = new Runnable() { public void run() {
        if (!dragging) return;
        int[] at = new int[2]; scroll.getLocationOnScreen(at); int by = fingerY < at[1] + k.dp(110) ? -k.dp(5) : fingerY > at[1] + scroll.getHeight() - k.dp(130) ? k.dp(5) : 0;
        if (by != 0) { scroll.scrollBy(0, by); drag(); }
        postOnAnimation(this);
    } };
    private int gripAt(float x, float y) {
        Rect r = new Rect();
        for (int i = 0; i < grips.size(); i++) { View g = grips.get(i); r.set(0, 0, g.getWidth(), g.getHeight()); offsetDescendantRectToMyCoords(g, r); if (r.contains((int)x, (int)y)) return i; }
        return -1;
    }
    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: downY = fingerY = e.getRawY(); downScroll = scroll.getScrollY(); int at = gripAt(e.getX(), e.getY()); return at >= 0 && begin(at);
            case MotionEvent.ACTION_MOVE: if (dragging) fingerY = e.getRawY(); return dragging;
            // Held but never moved: the lift would otherwise end at the stop's own row.
            default: if (!dragging) return false; drop(e.getActionMasked() == MotionEvent.ACTION_UP); return true;
        }
    }
    @SuppressLint("ClickableViewAccessibility") @Override public boolean onTouchEvent(MotionEvent e) {
        if (!dragging) return super.onTouchEvent(e);
        if (e.getActionMasked() == MotionEvent.ACTION_MOVE) { fingerY = e.getRawY(); drag(); }
        else if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) drop(e.getActionMasked() == MotionEvent.ACTION_UP);
        return true;
    }
}
