package net.drave.atrdiagnostics;

import android.animation.ValueAnimator;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

/** The phone and the bike with a line between them, saying how the connection is going: being looked for, on, or broken. */
final class LinkArt {
    static final int LOOKING = 0, ON = 1, LOST = 2;
    final LinearLayout view;
    private final Gabi.Kit k; private final View left, right, gap, runner; private final ValueAnimator run; private int state = LOOKING;
    LinkArt(Gabi.Kit k) {
        this.k = k; view = k.row(12); view.setGravity(Gravity.CENTER); view.setPadding(0, k.dp(8), 0, k.dp(14));
        FrameLayout line = new FrameLayout(k.c); line.setClipToOutline(true); k.t.add(p -> line.setBackground(Gabi.round(0, k.dp(2))));
        LinearLayout halves = k.row(0); left = new View(k.c); gap = new View(k.c); right = new View(k.c);
        halves.addView(left, new LinearLayout.LayoutParams(0, -1, 42)); halves.addView(gap, new LinearLayout.LayoutParams(0, -1, 16)); halves.addView(right, new LinearLayout.LayoutParams(0, -1, 42));
        line.addView(halves, new FrameLayout.LayoutParams(-1, -1));
        runner = new View(k.c); k.fill(runner, 2, Gabi.Role.ACCENT); line.addView(runner, new FrameLayout.LayoutParams(k.dp(40), -1));
        view.addView(k.icon(IconDrawable.PHONE, 28, Gabi.Role.INK_SOFT)); view.addView(line, new LinearLayout.LayoutParams(k.dp(120), k.dp(4))); view.addView(k.icon(IconDrawable.BIKE, 28, Gabi.Role.INK_SOFT));
        run = ValueAnimator.ofFloat(-0.34f, 1f); run.setDuration(1200); run.setRepeatCount(ValueAnimator.INFINITE); run.setInterpolator(Gabi.EASE_IN_OUT);
        run.addUpdateListener(a -> runner.setTranslationX((float)a.getAnimatedValue() * k.dp(120)));
        // It only moves while it can be seen.
        view.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            public void onViewAttachedToWindow(View v) { move(); }
            public void onViewDetachedFromWindow(View v) { run.cancel(); }
        });
        k.t.add(p -> paint());
    }
    void show(int state) { this.state = state; paint(); move(); }
    private void move() { boolean go = state == LOOKING && view.isAttachedToWindow(); if (go && !run.isStarted()) run.start(); else if (!go) run.cancel(); }
    private void paint() {
        Gabi.Palette p = k.t.palette; int line = state == ON ? p.ok : p.night ? 0xFF46515B : 0xFFC3CAD0;
        left.setBackgroundColor(line); right.setBackgroundColor(line); gap.setBackgroundColor(state == LOST ? 0 : line);
        runner.setVisibility(state == LOOKING ? View.VISIBLE : View.GONE);
    }
}
