package net.drave.atrdiagnostics;

import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.List;
import static net.drave.atrdiagnostics.Gabi.Role.*;

/** The stops of a trip along one line on the route card, each with when the rider gets there. Scrolls sideways when they don't fit. */
final class TripStrip {
    final HorizontalScrollView view; private final LinearLayout line; private final Gabi.Kit k; private final Gabi.Themer theme;
    private RoutePlan shown; private long shownMinute;

    TripStrip(Gabi.Kit kit) {
        k = new Gabi.Kit(kit.c, theme = kit.t.child()); line = k.row(0); line.setGravity(Gravity.TOP);
        view = new HorizontalScrollView(kit.c); view.setHorizontalScrollBarEnabled(false); view.setFillViewport(true); view.setPadding(0, kit.dp(12), 0, 0);
        view.addView(line, new FrameLayout.LayoutParams(-1, -2));
    }
    /** Shows the trip, or nothing for a ride to one place ({@code plan} null or a single leg). */
    void render(List<TripStop> stops, RoutePlan plan, double pace) {
        boolean trip = plan != null && stops.size() > 1 && plan.legSeconds.length == stops.size();
        view.setVisibility(trip ? View.VISIBLE : View.GONE);
        long minute = System.currentTimeMillis() / 60_000;
        if (!trip || plan == shown && minute == shownMinute) return;
        shown = plan; shownMinute = minute; line.removeAllViews(); theme.clear();
        line.addView(column(dot(k, null), false, true, null, null), new LinearLayout.LayoutParams(k.dp(26), -2));
        double at = 0;
        for (int i = 0; i < stops.size(); i++) {
            at += plan.legSeconds[i] * pace; boolean last = i == stops.size() - 1;
            View c = column(dot(k, last ? "" : String.valueOf(i + 1)), true, !last, stops.get(i).name, Gabi.clock(at));
            c.setMinimumWidth(k.dp(84)); line.addView(c, new LinearLayout.LayoutParams(0, -2, 1));
        }
    }
    private View column(View dot, boolean before, boolean after, String name, String time) {
        LinearLayout c = k.column(0);
        FrameLayout top = new FrameLayout(k.c); LinearLayout halves = k.row(0);
        for (boolean on : new boolean[]{before, after}) { View half = new View(k.c); if (on) road(k, half); halves.addView(half, new LinearLayout.LayoutParams(0, k.dp(3), 1)); }
        top.addView(halves, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER)); top.addView(dot, new FrameLayout.LayoutParams(dot.getLayoutParams().width, dot.getLayoutParams().height, Gravity.CENTER));
        c.addView(top, new LinearLayout.LayoutParams(-1, k.dp(26)));
        if (name == null) return c;
        TextView n = k.single(k.text(name, 13.5f, 650, INK)), t = k.single(k.num(time, 12.5f, 600, MUTED));
        for (TextView v : new TextView[]{n, t}) { v.setGravity(Gravity.CENTER_HORIZONTAL); v.setPadding(k.dp(3), k.dp(v == n ? 5 : 1), k.dp(3), 0); c.addView(v, new LinearLayout.LayoutParams(-1, -2)); }
        return c;
    }

    // ---------------------------------------------------------------- drawn the same on the card and in the planner
    /** A stop's dot: its number, a flag for the last one (""), or the rider's own ringed dot (null). Its size is in its layout params. */
    static View dot(Gabi.Kit k, String number) {
        FrameLayout d = new FrameLayout(k.c); int size = k.dp(number == null ? 14 : 26); d.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        k.t.add(p -> d.setBackground(Gabi.round(p.accent, size / 2f, p.night ? 0xFFFFFFFF : 0xFFFFDD99, number == null ? k.dp(3) : 0)));
        if (number != null && number.isEmpty()) d.addView(k.icon(IconDrawable.FLAG, 14, ON_ACCENT), new FrameLayout.LayoutParams(k.dp(14), k.dp(14), Gravity.CENTER));
        else if (number != null) { TextView n = k.num(number, 13, 800, ON_ACCENT); n.setIncludeFontPadding(false); n.setGravity(Gravity.CENTER); d.addView(n, new FrameLayout.LayoutParams(-1, -1)); }
        d.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        return d;
    }
    /** The road between two dots. */
    static void road(Gabi.Kit k, View v) { k.fill(v, 0, ACCENT); v.setAlpha(0.55f); }
}
