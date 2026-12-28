package io.freemytv;

import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;

import java.io.InputStream;

/**
 * A live scene's images, loaded together on a worker thread at the screen's own size (never larger than the files), and
 * drawn pixel for pixel. Used by the ink mountains (Peaks) and Voyage.
 */
final class Layers {
    private final String dir;
    private final String[] names;
    private final float[] scale;       // px at 1920 for each px of the file
    private final int masks;           // the last ones hold only a shape, drawn in the paint's color
    private final Object lock = new Object();
    private SceneImage[] ready;            // guarded by lock
    private int generation;            // guarded by lock: images loaded for an older one are thrown away
    private boolean loading, failed;   // guarded by lock
    private SceneImage[] on;
    private float k;
    private long shownAt;
    private float lastParallax;
    private boolean still;
    private final RectF dst = new RectF();

    Layers(String dir, String[] names, float[] scale, int masks) {
        this.dir = dir;
        this.names = names;
        this.scale = scale;
        this.masks = masks;
    }

    /** Frees the images (another scenery, another size, or the home screen going away); they load again when drawn. */
    void release() {
        synchronized (lock) {
            generation++;
            loading = failed = false;
            SceneImage.recycle(ready);
            ready = null;
        }
        SceneImage.recycle(on);
        on = null;
    }

    /**
     * How much of the scene to show: 0 until its images have loaded (that starts here, and `done` runs on the worker
     * thread after it), then up to 1 as it fades in. Call once a frame, before the images are drawn.
     */
    float prepare(AssetManager assets, float k, float parallax, boolean motion, Runnable done) {
        long now = SystemClock.uptimeMillis();
        synchronized (lock) {
            if (ready != null) {
                SceneImage.recycle(on);
                on = ready;
                ready = null;
                loading = false;
                this.k = k;
                shownAt = now;
            }
            if (on == null && !loading && !failed) {
                loading = true;
                int mine = generation;
                new Thread(() -> read(assets, k, mine, done), "Layers").start();
            }
        }
        if (on == null) return 0;
        still = parallax == lastParallax;
        lastParallax = parallax;
        return motion ? Math.min(1, (now - shownAt) / 600f) : 1;
    }

    private void read(AssetManager assets, float k, int mine, Runnable done) {
        SceneImage[] all = new SceneImage[names.length];
        boolean ok = false;
        try {
            for (int i = 0; i < all.length; i++) {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inScaled = true;
                o.inDensity = 1920;
                o.inTargetDensity = Math.max(1, Math.round(1920 * Math.min(1, k * scale[i])));
                Bitmap b;
                try (InputStream in = assets.open(dir + "/" + names[i] + ".webp")) {
                    b = BitmapFactory.decodeStream(in, null, o);
                }
                if (b == null) throw new java.io.IOException(names[i]);
                if (i >= all.length - masks) {
                    Bitmap color = b;
                    b = color.extractAlpha();
                    color.recycle();
                }
                all[i] = new SceneImage(b);
            }
            ok = true;
        } catch (java.io.IOException | RuntimeException | OutOfMemoryError e) {
            AppLog.w(dir + ": " + e);
        }
        synchronized (lock) {
            if (mine != generation) ok = false;
            else if (ok) ready = all;
            else { loading = false; failed = true; }
        }
        if (!ok) SceneImage.recycle(all);
        else if (done != null) done.run();
    }

    boolean loaded() { return on != null; }

    /** How far down image `i`, drawn with its corner at `y`, is still see-through somewhere (px on screen). */
    float solidFrom(int i, float y) { return y + (on[i].solidFrom + 1) * stretch(i); }

    /** Draws image `i` over `dst`. */
    void draw(Canvas c, int i, RectF dst, Paint paint) { on[i].draw(c, dst, paint); }

    Bitmap get(int i, Canvas c) { return on[i].on(c); }

    /** The size image `i` is drawn at, in its own px: 1 when it loaded at the screen's size. */
    float stretch(int i) {
        float f = k * scale[i];
        return f <= 1.0005f ? 1 : f;
    }

    /** Draws image `i` with its corner at x, y (px on screen): on whole pixels once the scene rests, so it stays sharp. */
    void draw(Canvas c, int i, float x, float y, Paint paint) {
        SceneImage b = on[i];
        float f = stretch(i);
        if (f == 1) {
            y = Math.round(y);
            if (still) x = Math.round(x);
        }
        dst.set(x, y, x + b.width * f, y + b.height * f);
        b.draw(c, dst, paint);
    }

    /** Colors an image: black becomes `from`, white becomes `to`. */
    static ColorMatrixColorFilter ramp(int from, int to) {
        float r = (from >> 16) & 255, g = (from >> 8) & 255, b = from & 255;
        return new ColorMatrixColorFilter(new float[] {
            (((to >> 16) & 255) - r) / 255, 0, 0, 0, r,
            0, (((to >> 8) & 255) - g) / 255, 0, 0, g,
            0, 0, ((to & 255) - b) / 255, 0, b,
            0, 0, 0, 1, 0});
    }

    /** An image under this light, `z` of it lost in the haze. */
    static ColorMatrixColorFilter light(int light, int haze, float z) {
        int from = InkSky.blend(0xFF000000, haze | 0xFF000000, z), lit = InkSky.blend(light | 0xFF000000, haze | 0xFF000000, z);
        return ramp(from, lit);
    }
}
