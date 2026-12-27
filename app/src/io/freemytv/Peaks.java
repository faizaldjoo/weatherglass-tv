package io.freemytv;

import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/**
 * The ink mountains' artwork (assets/ink): five depths of brushed peaks and three wisps of mist. The peaks are stored as
 * how much ink there is (white: full ink) and colored as they are drawn, so one set does for every hour and weather.
 */
final class Peaks {
    static final int DEPTHS = 5;
    private static final float[] TOP = {404, 197, 444, 605, 583}, TRAVEL = {24, 44, 74, 106, 140};   // px at 1920
    private static final float LEFT = -160;
    private static final float[] INK = {0.10f, 0.40f, 0.62f, 0.82f, 1};      // from the far color to the near one
    private static final float[] FOG = {0.75f, 0.6f, 0.42f, 0.25f, 0.08f};   // lost in the fog
    private static final float[] MIST_Y = {470, 545, 640, 745};

    private final Layers art = new Layers("ink", new String[] {"peak0", "peak1", "peak2", "peak3", "peak4", "mist0", "mist1", "mist2"},
            new float[] {1, 1, 1, 1, 1, 1, 1, 1}, 3);
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG), brush = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF dst = new RectF();
    private final Path wing = new Path();
    private final ColorMatrixColorFilter[] tints = new ColorMatrixColorFilter[DEPTHS];
    private long tintKey = -1;
    private int mist;

    Peaks() {
        brush.setStyle(Paint.Style.STROKE);
        brush.setStrokeCap(Paint.Cap.ROUND);
        brush.setStrokeJoin(Paint.Join.ROUND);
    }

    void release() { art.release(); }

    float prepare(AssetManager assets, float k, float parallax, boolean motion, Runnable done) {
        return art.prepare(assets, k, parallax, motion, done);
    }

    /** The colors for this moment: filters made again only when the look changes (at most once a minute). */
    void tint(long key, InkSky.Look l) {
        if (key == tintKey) return;
        tintKey = key;
        int day = InkSky.blend(l.sky1, 0xFFFFFFFF, 0.16f), night = InkSky.blend(InkSky.blend(l.sky1, l.far, 0.75f), 0xFFFFFFFF, 0.07f);
        mist = InkSky.blend(day, night, l.night);
        for (int i = 0; i < DEPTHS; i++) {
            int ink = InkSky.blend(l.far, l.near, INK[i]);
            if (l.fog) ink = InkSky.blend(ink, l.sky1, FOG[i]);
            tints[i] = Layers.ramp(InkSky.blend(mist, ink, 0.10f + 0.12f * l.night + 0.07f * i), ink);
        }
    }

    /** A brushed wisp of cloud, `size` times 1100x300 px at 1920. */
    void drawWisp(Canvas c, int i, float x, float y, float size, float k, int color, float alpha) {
        Bitmap b = art.get(DEPTHS + i % 3, c);
        dst.set(x, y, x + 1100 * size * k, y + 300 * size * k);
        paint.setColor(Ui.alpha(color | 0xFF000000, alpha));
        c.drawBitmap(b, null, dst, paint);
        paint.setColor(0xFF000000);
    }

    /** The mountains, far to near, with a band of mist drifting between the depths. */
    void draw(Canvas c, InkSky.Look l, float t, float parallax, float k) {
        float a = l.fog ? 0.85f : Math.min(0.9f, (0.46f - 0.16f * l.night) * Math.max(0.6f, l.mist));
        for (int i = 0; i < DEPTHS; i++) {
            paint.setColorFilter(tints[i]);
            art.draw(c, i, (LEFT - parallax * TRAVEL[i]) * k, TOP[i] * k, paint);
            paint.setColorFilter(null);
            if (i >= MIST_Y.length) continue;
            float x = -420 + (float) Math.sin(t * 2 * Math.PI / (50 + i * 15) + i * 2) * 200 - parallax * TRAVEL[i];
            Bitmap b = art.get(DEPTHS + (i + 1) % 3, c);
            dst.set(x * k, MIST_Y[i] * k, (x + 2750) * k, (MIST_Y[i] + 285) * k);
            paint.setColor(Ui.alpha(mist | 0xFF000000, a));
            c.drawBitmap(b, null, dst, paint);
            paint.setColor(0xFF000000);
        }
    }

    // Each bird of the flock: x, y, wing (px at 1920)
    private static final float[][] BIRDS = {{0, 0, 15}, {34, -15, 12}, {60, 8, 11}, {88, -22, 10}, {118, -4, 9}};

    /** A few birds crossing the open sky, from behind the clock to the tall peak, every 150 s. */
    void drawBirds(Canvas c, float t, float parallax, float k, int color, float alpha) {
        float p = (t / 150 + 0.32f) % 1, a = alpha * Math.min(1, Math.min(p, 1 - p) * 10);
        if (a < 0.02f) return;
        brush.setColor(Ui.alpha(color | 0xFF000000, a));
        brush.setStrokeWidth(Math.max(1, 1.7f * k));
        wing.reset();
        for (int j = 0; j < BIRDS.length; j++) {
            float[] b = BIRDS[j];
            float x = (740 + p * 850 + b[0] - parallax * 60) * k, y = (350 - p * 60 + b[1] + 4 * (float) Math.sin(t * 0.5f + j)) * k, s = b[2] * k;
            float lift = s * (0.55f + 0.35f * (float) Math.sin(t * 3 + j * 1.7f));
            for (int side = -1; side <= 1; side += 2) {
                wing.moveTo(x, y);
                for (int q = 1; q <= 6; q++) wing.lineTo(x + side * s * q / 6, y - (float) Math.sin(q / 6f * Math.PI * 0.62f) * lift);
            }
        }
        c.drawPath(wing, brush);
    }
}
