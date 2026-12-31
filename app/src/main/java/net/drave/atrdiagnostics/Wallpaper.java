package net.drave.atrdiagnostics;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import android.net.Uri;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

/**
 * The rider's own picture, shown on the bike display in place of the map (Settings › Bike display › Wallpaper). A copy is
 * kept in the app, scaled down to what a dashboard can show, so it still works after the original is moved or deleted.
 * Its size and place are per bike, like the cards' (NavSession.wallX, wallY, wallScale).
 */
final class Wallpaper {
    private Wallpaper() {}
    private static final int MAX_SIDE = 1600;
    /** How big the picture may be: 1 just fills the screen, less leaves a black border, more crops in. */
    static final float MIN_SCALE = 0.2f, MAX_SCALE = 3f;
    private static Bitmap shown; private static long shownAt = -1;

    private static File file(Context c) { return new File(c.getFilesDir(), "bike-wallpaper.jpg"); }
    static boolean exists(Context c) { return file(c).length() > 0; }

    static void choose(Activity a, int request) {
        a.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE), request);
    }
    /** Copies the chosen picture into the app, upright and scaled down. Call off the main thread. */
    static void save(Context c, Uri picture) throws IOException {
        Bitmap b = ImageDecoder.decodeBitmap(ImageDecoder.createSource(c.getContentResolver(), picture), (d, info, source) -> {
            d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            int w = info.getSize().getWidth(), h = info.getSize().getHeight(), side = Math.max(w, h);
            if (side > MAX_SIDE) d.setTargetSize(Math.max(1, Math.round(w * (float)MAX_SIDE / side)), Math.max(1, Math.round(h * (float)MAX_SIDE / side)));
        });
        // Written beside and renamed, so the display never reads half a picture.
        File part = new File(c.getFilesDir(), "bike-wallpaper.part");
        try (FileOutputStream o = new FileOutputStream(part)) { if (!b.compress(Bitmap.CompressFormat.JPEG, 92, o)) throw new IOException("Could not save the picture"); }
        if (!part.renameTo(file(c))) throw new IOException("Could not save the picture");
    }
    /** The saved picture, read again only when it changes; null when there is none. */
    static synchronized Bitmap get(Context c) {
        File f = file(c); long at = f.lastModified();
        if (at == 0) { shown = null; shownAt = -1; return null; }
        if (at != shownAt) { shown = BitmapFactory.decodeFile(f.getPath()); shownAt = at; }
        return shown;
    }
    /** Where the picture goes on a w × h screen {left, top, right, bottom}: its middle at (x, y) of the screen, its shape kept. */
    static float[] place(int pictureW, int pictureH, float w, float h, float x, float y, float scale) {
        float k = Math.max(w / pictureW, h / pictureH) * scale, pw = pictureW * k, ph = pictureH * k, l = x * w - pw / 2, t = y * h - ph / 2;
        return new float[]{l, t, l + pw, t + ph};
    }
    /** "x,y,scale" as saved with the bike's layout, kept in range; the middle at full size when missing or unreadable. */
    static float[] parse(String saved) {
        float[] fill = {0.5f, 0.5f, 1};
        if (saved == null) return fill;
        String[] v = saved.split(","); if (v.length != 3) return fill;
        try {
            float x = Float.parseFloat(v[0]), y = Float.parseFloat(v[1]), scale = Float.parseFloat(v[2]);
            if (Float.isNaN(x) || Float.isNaN(y) || Float.isNaN(scale)) return fill;
            return new float[]{Math.max(0, Math.min(1, x)), Math.max(0, Math.min(1, y)), Math.max(MIN_SCALE, Math.min(MAX_SCALE, scale))};
        } catch (NumberFormatException e) { return fill; }
    }
}
