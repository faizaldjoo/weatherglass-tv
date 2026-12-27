package io.freemytv;

import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RectF;
import android.os.SystemClock;

import java.io.InputStream;

/**
 * The "Rice terraces" wallpaper's artwork: five illustrated depths (assets/terraces), a river, windows that light up at
 * night and three clouds. InkSky draws the sky, the sun and the rain around it, with the colors of this scene.
 *
 * The art is one set of daylight images, tinted as it is drawn (light of the hour and the weather, more haze the
 * farther the layer), so nothing is drawn again through the day. The files are trimmed to what can be seen.
 */
final class Terraces {
    // The clear sky through the day, at InkSky's HOURS. Colors: sky top, sky bottom, the light on the art, the light on
    // the clouds, sun top, sun bottom (0: no sun or moon). Values: as InkSky's, the last one being the haze (1 = usual).
    static final int[][] COLORS = {
        {0xFF08111F, 0xFF22385A, 0xFF33476E, 0xFF324972, 0xFFF6EFDC, 0xFFDDD3B8},
        {0xFF0C1628, 0xFF2C3F62, 0xFF3B4E74, 0xFF3C5078, 0xFFF6EFDC, 0xFFDDD3B8},
        {0xFF35456E, 0xFFA0849A, 0xFF6E7192, 0xFF8E86A4, 0, 0},
        {0xFF6F8FB8, 0xFFFFD2A0, 0xFFFFC9A6, 0xFFFFE0B4, 0xFFFFA24A, 0xFFFFC27C},
        {0xFF5DB0DC, 0xFFE6F3F2, 0xFFFFF6E4, 0xFFFFFFFF, 0xFFFFF3CC, 0xFFFFECB8},
        {0xFF1E7DB8, 0xFFBFE3F0, 0xFFFFFFFF, 0xFFFFFFFF, 0xFFFFFBE6, 0xFFFFF6D4},
        {0xFF3F93C6, 0xFFD6E9EA, 0xFFFFFAF0, 0xFFFFFFFF, 0xFFFFF0C4, 0xFFFFE6AC},
        {0xFFE0A468, 0xFFFFE0A6, 0xFFFFC98C, 0xFFFFE5A3, 0xFFFF9A3C, 0xFFFFB362},
        {0xFF7A5A8C, 0xFFFF9E6B, 0xFFD98A7A, 0xFFFC9F81, 0xFFFF6038, 0xFFFF7C4C},
        {0xFF2F3558, 0xFF8A6A84, 0xFF5C5C80, 0xFF6A6488, 0, 0},
        {0xFF08111F, 0xFF22385A, 0xFF33476E, 0xFF324972, 0xFFF6EFDC, 0xFFDDD3B8},
        {0xFF08111F, 0xFF22385A, 0xFF33476E, 0xFF324972, 0xFFF6EFDC, 0xFFDDD3B8}};
    // The sun's path is higher than the ink one's: it rises and sets behind these taller mountains.
    static final float[][] VALUES = {
        {1, 1, 1250, 180, 50, 1, 0.6f}, {1, 0.7f, 1310, 250, 50, 1, 0.8f}, {0, 0, 1480, 440, 80, 0.8f, 1.4f},
        {0, 1, 1480, 345, 80, 0.15f, 1.6f}, {0, 1, 1420, 215, 62, 0, 0.85f}, {0, 1, 1200, 120, 52, 0, 0},
        {0, 1, 1290, 180, 60, 0, 0.4f}, {0, 1, 1400, 262, 76, 0, 1.15f}, {0, 1, 1450, 345, 86, 0.25f, 1.6f},
        {0, 0, 1450, 440, 86, 0.8f, 1.2f}, {1, 1, 1250, 200, 50, 1, 0.6f}, {1, 1, 1250, 180, 50, 1, 0.6f}};

    // Each weather (WeatherSky's kinds) by day and by night: sky top, sky bottom, light on the art, light on the clouds.
    static final int[][] DAY = {
        {0xFF1E7DB8, 0xFFBFE3F0, 0xFFFFFFFF, 0xFFFFFFFF}, {0xFF1E7DB8, 0xFFBFE3F0, 0xFFFFFFFF, 0xFFFFFFFF},
        {0xFF9FB2BE, 0xFFD6DEE0, 0xFFCBD5D6, 0xFFDDE3E6}, {0xFF6F808B, 0xFFAFBCC0, 0xFF9DADB0, 0xFFA3AFB6},
        {0xFF2E3A48, 0xFF6F7E88, 0xFF67767E, 0xFF5B6874}, {0xFFC3CBCB, 0xFFE3E5E0, 0xFFD2D8D4, 0xFFE8EBEA}};
    static final int[][] NIGHT = {
        {0xFF08111F, 0xFF22385A, 0xFF33476E, 0xFF324972}, {0xFF08111F, 0xFF22385A, 0xFF33476E, 0xFF324972},
        {0xFF101926, 0xFF27354A, 0xFF33455F, 0xFF36455C}, {0xFF0A111D, 0xFF1E2C40, 0xFF2F4056, 0xFF2A374A},
        {0xFF070B13, 0xFF172130, 0xFF243245, 0xFF1C2635}, {0xFF1C2531, 0xFF354250, 0xFF3E4D5E, 0xFF44515F}};
    static final float[] TINT = {0, 0, 0.92f, 0.95f, 0.97f, 0.92f};
    static final float[] DAY_SUN = {1, 1, 0, 0, 0, 0}, NIGHT_SUN = {1, 0.95f, 0, 0, 0, 0};
    static final int[] CLOUDS = {0, 3, 8, 8, 8, 3};
    static final float[] HAZE = {0, 0, 1.15f, 1.9f, 1.6f, 3.2f};   // at least this much, by day; half at night

    // The files, far to near: name, top (px at 1920x1080), parallax travel, height, and the
    // resolution they are stored at (the soft, hazy ones smaller). They load at the screen's own resolution or at theirs,
    // whichever is smaller, never less: about 14 MB for the whole scene at 1080p, 9 MB at 720p.
    private static final String[] LAYERS = {"far", "hills", "valley", "terraces", "front"};
    private static final float[] TOP = {264, 392, 412, 524, 852};
    private static final float[] DEPTH = {24, 44, 66, 90, 115};   // past 120 the art's edge would show
    private static final float[] HEIGHT = {280, 364, 396, 556, 228};
    private static final float[] RES = {0.6f, 0.6f, 0.85f, 1, 0.85f};
    private static final float LEFT = -160, WIDTH = 2240;
    private static final int VILLAGE = 3;   // the layer the river and the windows belong to
    private static final float WATER_X = 772, WATER_Y = 720, WATER_W = 604, WATER_H = 272,
            LIGHTS_X = 348, LIGHTS_Y = 632, LIGHTS_W = 1636, LIGHTS_H = 376;
    private static final float CLOUD_W = 1100, CLOUD_H = 300, WATER_RES = 0.75f, LIGHTS_RES = 0.5f, CLOUD_RES = 0.65f;
    // Partly cloudy keeps one composition, swaying in place: cloud, x, y, size, opacity.
    private static final float[][] ANCHORS = {{0, 620, 60, 1, 0.95f}, {1, 1230, 20, 1, 0.9f}, {2, -150, 30, 1, 0.85f}};
    // Cloudier skies drift across in two rows: cloud, starting point (0..1), y, size, opacity, seconds to cross.
    private static final float[][] DRIFT = {{0, 0.05f, -90, 1.6f, 0.95f, 300}, {1, 0.38f, -120, 1.7f, 0.95f, 300}, {0, 0.71f, -80, 1.6f, 0.95f, 300},
        {1, 0.15f, 60, 1.35f, 0.9f, 240}, {0, 0.40f, 80, 1.3f, 0.9f, 240}, {1, 0.65f, 70, 1.35f, 0.9f, 240}, {0, 0.90f, 90, 1.3f, 0.9f, 240},
        {1, 0.55f, 190, 1.05f, 0.75f, 200}};

    /** One loaded set, at one screen width. */
    private static final class Art {
        final Bitmap[] layers = new Bitmap[LAYERS.length], clouds = new Bitmap[3];
        Bitmap water, lights;

        void recycle() {
            for (Bitmap b : layers) if (b != null) b.recycle();
            for (Bitmap b : clouds) if (b != null) b.recycle();
            if (water != null) water.recycle();
            if (lights != null) lights.recycle();
        }
    }

    private final Object lock = new Object();
    private Art ready;               // guarded by lock
    private int generation;          // guarded by lock: a set loaded for an older one is thrown away
    private boolean loading, failed;   // guarded by lock
    private Art art;
    private long shownAt;
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final RectF dst = new RectF();
    private long tintKey = -1;
    private final ColorMatrixColorFilter[] tints = new ColorMatrixColorFilter[LAYERS.length];
    private PorterDuffColorFilter cloudTint, waterTint;

    /** Frees the images (another theme, or the home screen going away); they load again when drawn. */
    void release() {
        synchronized (lock) {
            generation++;
            loading = failed = false;
            if (ready != null) ready.recycle();
            ready = null;
        }
        if (art != null) art.recycle();
        art = null;
    }

    /** Whether the art can be drawn; otherwise it starts loading on a worker thread, and `done` runs there after it. */
    boolean load(AssetManager assets, float k, Runnable done) {
        if (art != null) return true;
        final int mine;
        synchronized (lock) {
            if (ready != null) {
                art = ready;
                ready = null;
                loading = false;
                shownAt = SystemClock.uptimeMillis();
                return true;
            }
            if (loading || failed) return false;
            loading = true;
            mine = generation;
        }
        new Thread(() -> {
            Art a = new Art();
            boolean ok = false;
            try {
                for (int i = 0; i < LAYERS.length; i++) a.layers[i] = read(assets, LAYERS[i], k / RES[i]);
                a.water = read(assets, "water", k / WATER_RES);
                a.lights = read(assets, "lights", k / LIGHTS_RES);
                for (int i = 0; i < 3; i++) a.clouds[i] = read(assets, "cloud" + (i + 1), k / CLOUD_RES);
                ok = true;
            } catch (java.io.IOException | RuntimeException | OutOfMemoryError e) {
                AppLog.w("terraces: " + e);
            }
            synchronized (lock) {
                if (mine != generation) ok = false;
                else if (ok) ready = a;
                else { loading = false; failed = true; }   // the sky alone, until the theme or the screen changes
            }
            if (!ok) a.recycle();
            else if (done != null) done.run();
        }, "Terraces").start();
        return false;
    }

    private static Bitmap read(AssetManager assets, String name, float scale) throws java.io.IOException {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inScaled = true;
        o.inDensity = 1920;
        o.inTargetDensity = Math.max(1, Math.round(1920 * Math.min(1, scale)));   // never larger than the file
        try (InputStream in = assets.open("terraces/" + name + ".webp")) {
            Bitmap b = BitmapFactory.decodeStream(in, null, o);
            if (b == null) throw new java.io.IOException(name);
            b.setDensity(Bitmap.DENSITY_NONE);
            return b;
        }
    }

    /** 0 to 1 while the art fades in after loading. */
    private float shown(boolean motion) {
        return motion ? Math.min(1, (SystemClock.uptimeMillis() - shownAt) / 600f) : 1;
    }

    /** The colors for this moment: filters made again only when the look changes (at most once a minute). */
    void tint(long key, int sky0, int sky1, int light, int cloud, float haze) {
        if (key == tintKey) return;
        tintKey = key;
        for (int i = 0; i < LAYERS.length; i++) {
            float z = Math.min(0.75f, haze * 0.19f) * (1 - i / 4.5f), s = (1 - z) / 255f;
            tints[i] = new ColorMatrixColorFilter(new float[] {
                ((light >> 16) & 255) * s, 0, 0, 0, ((sky1 >> 16) & 255) * z,
                0, ((light >> 8) & 255) * s, 0, 0, ((sky1 >> 8) & 255) * z,
                0, 0, (light & 255) * s, 0, (sky1 & 255) * z,
                0, 0, 0, 1, 0});
        }
        cloudTint = new PorterDuffColorFilter(cloud | 0xFF000000, PorterDuff.Mode.MULTIPLY);
        waterTint = new PorterDuffColorFilter(InkSky.blend(sky0, sky1, 0.6f) | 0xFF000000, PorterDuff.Mode.MULTIPLY);
    }

    void drawClouds(Canvas c, int kind, int count, float t, float parallax, float w, float k, boolean motion) {
        float in = shown(motion);
        paint.setColorFilter(cloudTint);
        for (int i = 0; i < count; i++) {
            float[] q = kind == WeatherSky.PARTLY ? ANCHORS[i] : DRIFT[i];
            float width, x, y, a;
            if (kind == WeatherSky.PARTLY) {
                width = CLOUD_W * q[3] * k;
                x = (q[1] + (float) Math.sin(t * 2 * Math.PI / (140 + i * 35) + i * 1.7) * 90) * k;
                y = q[2] * k;
                a = q[4];
            } else {
                width = CLOUD_W * q[3] * k;
                // A lap a little longer than the screen and the cloud, the same for the whole row: they keep their distance
                float lap = w + CLOUD_W * 1.7f * k;
                x = (float) ((t / q[5] + q[1]) % 1.0) * lap - CLOUD_W * 1.7f * k;
                y = q[2] * k;
                a = q[4];
            }
            x -= parallax * 30 * k;
            dst.set(x, y, x + width, y + width * CLOUD_H / CLOUD_W);
            paint.setAlpha(Math.round(255 * a * in));
            c.drawBitmap(art.clouds[(int) q[0]], null, dst, paint);
        }
        paint.setColorFilter(null);
    }

    private void place(Canvas c, Bitmap b, float x, float y, float width, float height) {
        dst.set(x, y, x + width, y + height);
        c.drawBitmap(b, null, dst, paint);
    }

    /** The five depths with mist between them, the river in the sky's color and, as night falls, the lit windows. */
    void drawLand(Canvas c, float t, float parallax, float k, float night, float haze, int mistColor, Bitmap mist, boolean motion) {
        float in = shown(motion);
        for (int i = 0; i < LAYERS.length; i++) {
            Bitmap b = art.layers[i];
            float shift = -parallax * DEPTH[i] * k, x = LEFT * k + shift;
            paint.setColorFilter(tints[i]);
            paint.setAlpha(Math.round(255 * in));
            place(c, b, x, TOP[i] * k, WIDTH * k, HEIGHT[i] * k);
            if (i == VILLAGE) {
                float river = 0.45f * Math.min(1, haze) * in, lit = Ui.clamp((night - 0.2f) / 0.6f) * in;
                if (river > 0.01f) {
                    paint.setColorFilter(waterTint);
                    paint.setAlpha(Math.round(255 * river));
                    place(c, art.water, x + WATER_X * k, WATER_Y * k, WATER_W * k, WATER_H * k);
                }
                if (lit > 0.01f) {
                    paint.setColorFilter(null);
                    paint.setAlpha(Math.round(255 * lit));
                    place(c, art.lights, x + LIGHTS_X * k, LIGHTS_Y * k, LIGHTS_W * k, LIGHTS_H * k);
                }
            }
            paint.setColorFilter(null);
            float a = Math.min(0.85f, 0.2f * haze) * (i == VILLAGE ? 0.5f : 1) * in;
            if (i == LAYERS.length - 1 || mist == null || a < 0.01f) continue;
            paint.setColor(Ui.alpha(mistColor | 0xFF000000, a));
            float drift = (float) Math.sin(t * 2 * Math.PI / (50 + i * 15) + i * 2) * 200 * k - 340 * k + shift;
            c.drawBitmap(mist, drift, (300 + i * 110) * k, paint);
            paint.setColor(0xFF000000);
        }
    }
}
