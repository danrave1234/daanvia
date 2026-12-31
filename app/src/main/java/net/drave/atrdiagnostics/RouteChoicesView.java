package net.drave.atrdiagnostics;

import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.List;
import java.util.function.IntConsumer;
import static net.drave.atrdiagnostics.Gabi.Role.*;

/** The route picker owns its UI; HomeActivity only supplies state and selection actions. The routes stand side by side, leaving room under them for the parking. */
final class RouteChoicesView {
    final LinearLayout view;
    private final Gabi.Kit kit;
    private final IntConsumer choose;
    private List<RoutePlan> shown;
    private int selected = -1;
    private long paceKey;

    private final Gabi.Themer rows; private final Gabi.Kit rowKit;
    RouteChoicesView(Gabi.Kit kit, IntConsumer choose) {
        this.kit = kit; this.choose = choose; view = kit.column(0);
        // Tiles are rebuilt for every new route; their colours follow a theme of their own, cleared each time, so the
        // app's theme list doesn't grow with every route preview.
        rows = new Gabi.Themer(kit.t.palette); kit.t.add(p -> rows.set(p)); rowKit = new Gabi.Kit(kit.c, rows);
        view.setPadding(0, kit.dp(8), 0, 0);
    }

    void render(List<RoutePlan> plans, int index, double pace, boolean busy) {
        view.setVisibility(plans.isEmpty() || busy ? View.GONE : View.VISIBLE);
        if (plans == shown && index == selected && paceKey == Math.round(pace * 100)) return;
        shown = plans; selected = index; paceKey = Math.round(pace * 100);
        view.removeAllViews(); rows.clear();
        if (plans.isEmpty()) return;
        TextView heading = rowKit.text(plans.size() == 1 ? "One route found" : "Choose your route", 12.5f, 700, INK_SOFT);
        heading.setPadding(0, 0, 0, kit.dp(6)); view.addView(heading);
        double fastest = Double.MAX_VALUE;
        for (RoutePlan plan : plans) fastest = Math.min(fastest, plan.seconds);
        String[] names = names(plans); LinearLayout tiles = kit.row(6); tiles.setGravity(android.view.Gravity.FILL_VERTICAL); view.addView(tiles, new LinearLayout.LayoutParams(-1, -2));
        for (int i = 0; i < plans.size(); i++) {
            final int option = i; RoutePlan plan = plans.get(i);
            boolean picked = i == index;
            String time = Gabi.minutes(plan.seconds * pace), length = Gabi.distance(plan.meters), extra = (plan.ferry ? " · ferry" : "") + (plan.toll ? " · toll" : "");
            LinearLayout tile = rowKit.column(0); tile.setPadding(kit.dp(9), kit.dp(8), kit.dp(9), kit.dp(8)); tile.setMinimumHeight(kit.dp(72));
            rows.add(p -> tile.setBackground(Gabi.round(picked ? p.accentSoft : p.chip, kit.dp(14), p.accent, picked ? kit.dp(2) : 0)));
            tile.addView(rowKit.single(rowKit.num(time, 16, 700, picked ? ACCENT : INK)));
            tile.addView(rowKit.single(rowKit.num(length + extra, 13, 500, INK_SOFT)));
            // Two lines: a street's name and which side of the other route it is on both matter for telling them apart.
            TextView name = rowKit.text(brief(names[i]), 12, 500, MUTED); name.setMaxLines(2); name.setEllipsize(android.text.TextUtils.TruncateAt.END); tile.addView(name);
            tile.setContentDescription((picked ? "Selected. " : "Choose ") + "about " + time + ", " + length + extra.replace(" · ", ", ") + ", " + names[i] + (plan.seconds <= fastest + 1 && plans.size() > 1 ? ", quickest estimate" : ""));
            tile.setSelected(picked); Gabi.press(tile, () -> choose.accept(option));
            tiles.addView(tile, new LinearLayout.LayoutParams(0, -1, 1));
        }
    }

    /** "Osmeña Blvd, east": the kind of street shortened, so what tells two routes apart isn't cut off. */
    static String brief(String name) {
        return name.replaceFirst("\\bStreet(?=$|, )", "St").replaceFirst("\\bAvenue(?=$|, )", "Ave").replaceFirst("\\bBoulevard(?=$|, )", "Blvd").replaceFirst("\\bHighway(?=$|, )", "Hwy").replaceFirst("\\bRoad(?=$|, )", "Rd");
    }

    /** What to call each route: its main street, and for routes along the same street also which side of the other it runs. */
    static String[] names(List<RoutePlan> plans) {
        String[] out = new String[plans.size()];
        for (int i = 0; i < out.length; i++) {
            RoutePlan plan = plans.get(i); if (plan.via.isEmpty()) { out[i] = "Route " + (i + 1); continue; }
            int same = 0; double lat = 0, lon = 0;
            for (RoutePlan other : plans) if (other != plan && other.via.equals(plan.via)) { double[] m = middle(other); same++; lat += m[0]; lon += m[1]; }
            out[i] = plan.via + (same == 0 ? "" : ", " + side(middle(plan), new double[]{lat / same, lon / same}));
        }
        return out;
    }
    /** The average of a route's points, each counted for the road it stands for. */
    private static double[] middle(RoutePlan plan) {
        double lat = 0, lon = 0, all = 0;
        for (int i = 1; i < plan.shape.size(); i++) {
            double w = plan.cumulative[i] - plan.cumulative[i - 1]; double[] a = plan.shape.get(i - 1), b = plan.shape.get(i);
            lat += w * (a[0] + b[0]) / 2; lon += w * (a[1] + b[1]) / 2; all += w;
        }
        return all == 0 ? plan.shape.get(0) : new double[]{lat / all, lon / all};
    }
    private static String side(double[] at, double[] other) {
        double north = at[0] - other[0], east = (at[1] - other[1]) * Math.cos(Math.toRadians(at[0]));
        return Math.abs(north) > Math.abs(east) ? north > 0 ? "north" : "south" : east > 0 ? "east" : "west";
    }
}
