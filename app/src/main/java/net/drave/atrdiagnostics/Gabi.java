package net.drave.atrdiagnostics;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.drawable.*;
import android.text.TextUtils;
import android.view.*;
import android.view.animation.PathInterpolator;
import android.widget.*;
import java.util.*;

/** Gabi design system: palettes, type, shapes and the small view kit every screen is built from. */
public final class Gabi {
    private Gabi() {}

    public static final class Palette {
        public final boolean night;
        public final int bg, glass, glassStrong, stroke, ink, inkSoft, muted, accent, onAccent, accentSoft, danger, dangerSoft, ok, okSoft, chip, scrim;
        Palette(boolean night, int bg, int glass, int glassStrong, int stroke, int ink, int inkSoft, int muted, int accent, int onAccent, int accentSoft, int danger, int dangerSoft, int ok, int okSoft, int chip, int scrim) {
            this.night = night; this.bg = bg; this.glass = glass; this.glassStrong = glassStrong; this.stroke = stroke; this.ink = ink; this.inkSoft = inkSoft; this.muted = muted;
            this.accent = accent; this.onAccent = onAccent; this.accentSoft = accentSoft; this.danger = danger; this.dangerSoft = dangerSoft; this.ok = ok; this.okSoft = okSoft; this.chip = chip; this.scrim = scrim;
        }
    }

    public static final Palette NIGHT = new Palette(true,
        0xFF0E151C, 0xEB151E28, 0xF7121A22, 0x17FFFFFF, 0xFFF2F4F6, 0xFFC9D3DC, 0xFF8494A4,
        0xFFFFB020, 0xFF1A1203, 0x26FFB020, 0xFFE5484D, 0x33E5484D, 0xFF3DDC97, 0x263DDC97, 0x12FFFFFF, 0xE60A0F14);
    public static final Palette DAY = new Palette(false,
        0xFFEEEDE7, 0xF5FFFFFF, 0xFCFFFFFF, 0x14101820, 0xFF121A21, 0xFF33414F, 0xFF6B7885,
        0xFFF5A300, 0xFF1A1203, 0x2EF5A300, 0xFFD92D20, 0x1FD92D20, 0xFF12A150, 0x2212A150, 0x0D101820, 0xF0F4F5F1);

    public static final String THEME_AUTO = "auto", THEME_DAY = "day", THEME_NIGHT = "night";
    public static String themeSetting(Context c) { return c.getSharedPreferences("ui", 0).getString("theme", THEME_AUTO); }
    public static void setThemeSetting(Context c, String v) { c.getSharedPreferences("ui", 0).edit().putString("theme", v).apply(); }

    /** Auto follows the sun at the rider's position, or the phone's dark mode before the first fix. */
    public static Palette resolve(Context c, double lat, double lon, boolean haveLocation) {
        String mode = themeSetting(c);
        if (THEME_DAY.equals(mode)) return DAY;
        if (THEME_NIGHT.equals(mode)) return NIGHT;
        if (haveLocation) return SunClock.isNight(lat, lon, System.currentTimeMillis()) ? NIGHT : DAY;
        // No fix yet: the last place the rider was (or looked at the map) has the same sky, so the look doesn't flip on the first fix.
        android.content.SharedPreferences u = c.getSharedPreferences("ui", 0);
        String at = u.contains("fix_lat") ? "fix" : u.contains("cam_lat") ? "cam" : null;
        if (at != null) return SunClock.isNight(u.getFloat(at + "_lat", 0), u.getFloat(at + "_lon", 0), System.currentTimeMillis()) ? NIGHT : DAY;
        int ui = c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return ui == Configuration.UI_MODE_NIGHT_NO ? DAY : NIGHT;
    }

    // ---------------------------------------------------------------- type
    private static final Map<Integer, Typeface> FACES = new HashMap<>();
    public static synchronized Typeface font(Context c, int weight) {
        Typeface t = FACES.get(weight);
        if (t != null) return t;
        try { t = new Typeface.Builder(c.getAssets(), "fonts/Figtree.ttf").setFontVariationSettings("'wght' " + weight).build(); }
        catch (Exception e) { t = null; }
        if (t == null) t = Typeface.create(Typeface.SANS_SERIF, weight, false);
        FACES.put(weight, t);
        return t;
    }

    public static final android.view.animation.Interpolator EASE_OUT = new PathInterpolator(0.16f, 1f, 0.3f, 1f);
    public static final android.view.animation.Interpolator EASE_IN_OUT = new PathInterpolator(0.65f, 0f, 0.35f, 1f);

    /** Draw behind the system bars on every supported Android version. */
    public static void edgeToEdge(android.view.Window w) {
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(w, false); w.setStatusBarColor(0); w.setNavigationBarColor(0);
        w.setNavigationBarContrastEnforced(false);
    }
    public static void barIcons(android.view.Window w, Palette p) {
        androidx.core.view.WindowInsetsControllerCompat c = androidx.core.view.WindowCompat.getInsetsController(w, w.getDecorView());
        c.setAppearanceLightStatusBars(!p.night); c.setAppearanceLightNavigationBars(!p.night);
    }
    /** Listen for system bar (and optionally keyboard) insets as left, top, right, bottom, ime. */
    public interface InsetSink { void apply(int left, int top, int right, int bottom, int ime); }
    public static void insets(View v, InsetSink sink) {
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(v, (view, in) -> {
            androidx.core.graphics.Insets b = in.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars());
            androidx.core.graphics.Insets ime = in.getInsets(androidx.core.view.WindowInsetsCompat.Type.ime());
            sink.apply(b.left, b.top, b.right, b.bottom, ime.bottom); return in;
        });
    }

    public static int dp(Context c, float v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }

    // ---------------------------------------------------------------- theming
    /** Every themed view registers how it paints itself; switching palette replays the list. */
    public static final class Themer {
        public interface Paint { void apply(Palette p); }
        private final List<Paint> list = new ArrayList<>();
        public Palette palette;
        public Themer(Palette p) { palette = p; }
        public void add(Paint p) { list.add(p); p.apply(palette); }
        /** Forget every listener: for a part of the screen that is rebuilt from scratch (see RouteChoicesView). */
        public void clear() { list.clear(); }
        /** A themer following this one, for a part of the screen rebuilt from scratch: cleared at each rebuild, so this list doesn't grow with it. */
        public Themer child() { Themer t = new Themer(palette); add(t::set); return t; }
        public boolean set(Palette p) { if (p == palette) return false; palette = p; for (Paint x : list) x.apply(p); return true; }
    }

    public static GradientDrawable round(int color, float radius) {
        GradientDrawable d = new GradientDrawable(); d.setColor(color); d.setCornerRadius(radius); return d;
    }
    public static GradientDrawable round(int color, float radius, int stroke, int strokeWidth) {
        GradientDrawable d = round(color, radius); if (strokeWidth > 0) d.setStroke(strokeWidth, stroke); return d;
    }

    // ---------------------------------------------------------------- view kit
    public static final class Kit {
        public final Context c; public final Themer t;
        public Kit(Context c, Themer t) { this.c = c; this.t = t; }
        public int dp(float v) { return Gabi.dp(c, v); }

        public TextView text(CharSequence s, float sp, int weight, Role role) {
            // Big numbers keep the font's top padding: without it, phones with larger system font sizes clipped the tops of the digits.
            TextView v = new TextView(c); v.setText(s); v.setTextSize(sp); v.setTypeface(font(c, weight)); v.setIncludeFontPadding(sp >= 26);
            v.setLineSpacing(0, 1.12f);
            t.add(p -> v.setTextColor(role.color(p)));
            return v;
        }
        public TextView num(CharSequence s, float sp, int weight, Role role) { TextView v = text(s, sp, weight, role); v.setFontFeatureSettings("tnum"); return v; }
        public TextView single(TextView v) { v.setSingleLine(); v.setEllipsize(TextUtils.TruncateAt.END); return v; }

        public ImageView icon(int type, float size, Role role) {
            ImageView v = new ImageView(c); IconDrawable d = new IconDrawable(type, 0); v.setImageDrawable(d);
            t.add(p -> d.setColor(role.color(p)));
            v.setLayoutParams(new LinearLayout.LayoutParams(dp(size), dp(size)));
            return v;
        }

        /** Floating translucent panel. Real backdrop blur is not available for map surfaces, so the panel is a dense tint with a hairline edge. */
        public void glass(View v, float radius) {
            float r = dp(radius);
            t.add(p -> v.setBackground(round(p.glass, r, p.stroke, dp(1))));
            v.setElevation(dp(10)); v.setOutlineSpotShadowColor(0x66000000); v.setOutlineAmbientShadowColor(0x33000000);
        }
        public void fill(View v, float radius, Role role) { float r = dp(radius); t.add(p -> v.setBackground(round(role.color(p), r))); }

        public LinearLayout row(int gap) { LinearLayout l = new LinearLayout(c); l.setOrientation(LinearLayout.HORIZONTAL); l.setGravity(Gravity.CENTER_VERTICAL); if (gap > 0) l.setDividerDrawable(space(gap, 1)); l.setShowDividers(gap > 0 ? LinearLayout.SHOW_DIVIDER_MIDDLE : 0); return l; }
        public LinearLayout column(int gap) { LinearLayout l = new LinearLayout(c); l.setOrientation(LinearLayout.VERTICAL); if (gap > 0) { l.setDividerDrawable(space(1, gap)); l.setShowDividers(LinearLayout.SHOW_DIVIDER_MIDDLE); } return l; }
        private Drawable space(int w, int h) { GradientDrawable d = new GradientDrawable(); d.setSize(dp(w), dp(h)); d.setColor(0); return d; }

        public TextView primary(String label, Runnable action) {
            TextView b = text(label, 16, 800, Role.ON_ACCENT); b.setGravity(Gravity.CENTER); b.setMinHeight(dp(56));
            t.add(p -> b.setBackground(ripple(p, round(p.accent, dp(28)), dp(28))));
            press(b, action); return b;
        }
        public TextView ghost(String label, Runnable action) {
            TextView b = text(label, 15, 700, Role.INK); b.setGravity(Gravity.CENTER); b.setMinHeight(dp(52)); b.setPadding(dp(18), 0, dp(18), 0);
            t.add(p -> b.setBackground(ripple(p, round(p.chip, dp(26)), dp(26))));
            press(b, action); return b;
        }
        public FrameLayout circle(int iconType, float size, Role bg, Role fg, Runnable action) {
            FrameLayout f = new FrameLayout(c);
            ImageView i = icon(iconType, size * 0.42f, fg);
            f.addView(i, new FrameLayout.LayoutParams(dp(size * 0.42f), dp(size * 0.42f), Gravity.CENTER));
            if (bg == Role.GLASS) glass(f, size / 2); else fill(f, size / 2, bg);
            f.setLayoutParams(new LinearLayout.LayoutParams(dp(size), dp(size)));
            f.setContentDescription(actionLabel(iconType));
            press(f, action); return f;
        }
        /** A 52 dp rounded button with a short bold label (the ride screen's End and Blocked); a null {@code bg} leaves the background to the caller. */
        public TextView pill(String label, int weight, Role bg, Role fg, Runnable action) {
            TextView b = text(label, 15, weight, fg); b.setGravity(Gravity.CENTER); b.setMinHeight(dp(52));
            if (bg != null) t.add(p -> b.setBackground(round(bg.color(p), dp(26))));
            press(b, action); return b;
        }
        public TextView chip(String label, Role bg, Role fg) {
            TextView v = text(label, 12, 700, fg); v.setPadding(dp(10), dp(6), dp(10), dp(6)); v.setGravity(Gravity.CENTER_VERTICAL);
            t.add(p -> v.setBackground(round(bg.color(p), dp(99))));
            return v;
        }
        public View grab() {
            View g = new View(c); fill(g, 2, Role.GRAB);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(38), dp(4)); lp.gravity = Gravity.CENTER_HORIZONTAL; lp.bottomMargin = dp(12); g.setLayoutParams(lp); return g;
        }
        /** Small ⓘ that explains something in plain words when tapped, instead of putting the detail on screen. */
        public FrameLayout info(String explanation) { return info(() -> explanation); }
        /** The same, with words that are worked out when it is tapped. */
        public FrameLayout info(java.util.function.Supplier<String> explanation) {
            FrameLayout f = new FrameLayout(c); ImageView i = icon(IconDrawable.INFO, 18, Role.MUTED);
            f.addView(i, new FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER));
            f.setLayoutParams(new LinearLayout.LayoutParams(dp(36), dp(36)));
            f.setContentDescription("More information");
            press(f, () -> tip(f, explanation.get())); return f;
        }
        /** Glass bubble under (or above) the anchor; any tap closes it. */
        public void tip(View anchor, String text) {
            ViewGroup root = (ViewGroup)anchor.getRootView();
            FrameLayout scrim = new FrameLayout(c); scrim.setClickable(true); scrim.setElevation(dp(40));
            TextView bubble = text(text, 14, 550, Role.INK); bubble.setLineSpacing(0, 1.25f); bubble.setPadding(dp(16), dp(14), dp(16), dp(14));
            // Painted once for the palette of the moment: a bubble lives seconds, and a theme listener would keep it for the screen's lifetime.
            bubble.setBackground(round(t.palette.night ? 0xFF1E2935 : 0xFFFFFFFF, dp(18), t.palette.stroke, dp(1))); bubble.setElevation(dp(16));
            int width = Math.min(root.getWidth() - dp(32), dp(320));
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(width, -2);
            int[] at = new int[2]; anchor.getLocationInWindow(at);
            lp.leftMargin = Math.max(dp(16), Math.min(at[0] + anchor.getWidth() / 2 - width / 2, root.getWidth() - width - dp(16)));
            scrim.addView(bubble, lp);
            root.addView(scrim, new ViewGroup.LayoutParams(-1, -1));
            bubble.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED);
            boolean below = at[1] + anchor.getHeight() + bubble.getMeasuredHeight() + dp(24) < root.getHeight();
            lp.topMargin = below ? at[1] + anchor.getHeight() + dp(4) : Math.max(dp(24), at[1] - bubble.getMeasuredHeight() - dp(4));
            bubble.setAlpha(0f); bubble.setScaleX(0.92f); bubble.setScaleY(0.92f); bubble.setPivotY(below ? 0 : bubble.getMeasuredHeight());
            bubble.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(260).setInterpolator(EASE_OUT).start();
            scrim.setOnClickListener(v -> bubble.animate().alpha(0f).setDuration(140).withEndAction(() -> root.removeView(scrim)).start());
        }
        public TextView label(String s) { TextView v = text(s.toUpperCase(Locale.US), 11.5f, 700, Role.MUTED); v.setLetterSpacing(0.1f); return v; }

        /** Icon bubble + title/subtitle + trailing text, the list row used everywhere. */
        public LinearLayout listRow(int iconType, CharSequence title, CharSequence sub, CharSequence trail, Runnable action) {
            LinearLayout r = row(12); r.setPadding(0, dp(9), 0, dp(9)); r.setMinimumHeight(dp(56));
            FrameLayout bub = new FrameLayout(c); fill(bub, 12, Role.CHIP);
            ImageView i = icon(iconType, 18, Role.MUTED); bub.addView(i, new FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER));
            r.addView(bub, new LinearLayout.LayoutParams(dp(38), dp(38)));
            LinearLayout col = column(2);
            TextView a = single(text(title, 15, 600, Role.INK)); col.addView(a);
            if (sub != null) col.addView(single(text(sub, 12, 500, Role.MUTED)));
            r.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
            if (trail != null) r.addView(num(trail, 12.5f, 600, Role.MUTED));
            if (action != null) press(r, action);
            return r;
        }

        /** A 34 dp button at the end of a settings row; a null {@code bg} is just the word. */
        public TextView mini(String label, Role bg, Role fg, Runnable action) {
            TextView b = text(label, 13, 700, fg); b.setGravity(Gravity.CENTER); b.setMaxLines(1); b.setMinHeight(dp(34));
            int side = dp(bg == null ? 4 : 14); b.setPadding(side, 0, side, 0);
            if (bg != null) t.add(p -> b.setBackground(ripple(p, round(bg.color(p), dp(17)), dp(17))));
            press(b, action); return b;
        }
        /** A solid card of rows with a hairline between them. */
        public LinearLayout lines() {
            LinearLayout l = column(0); l.setShowDividers(LinearLayout.SHOW_DIVIDER_MIDDLE);
            t.add(p -> { GradientDrawable d = new GradientDrawable(); d.setSize(dp(1), dp(1)); d.setColor(p.stroke); l.setDividerDrawable(d); });
            return l;
        }
        /** A name with its ⓘ right after it. A long name, or large system text, wraps instead of pushing the ⓘ out. */
        public LinearLayout named(TextView name, FrameLayout info) {
            LinearLayout r = new LinearLayout(c) {
                @Override protected void onMeasure(int w, int h) { if (MeasureSpec.getMode(w) != MeasureSpec.UNSPECIFIED) name.setMaxWidth(Math.max(0, MeasureSpec.getSize(w) - dp(30))); super.onMeasure(w, h); }
            };
            r.setGravity(Gravity.CENTER_VERTICAL); r.addView(name);
            // The ⓘ keeps its 30 dp to tap without making the row taller than its words.
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(30), dp(30)); lp.topMargin = lp.bottomMargin = -dp(6); r.addView(info, lp); r.setClipChildren(false);
            return r;
        }
        /** A settings row: icon, name (with an optional ⓘ), a second line, and buttons or a switch at its end. */
        public Line line(int iconType, CharSequence title, FrameLayout info, CharSequence sub, Runnable action, View... end) {
            Line l = new Line(); LinearLayout r = l.row = row(12); r.setPadding(0, dp(9), 0, dp(9)); r.setMinimumHeight(dp(58)); r.setClipChildren(false);
            l.tile = new FrameLayout(c); l.icon = icon(iconType, 18, Role.MUTED); l.tile.addView(l.icon, new FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER)); fill(l.tile, 12, Role.CHIP);
            r.addView(l.tile, new LinearLayout.LayoutParams(dp(38), dp(38)));
            LinearLayout col = column(1); col.setClipChildren(false); l.title = text(title, 15, 600, Role.INK); col.addView(info == null ? l.title : named(l.title, info));
            l.sub = text(sub, 12, 500, Role.MUTED); col.addView(l.sub); if (sub == null) l.sub.setVisibility(View.GONE);
            r.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
            if (end.length == 1) r.addView(end[0]); else if (end.length > 1) { LinearLayout e = row(6); for (View v : end) e.addView(v); r.addView(e); }
            if (action != null) press(r, action);
            return l;
        }
        /** The arrow at the end of a row that opens another screen. */
        public ImageView opens() { return icon(IconDrawable.CHEVRON, 16, Role.MUTED); }
        /** Paint a row's icon as the thing to notice (accent) or like the others. */
        public void hot(Line l) { t.add(p -> { l.tile.setBackground(round(p.accentSoft, dp(12))); ((IconDrawable)l.icon.getDrawable()).setColor(p.accent); }); }

        /**
         * On/off switch for an option that is simply on or off (a segmented On | Off read like two choices). The thumb
         * slides; screen readers hear a switch and its state.
         */
        public FrameLayout toggle(boolean on, java.util.function.Consumer<Boolean> change) {
            FrameLayout track = new FrameLayout(c); boolean[] state = {on};
            View thumb = new View(c); GradientDrawable dot = new GradientDrawable(); dot.setShape(GradientDrawable.OVAL); dot.setColor(0xFFFFFFFF); dot.setStroke(dp(1), 0x1F000000);
            thumb.setBackground(dot); thumb.setElevation(dp(1)); thumb.setTranslationX(on ? dp(23) : dp(3));
            track.addView(thumb, new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER_VERTICAL | Gravity.START));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(48), dp(28)); lp.leftMargin = dp(6); track.setLayoutParams(lp);
            t.add(p -> track.setBackground(state[0] ? round(p.accent, dp(14)) : round(p.chip, dp(14), p.stroke, dp(1))));
            track.setAccessibilityDelegate(new View.AccessibilityDelegate() {
                public void onInitializeAccessibilityNodeInfo(View host, android.view.accessibility.AccessibilityNodeInfo info) {
                    super.onInitializeAccessibilityNodeInfo(host, info); info.setClassName(Switch.class.getName()); info.setCheckable(true); info.setChecked(state[0]);
                }
            });
            press(track, () -> {
                state[0] = !state[0];
                thumb.animate().translationX(state[0] ? dp(23) : dp(3)).setDuration(180).setInterpolator(EASE_OUT).start();
                track.setBackground(state[0] ? round(t.palette.accent, dp(14)) : round(t.palette.chip, dp(14), t.palette.stroke, dp(1)));
                change.accept(state[0]);
            });
            return track;
        }

        /** Two or three options, one selected; the selection slides. */
        public LinearLayout segmented(String[] options, int selected, java.util.function.IntConsumer pick) { return segmented(options, selected, false, pick); }
        /** {@code small}: 34 dp high instead of 42, for the settings pages. */
        public LinearLayout segmented(String[] options, int selected, boolean small, java.util.function.IntConsumer pick) {
            int pad = dp(small ? 3 : 4); LinearLayout r = row(small ? 0 : 4); r.setPadding(pad, pad, pad, pad); fill(r, small ? 14 : 16, Role.CHIP);
            TextView[] views = new TextView[options.length]; int[] sel = {selected};
            for (int i = 0; i < options.length; i++) {
                final int n = i; TextView v = text(options[i], small ? 13 : 13.5f, 700, Role.INK_SOFT); v.setGravity(Gravity.CENTER); v.setMinHeight(dp(small ? 34 : 42)); views[i] = v;
                r.addView(v, new LinearLayout.LayoutParams(0, -2, 1));
                press(v, () -> { sel[0] = n; paintSeg(views, n, t.palette); pick.accept(n); });
            }
            t.add(p -> paintSeg(views, sel[0], p));
            return r;
        }
        private void paintSeg(TextView[] views, int selected, Palette p) {
            for (int i = 0; i < views.length; i++) {
                boolean on = i == selected;
                views[i].setBackground(on ? round(p.night ? 0x24FFFFFF : 0xFFFFFFFF, dp(12)) : null);
                views[i].setTextColor(on ? p.ink : p.muted);
                if (on && !p.night) views[i].setElevation(dp(1)); else views[i].setElevation(0);
            }
        }

        /** Slider with an accent fill and a white thumb. */
        public SeekBar slider(int max, int value) {
            SeekBar s = new SeekBar(c); s.setMax(max); s.setProgress(value); s.setSplitTrack(false); s.setPadding(dp(10), dp(10), dp(10), dp(10));
            t.add(p -> {
                GradientDrawable track = round(p.chip, dp(3)); GradientDrawable fill = round(p.accent, dp(3));
                LayerDrawable layers = new LayerDrawable(new Drawable[]{track, new ClipDrawable(fill, Gravity.START, ClipDrawable.HORIZONTAL)});
                layers.setId(0, android.R.id.background); layers.setId(1, android.R.id.progress);
                layers.setLayerHeight(0, dp(5)); layers.setLayerHeight(1, dp(5)); layers.setLayerGravity(0, Gravity.CENTER_VERTICAL); layers.setLayerGravity(1, Gravity.CENTER_VERTICAL);
                s.setProgressDrawable(layers);
                GradientDrawable thumb = new GradientDrawable(); thumb.setShape(GradientDrawable.OVAL); thumb.setColor(0xFFFFFFFF); thumb.setSize(dp(20), dp(20)); thumb.setStroke(dp(1), 0x33000000);
                s.setThumb(thumb);
            });
            return s;
        }
    }

    /** The parts of a settings row that change after it is built (Kit.line). */
    public static final class Line { public LinearLayout row; public FrameLayout tile; public ImageView icon; public TextView title, sub;
        /** The second line; null hides it. */
        public void sub(CharSequence s) { sub.setText(s); sub.setVisibility(s == null || s.length() == 0 ? View.GONE : View.VISIBLE); }
    }

    public enum Role {
        INK, INK_SOFT, MUTED, ACCENT, ON_ACCENT, DANGER, OK, CHIP, GLASS, GRAB, ACCENT_SOFT, OK_SOFT, DANGER_SOFT, WHITE;
        public int color(Palette p) {
            switch (this) {
                case INK: return p.ink; case INK_SOFT: return p.inkSoft; case MUTED: return p.muted; case ACCENT: return p.accent; case ON_ACCENT: return p.onAccent;
                case DANGER: return p.danger; case OK: return p.ok; case CHIP: return p.chip; case GLASS: return p.glass; case GRAB: return p.night ? 0x38FFFFFF : 0x2E101820;
                case ACCENT_SOFT: return p.accentSoft; case OK_SOFT: return p.okSoft; case DANGER_SOFT: return p.dangerSoft; default: return 0xFFFFFFFF;
            }
        }
    }

    public static RippleDrawable ripple(Palette p, Drawable content, float radius) {
        return new RippleDrawable(ColorStateList.valueOf(p.night ? 0x33FFFFFF : 0x22000000), content, round(0xFFFFFFFF, radius));
    }

    /** Springy press feedback with a light haptic tick; the action runs on release. */
    private static String actionLabel(int icon) {
        switch(icon){
            case IconDrawable.SEARCH:return "Search places";
            case IconDrawable.LOC:return "Find my location";
            case IconDrawable.CLOSE:return "Close";
            case IconDrawable.MORE:return "More options";
            case IconDrawable.BACK:return "Back";
            case IconDrawable.STAR:return "Save place";
            case IconDrawable.STAR_FILLED:return "Remove saved place";
            case IconDrawable.GEAR:case IconDrawable.TOOLS:return "Open settings";
            case IconDrawable.BIKE:case IconDrawable.TFT:return "Bike display";
            case IconDrawable.VOICE:return "Mute voice directions";
            case IconDrawable.MUTE:return "Enable voice directions";
            case IconDrawable.MOON:return "Rest phone screen";
            case IconDrawable.COMPASS:return "Point map north";
            case IconDrawable.MIRROR:return "Mirror phone to bike display";
            case IconDrawable.PLAY:return "Start";
            case IconDrawable.DOWNLOAD:return "Download map";
            case IconDrawable.SHARE:return "Share";
            case IconDrawable.CHECK:return "Confirm";
            case IconDrawable.PARK:return "Parking details";
            case IconDrawable.MAP:return "Show map";
            case IconDrawable.INFO:return "More information";
            case IconDrawable.PIN:case IconDrawable.FLAG:return "Choose destination";
            case IconDrawable.CHEVRON:return "Open details";
            default:return "Open details";
        }
    }

    public static void press(View v, Runnable action) {
        v.setClickable(true); v.setFocusable(true);
        v.setOnTouchListener((view, e) -> {
            if (!view.isEnabled()) return false;
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) view.animate().scaleX(0.96f).scaleY(0.96f).setDuration(90).setInterpolator(EASE_OUT).start();
            else if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL)
                view.animate().scaleX(1f).scaleY(1f).setDuration(320).setInterpolator(new android.view.animation.OvershootInterpolator(2.2f)).start();
            return false;
        });
        if (action != null) v.setOnClickListener(x -> { x.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK); action.run(); });
    }

    /** Fade and lift a view in (or out) with the house easing. */
    public static void show(View v, boolean visible) { show(v, visible, 0); }
    public static void show(View v, boolean visible, float lift) {
        if (visible) {
            // Cancel first: a hide begun this same frame still reads fully visible, and its end action would hide the
            // view after this returned (the map's search bar vanished after the area picker opened and closed at once).
            v.animate().cancel();
            if (v.getVisibility() == View.VISIBLE && v.getAlpha() == 1f) return;
            if (v.getVisibility() != View.VISIBLE) { v.setAlpha(0f); v.setTranslationY(lift); v.setVisibility(View.VISIBLE); }
            v.animate().alpha(1f).translationY(0).setDuration(380).setInterpolator(EASE_OUT).withEndAction(null).start();
        } else {
            if (v.getVisibility() != View.VISIBLE) return;
            v.animate().cancel();
            v.animate().alpha(0f).translationY(lift).setDuration(200).setInterpolator(EASE_IN_OUT).withEndAction(() -> v.setVisibility(View.GONE)).start();
        }
    }

    /** Short horizontal shake for a refused action. */
    public static void shake(View v) {
        android.animation.ObjectAnimator a = android.animation.ObjectAnimator.ofFloat(v, View.TRANSLATION_X, 0, 14, -12, 9, -6, 3, 0);
        a.setDuration(420); a.start(); v.performHapticFeedback(HapticFeedbackConstants.REJECT);
    }

    public static String distance(double meters) {
        if (meters < 1000) return Math.max(0, Math.round(meters / 10) * 10) + " m";
        return String.format(Locale.US, meters < 10000 ? "%.1f km" : "%.0f km", meters / 1000);
    }
    /** The rider's speed as the ride screens show it, "42 km/h". */
    public static String speed(float metersPerSecond) { return Math.round(metersPerSecond * 3.6f) + " km/h"; }
    public static String minutes(double seconds) {
        long m = Math.max(1, Math.round(seconds / 60));
        return m < 60 ? m + " min" : (m / 60) + " h " + (m % 60) + " min";
    }
    public static String clock(double secondsFromNow) {
        return CLOCK.get().format(new Date(System.currentTimeMillis() + Math.round(secondsFromNow * 1000)));
    }
    // One formatter per thread (they aren't thread-safe): building one parses the pattern and loads locale data each time.
    private static final ThreadLocal<java.text.SimpleDateFormat> CLOCK = ThreadLocal.withInitial(() -> new java.text.SimpleDateFormat("h:mm a", Locale.US));
}
