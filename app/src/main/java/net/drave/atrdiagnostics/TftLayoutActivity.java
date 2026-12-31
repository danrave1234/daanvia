package net.drave.atrdiagnostics;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.*;
import android.os.Bundle;
import android.view.*;
import android.widget.*;

import static net.drave.atrdiagnostics.Gabi.Role.*;

/**
 * Place the bike display's turn card, trip card, notification card and arrow so nothing hides behind the bike's own speedometer and
 * gauges. The phone shows the same scene the bike gets; while this screen is open the bike shows sample directions
 * with outlines and follows every drag. Saved for the paired bike. With a wallpaper in place of the map, dragging the
 * picture moves it, and the slider or two fingers size it. Each part can also be taken off the display and put back.
 */
public final class TftLayoutActivity extends Activity {
    private NavSession s; private Editor editor; private SeekBar size; private TextView sizeText;

    public void onCreate(Bundle state) {
        super.onCreate(state);
        s = NavSession.get(this);
        // The sample notification card is from a chat or social app this phone has, with its real icon.
        String[] app = RideNotifications.sampleApp(getPackageManager());
        if (app != null) { s.sampleApp = app[1]; s.sampleIcon = RideNotifications.iconOf(getPackageManager(), app[0]); s.sampleColor = RideNotifications.color(app[0], 0); }
        // Always the night palette: the screen is dark like the bike's (a day palette drew its title dark on dark).
        Gabi.Kit k = new Gabi.Kit(this, new Gabi.Themer(Gabi.NIGHT));
        Window w = getWindow(); Gabi.edgeToEdge(w); Gabi.barIcons(w, Gabi.NIGHT); w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        LinearLayout root = k.column(8); root.setBackgroundColor(Gabi.NIGHT.bg);
        LinearLayout bar = k.row(12); bar.setPadding(0, k.dp(2), 0, k.dp(2));
        bar.addView(k.circle(IconDrawable.BACK, 44, CHIP, INK, this::finish));
        TextView title = k.text("Bike display layout", 18, 750, INK); bar.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        bar.addView(k.mini("Reset", CHIP, INK, () -> { s.resetLayout(); s.saveFit(); editor.invalidate(); paintSize(); paintItems(); }));
        root.addView(bar);
        // The display stays in view; what is under it scrolls on a small phone or with large system text.
        editor = new Editor(this, s);
        root.addView(editor, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout under = k.column(8); ScrollView scroll = new ScrollView(this); scroll.setVerticalScrollBarEnabled(false); scroll.addView(under); root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        boolean wall = s.wallpaperMode() && Wallpaper.exists(this);
        TextView hint = k.text(wall ? "Drag the picture to move it, and size it with the slider or two fingers. The Turn and Trip cards show over it only during a ride: drag them clear of your bike’s gauges, and drag a corner dot to resize one."
            : "Drag a card or the arrow where your bike’s speedometer and gauges don’t cover it. Drag a corner dot to resize.", 12.5f, 500, MUTED);
        hint.setGravity(Gravity.CENTER); hint.setPadding(k.dp(4), 0, k.dp(4), 0); under.addView(hint);
        heading(k, under, "On the bike display");
        LinearLayout first = k.row(8), second = k.row(8), third = k.row(8);
        item(k, first, "Turn card", NavSession.TURN); item(k, first, "Street names", NavSession.STREET); item(k, second, "Trip card", NavSession.TRIP);
        if (!wall) { item(k, second, "Arrow", NavSession.ARROW); item(k, third, "Speed card, no ride on", NavSession.SPEED); }
        under.addView(first); under.addView(second); if (!wall) under.addView(third);
        paintItems();
        if (wall) {
            heading(k, under, "Picture size");
            LinearLayout row = k.row(10);
            size = k.slider(Math.round((Wallpaper.MAX_SCALE - Wallpaper.MIN_SCALE) * 100), 0); row.addView(size, new LinearLayout.LayoutParams(0, -2, 1));
            sizeText = k.num("", 13, 650, MUTED); sizeText.setGravity(Gravity.END); row.addView(sizeText, new LinearLayout.LayoutParams(k.dp(48), -2)); under.addView(row);
            size.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                public void onStartTrackingTouch(SeekBar b) {} public void onStopTrackingTouch(SeekBar b) { s.saveFit(); }
                public void onProgressChanged(SeekBar b, int v, boolean user) { if (user) s.wallScale = Wallpaper.MIN_SCALE + v / 100f; paintSizeText(); editor.invalidate(); }
            });
            LinearLayout buttons = k.row(8);
            for (TextView b : new TextView[]{k.ghost("Fill the screen", () -> { s.wallX = s.wallY = 0.5f; s.wallScale = 1; s.saveFit(); editor.invalidate(); paintSize(); }), k.ghost("Change picture", () -> Wallpaper.choose(this, PICK))}) { b.setMinHeight(k.dp(48)); buttons.addView(b, new LinearLayout.LayoutParams(0, -2, 1)); }
            under.addView(buttons); editor.sized = this::paintSize; paintSize();
        }
        TextView follows = k.text("Your bike follows along while it’s connected.", 12.5f, 500, MUTED); follows.setGravity(Gravity.CENTER); follows.setPadding(0, k.dp(4), 0, 0); under.addView(follows);
        Gabi.insets(root, (l, t, r, b, ime) -> root.setPadding(l + k.dp(16), t + k.dp(8), r + k.dp(16), b + k.dp(8)));
        setContentView(root);
    }
    private static final int PICK = 41;
    private static void heading(Gabi.Kit k, LinearLayout into, String text) { TextView v = k.label(text); v.setPadding(0, k.dp(6), 0, 0); into.addView(v); }
    private final java.util.LinkedHashMap<TextView, Integer> items = new java.util.LinkedHashMap<>();
    private void item(Gabi.Kit k, LinearLayout row, String name, int item) {
        TextView v = k.text(name, 13, 700, INK); v.setGravity(Gravity.CENTER); v.setMinHeight(k.dp(42)); v.setPadding(k.dp(10), 0, k.dp(10), 0); v.setTag(name);
        Gabi.press(v, () -> { s.hiddenItems ^= item; s.saveFit(); paintItems(); editor.invalidate(); });
        items.put(v, item); row.addView(v, new LinearLayout.LayoutParams(0, -2, 1));
    }
    private void paintItems() {
        items.forEach((v, item) -> {
            boolean on = s.shows(item); v.setText((on ? "✓ " : "") + v.getTag()); v.setContentDescription(v.getTag() + (on ? ", shown" : ", taken off"));
            v.setBackground(Gabi.round((on ? ACCENT_SOFT : CHIP).color(Gabi.NIGHT), Gabi.dp(this, 14))); v.setTextColor((on ? ACCENT : MUTED).color(Gabi.NIGHT));
        });
    }
    private void paintSize() { if (size == null) return; size.setProgress(Math.round((s.wallScale - Wallpaper.MIN_SCALE) * 100)); paintSizeText(); }
    private void paintSizeText() { sizeText.setText(Math.round(s.wallScale * 100) + "%"); }
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PICK || result != RESULT_OK || data == null || data.getData() == null) return;
        android.net.Uri picture = data.getData();
        new Thread(() -> {
            boolean ok; try { Wallpaper.save(this, picture); ok = true; } catch (Exception e) { ok = false; }
            boolean saved = ok; runOnUiThread(() -> { if (isDestroyed()) return; if (saved) editor.invalidate(); else Toast.makeText(this, "That picture couldn’t be opened. Try another one.", Toast.LENGTH_LONG).show(); });
        }, "wallpaper").start();
    }
    protected void onResume() { super.onResume(); s.layoutEditing = true; RideNotifications.previewing = true; s.signal(); }
    protected void onPause() { s.layoutEditing = false; RideNotifications.previewing = false; s.saveFit(); super.onPause(); }

    /** The bike's scene at its 5:3 shape, with the cards and arrow draggable. */
    static final class Editor extends View {
        private final NavSession s; private final DashboardRenderer renderer; private final float d;
        private int mode; private float[] grabbed; private float downX, downY, startX, startY, startW, startH, startScale;
        private static final int NONE = 0, MOVE = 1, RESIZE = 2, ARROW = 3, NOTE = 4, NOTE_SIZE = 5, WALL = 6;
        /** Two fingers resized the picture: the slider follows. */
        private Runnable sized; private final ScaleGestureDetector pinch;
        private boolean wall() { return s.wallpaperMode() && Wallpaper.exists(getContext()); }
        Editor(Context c, NavSession s) { super(c); this.s = s; renderer = new DashboardRenderer(s); d = c.getResources().getDisplayMetrics().density;
            pinch = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                public boolean onScaleBegin(ScaleGestureDetector g) { mode = NONE; grabbed = null; return true; }
                public boolean onScale(ScaleGestureDetector g) { s.wallScale = clamp(s.wallScale * g.getScaleFactor(), Wallpaper.MIN_SCALE, Wallpaper.MAX_SCALE); if (sized != null) sized.run(); invalidate(); return true; }
                public void onScaleEnd(ScaleGestureDetector g) { s.saveFit(); }
            }); }

        /** The display's shape at the screen's width, but never more than about half its height (landscape). */
        protected void onMeasure(int w, int h) { int width = MeasureSpec.getSize(w); setMeasuredDimension(width, Math.min(Math.round(width * 3 / 5f), Math.round(getResources().getDisplayMetrics().heightPixels * 0.55f))); }
        private RectF box() {
            float w = getWidth(), h = getHeight(), bw = Math.min(w, h * 5f / 3f), bh = bw * 3f / 5f;
            float l = (w - bw) / 2f, t = (h - bh) / 2f; return new RectF(l, t, l + bw, t + bh);
        }
        protected void onDraw(Canvas c) {
            RectF b = box(); c.save(); c.translate(b.left, b.top);
            Path clip = new Path(); clip.addRoundRect(0, 0, b.width(), b.height(), 14 * d, 14 * d, Path.Direction.CW); c.clipPath(clip);
            renderer.draw(c, Math.round(b.width()), Math.round(b.height())); c.restore();
            keepFromBackGesture();
            postInvalidateDelayed(250);
        }
        /**
         * The corner dots and the arrow can sit at the screen's edge, where a drag is Android's Back swipe and closed this
         * screen mid-resize. Android lets an app keep small areas for its own drags: these.
         */
        private final java.util.ArrayList<Rect> kept = new java.util.ArrayList<>();
        private void keepFromBackGesture() {
            RectF sc = scene(); if (sc.width() <= 0) return; float r = 30 * d; float[] note = renderer.noteBox;
            float[][] at = {{s.turnCard[0] + s.turnCard[2], s.turnCard[1] + s.turnCard[3]}, {s.tripCard[0] + s.tripCard[2], s.tripCard[1] + s.tripCard[3]},
                {note[0] + note[2], note[1] + note[3]}, {s.arrowX, s.arrowY}};
            java.util.ArrayList<Rect> now = new java.util.ArrayList<>();
            for (float[] a : at) { float x = sc.left + a[0] * sc.width(), y = sc.top + a[1] * sc.height(); now.add(new Rect(Math.round(x - r), Math.round(y - r), Math.round(x + r), Math.round(y + r))); }
            if (!now.equals(kept)) { kept.clear(); kept.addAll(now); setSystemGestureExclusionRects(now); }
        }
        /** The renderer's visible area inside the editor, in view pixels. */
        private RectF scene() { RectF b = box(); RectF r = renderer.scene(Math.round(b.width()), Math.round(b.height())); r.offset(b.left, b.top); return r; }

        public boolean onTouchEvent(MotionEvent e) {
            RectF sc = scene(); if (sc.width() <= 0) return false;
            if (wall()) pinch.onTouchEvent(e);
            float fx = (e.getX() - sc.left) / sc.width(), fy = (e.getY() - sc.top) / sc.height();
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: {
                    getParent().requestDisallowInterceptTouchEvent(true);
                    downX = fx; downY = fy; mode = NONE; grabbed = null;
                    float ax = sc.left + s.arrowX * sc.width(), ay = sc.top + s.arrowY * sc.height();
                    if (!wall() && s.shows(NavSession.ARROW) && Math.hypot(e.getX() - ax, e.getY() - ay) < 40 * d) { mode = ARROW; startX = s.arrowX; startY = s.arrowY; return true; }
                    // The notification card is drawn over the others, so it is picked first where they overlap.
                    float[] note = renderer.noteBox;
                    float nx = sc.left + (note[0] + note[2]) * sc.width(), ny = sc.top + (note[1] + note[3]) * sc.height();
                    if (Math.hypot(e.getX() - nx, e.getY() - ny) < 30 * d) { mode = NOTE_SIZE; startW = note[2]; startScale = s.noteScale; performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); return true; }
                    if (fx >= note[0] && fx <= note[0] + note[2] && fy >= note[1] && fy <= note[1] + note[3]) { mode = NOTE; startX = s.noteX; startY = s.noteY; performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); return true; }
                    for (float[] card : new float[][]{s.tripCard, s.turnCard}) {
                        if (!s.shows(card == s.tripCard ? NavSession.TRIP : NavSession.TURN)) continue;
                        float cx = sc.left + (card[0] + card[2]) * sc.width(), cy = sc.top + (card[1] + card[3]) * sc.height();
                        if (Math.hypot(e.getX() - cx, e.getY() - cy) < 30 * d) { mode = RESIZE; grabbed = card; break; }
                        if (fx >= card[0] && fx <= card[0] + card[2] && fy >= card[1] && fy <= card[1] + card[3]) { mode = MOVE; grabbed = card; break; }
                    }
                    if (grabbed != null) { startX = grabbed[0]; startY = grabbed[1]; startW = grabbed[2]; startH = grabbed[3]; performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); }
                    else if (wall()) { mode = WALL; startX = s.wallX; startY = s.wallY; }
                    return mode != NONE;
                }
                case MotionEvent.ACTION_MOVE: {
                    float dx = fx - downX, dy = fy - downY;
                    if (mode == ARROW) { s.arrowX = clamp(startX + dx, 0.06f, 0.94f); s.arrowY = clamp(startY + dy, 0.08f, 0.94f); }
                    else if (mode == WALL) { s.wallX = clamp(startX + dx, 0, 1); s.wallY = clamp(startY + dy, 0, 1); }
                    // The card keeps its shape: the dot's sideways drag scales all of it, text included.
                    else if (mode == NOTE_SIZE) s.noteScale = clamp(startScale * (startW + dx) / Math.max(0.01f, startW), NavSession.NOTE_MIN, NavSession.NOTE_MAX);
                    else if (mode == NOTE) { float[] note = renderer.noteBox; s.noteX = clamp(startX + dx, note[2] / 2, 1 - note[2] / 2); s.noteY = clamp(startY + dy, 0, 1 - note[3]); }
                    else if (mode == MOVE || mode == RESIZE) {
                        float[] n = grabbed.clone();
                        if (mode == MOVE) { n[0] = clamp(startX + dx, 0, 1 - n[2]); n[1] = clamp(startY + dy, 0, 1 - n[3]); }
                        else { n[2] = clamp(startW + dx, 0.16f, 1 - n[0]); n[3] = clamp(startH + dy, 0.14f, 1 - n[1]); }
                        if (grabbed == s.turnCard) s.turnCard = n; else s.tripCard = n;
                        grabbed = n;
                    }
                    invalidate(); return true;
                }
                case MotionEvent.ACTION_UP: case MotionEvent.ACTION_CANCEL:
                    if (mode != NONE) s.saveFit();
                    mode = NONE; grabbed = null; return true;
            }
            return false;
        }
        private static float clamp(float v, float lo, float hi) { return Math.max(lo, Math.min(hi, v)); }
    }
}
