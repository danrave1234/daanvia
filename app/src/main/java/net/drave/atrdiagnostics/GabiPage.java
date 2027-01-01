package net.drave.atrdiagnostics;

import android.app.Activity;
import android.graphics.Color;
import android.view.*;
import android.widget.*;

/** Scrolling page scaffold for the secondary screens: edge-to-edge, a back button and a title. */
final class GabiPage {
    final LinearLayout content; final ScrollView scroll; final FrameLayout root;
    /** What the back arrow does: leave the page, unless its owner has something to ask first. */
    Runnable back;
    private final LinearLayout head; private final TextView name; private View dock; private LinearLayout pinned; private final Gabi.Kit k; private final Runnable pad;

    GabiPage(Activity a, Gabi.Kit k, String title) {
        this.k = k; Window w = a.getWindow(); Gabi.edgeToEdge(w);
        k.t.add(p -> Gabi.barIcons(w, p));
        root = new FrameLayout(a); k.t.add(p -> root.setBackgroundColor(p.bg));
        scroll = new ScrollView(a); scroll.setClipToPadding(false); scroll.setVerticalScrollBarEnabled(false);
        // The page keeps focus itself. Otherwise, when a part of the page is rebuilt (the map list, the update row), Android
        // hands focus to the first item on the page and scrolls all the way up to it while the rider is reading further down.
        scroll.setFocusable(true); scroll.setFocusableInTouchMode(true); scroll.setDescendantFocusability(android.view.ViewGroup.FOCUS_BEFORE_DESCENDANTS);
        content = k.column(14); content.setPadding(k.dp(16), 0, k.dp(16), k.dp(24));
        head = k.row(12); head.setPadding(0, k.dp(6), 0, k.dp(6));
        back = a::finish; head.addView(k.circle(IconDrawable.BACK, 44, Gabi.Role.CHIP, Gabi.Role.INK, () -> back.run()));
        head.addView(name = k.text(title, 22, 800, Gabi.Role.INK));
        content.addView(head);
        scroll.addView(content); root.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        // On wide screens (landscape, tablets) the page is a centred column instead of stretching edge to edge.
        int[] in = new int[4];
        pad = () -> { int side = Math.max(0, (root.getWidth() - k.dp(680)) / 2), left = Math.max(k.dp(16) + in[0], side), right = Math.max(k.dp(16) + in[2], side), top = in[1] + k.dp(8);
            if (pinned != null) pinned.setPadding(left, top, right, 0);
            content.setPadding(left, pinned == null ? top : 0, right, in[3] + k.dp(dock == null ? 24 : 104));
            if (dock != null) dock.setPadding(left, k.dp(28), right, in[3] + k.dp(12)); };
        Gabi.insets(root, (l, t, r, b, ime) -> { in[0] = l; in[1] = t; in[2] = r; in[3] = Math.max(b, ime); pad.run(); });
        root.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> { if (r - l != or - ol) root.post(pad); });
        a.setContentView(root);
        content.setAlpha(0f); content.setTranslationY(k.dp(16));
        content.animate().alpha(1f).translationY(0).setDuration(420).setInterpolator(Gabi.EASE_OUT).start();
    }

    /** A button at the end of the title's row. */
    void action(View button) { name.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1)); head.addView(button); }
    /** Buttons that stay at the bottom while the page scrolls under them, with {@code notice} just above. */
    void dock(View bar, View notice) {
        LinearLayout d = k.column(8); d.addView(notice, new LinearLayout.LayoutParams(-1, -2)); d.addView(bar, new LinearLayout.LayoutParams(-1, -2)); dock = d; d.setClipChildren(false); d.setClipToPadding(false);
        // The page fades out under them instead of showing through the gap below.
        k.t.add(p -> d.setBackground(new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.BOTTOM_TOP, new int[]{p.bg, p.bg, p.bg & 0xFFFFFF})));
        root.addView(d, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM)); pad.run();
    }

    /** Keeps the title and {@code bar} (Settings' categories) in place while what is under them scrolls. */
    void pin(View bar) {
        pinned = k.column(0); content.removeView(head); pinned.addView(head); pinned.addView(bar, new LinearLayout.LayoutParams(-1, -2));
        root.removeView(scroll); LinearLayout page = k.column(0); page.addView(pinned); page.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        root.addView(page, new FrameLayout.LayoutParams(-1, -1)); pad.run();
    }

    static LinearLayout card(Gabi.Kit k) { LinearLayout c = k.column(12); c.setPadding(k.dp(16), k.dp(16), k.dp(16), k.dp(16)); return solid(k, c); }
    /** A card of rows with hairlines between them. */
    static LinearLayout lines(Gabi.Kit k) { LinearLayout c = k.lines(); c.setPadding(k.dp(14), k.dp(3), k.dp(14), k.dp(3)); return solid(k, c); }
    private static LinearLayout solid(Gabi.Kit k, LinearLayout c) {
        k.t.add(p -> c.setBackground(Gabi.round(p.night ? 0xFF151E28 : 0xFFFFFFFF, k.dp(24), p.stroke, k.dp(1)))); return c;
    }
}
