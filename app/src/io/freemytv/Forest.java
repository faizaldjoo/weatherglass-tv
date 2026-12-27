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
 * The "Pine forest" wallpaper's artwork (assets/forest): the same valley twice, clear and in mist, each in four depths
 * whose trees stand in the same places. InkSky draws the sky, the sun and the rain around it, with this scene's colors.
 *
 * Clear weather, and partly cloudy around noon, shows the clear set; everything else the misty one, whose fog is
 * see-through, so it takes the sky's color. Only the set on screen is kept in memory: the other one loads when the
 * weather calls for it, and the old one fades out over it.
 */
final class Forest {
    // The clear and the misty valley through the day, at InkSky's HOURS. Colors: sky top, sky bottom (the fog too), the
    // light on the trees, (unused), sun top, sun bottom (0: no sun or moon). Values: as InkSky's, the last one the mist.
    static final int[][] CLEAR = {
        {0xFF050C1A, 0xFF233C60, 0xFF3E5678, 0, 0xFFF6EFDC, 0xFFDDD3B8},
        {0xFF081224, 0xFF2A4468, 0xFF445E82, 0, 0xFFF6EFDC, 0xFFDDD3B8},
        {0xFF34487A, 0xFFA88CA4, 0xFF76789A, 0, 0, 0},
        {0xFF6A78A8, 0xFFFFC4A0, 0xFFE2B0A8, 0, 0xFFFF9A5E, 0xFFFFB888},
        {0xFF5E9CDC, 0xFFD4E8F0, 0xFFFFF2DC, 0, 0xFFFFF3CC, 0xFFFFEEC4},
        {0xFF3E86DC, 0xFFA6D8F7, 0xFFFFFFFF, 0, 0xFFFFFDF2, 0xFFFFFBE8},
        {0xFF4E8ED6, 0xFFC0DFF0, 0xFFFFF8EA, 0, 0xFFFFF8DC, 0xFFFFF4D0},
        {0xFF5E93C8, 0xFFFFDFA8, 0xFFFFDCA6, 0, 0xFFFFF0BE, 0xFFFFE8B0},
        {0xFF6A5C96, 0xFFFFAA80, 0xFFDE9C90, 0, 0xFFFF8A54, 0xFFFF9C68},
        {0xFF28305A, 0xFF84607E, 0xFF5A5A7E, 0, 0, 0},
        {0xFF050C1A, 0xFF233C60, 0xFF3E5678, 0, 0xFFF6EFDC, 0xFFDDD3B8},
        {0xFF050C1A, 0xFF233C60, 0xFF3E5678, 0, 0xFFF6EFDC, 0xFFDDD3B8}};
    // The sun and the moon keep to the right, between the clock and the buttons, and set behind the hills there.
    static final float[][] CLEAR_VALUES = {
        {1, 1, 1430, 76, 30, 1, 0}, {1, 0.7f, 1430, 100, 30, 1, 0}, {0, 0, 1430, 190, 50, 0.8f, 0},
        {0, 1, 1430, 124, 50, 0.15f, 0}, {0, 1, 1430, 92, 44, 0, 0}, {0, 1, 1430, 72, 40, 0, 0},
        {0, 1, 1430, 80, 43, 0, 0}, {0, 1, 1430, 92, 46, 0, 0}, {0, 1, 1430, 124, 50, 0.25f, 0},
        {0, 0, 1430, 190, 50, 0.8f, 0}, {1, 1, 1430, 80, 30, 1, 0}, {1, 1, 1430, 76, 30, 1, 0}};
    static final int[][] MISTY = {
        {0xFF060E1A, 0xFF2A4260, 0xFF42597A, 0, 0xFFF6EFDC, 0xFFDDD3B8},
        {0xFF0A1424, 0xFF304866, 0xFF485E80, 0, 0xFFF6EFDC, 0xFFDDD3B8},
        {0xFF4A5680, 0xFFA88FA4, 0xFF7E7E9C, 0, 0, 0},
        {0xFF6E7FA6, 0xFFF2C9B4, 0xFFC9A9B4, 0, 0, 0},
        {0xFFF6EEDA, 0xFFEAF0E4, 0xFFFFFFFF, 0, 0, 0},
        {0xFF8CC4E0, 0xFFE9F4F0, 0xFFFFFFFF, 0, 0xFFFFFBE6, 0xFFFFF6D4},
        {0xFFA8CCDC, 0xFFEEF2E4, 0xFFFFFCF4, 0, 0xFFFFF8DC, 0xFFFFF0CC},
        {0xFFE8A860, 0xFFFFE2B0, 0xFFFFD9A0, 0, 0xFFFFF3CC, 0xFFFFECC0},
        {0xFF77608E, 0xFFFFAE86, 0xFFDC9A92, 0, 0xFFFF8A54, 0xFFFF9A66},
        {0xFF2C3350, 0xFF7E6480, 0xFF5C5E80, 0, 0, 0},
        {0xFF060E1A, 0xFF2A4260, 0xFF42597A, 0, 0xFFF6EFDC, 0xFFDDD3B8},
        {0xFF060E1A, 0xFF2A4260, 0xFF42597A, 0, 0xFFF6EFDC, 0xFFDDD3B8}};
    static final float[][] MISTY_VALUES = {
        {1, 0.95f, 1430, 78, 32, 1, 0.45f}, {1, 0.6f, 1430, 90, 32, 1, 0.5f}, {0, 0, 1430, 104, 46, 0.8f, 0.55f},
        {0, 0, 1430, 100, 46, 0.15f, 0.58f}, {0, 0, 1430, 80, 46, 0, 0.5f}, {0, 0.7f, 1430, 60, 46, 0, 0.32f},
        {0, 0.9f, 1430, 70, 50, 0, 0.4f}, {0, 1, 1430, 84, 54, 0, 0.5f}, {0, 1, 1430, 104, 56, 0.25f, 0.5f},
        {0, 0, 1430, 120, 56, 0.8f, 0.5f}, {1, 0.95f, 1430, 84, 32, 1, 0.45f}, {1, 0.95f, 1430, 78, 32, 1, 0.45f}};

    // Each weather (WeatherSky's kinds) by day and by night: sky top, sky bottom, light on the trees. The first two are
    // never mixed in (TINT 0).
    static final int[][] DAY = {{0, 0, 0}, {0, 0, 0}, {0xFFA7B5BA, 0xFFD6DEDC, 0xFFD3DCDA},
        {0xFF74858C, 0xFFB0BDBF, 0xFFA4B4B5}, {0xFF2A3642, 0xFF6A7C84, 0xFF6B7C82}, {0xFFD8DDD8, 0xFFE8ECE7, 0xFFE2E8E4}};
    static final int[][] NIGHT = {{0, 0, 0}, {0, 0, 0}, {0xFF0A121E, 0xFF26394C, 0xFF3A5064},
        {0xFF08101A, 0xFF223246, 0xFF33465C}, {0xFF070B13, 0xFF1A2634, 0xFF283848}, {0xFF18222E, 0xFF364653, 0xFF46586A}};
    static final float[] TINT = {0, 0, 0.92f, 0.95f, 0.97f, 0.92f};
    static final float[] MIST = {0, 0, 0.6f, 0.75f, 0.7f, 1};   // at least this much

    /** How clear the valley is (1: the clear pictures' colors, 0: the misty ones'); past the middle the pictures change. */
    static float clearness(int kind, float hour) {
        if (kind == 0) return 1;
        return kind == 1 ? Ui.clamp(Math.min(hour - 8.5f, 15.5f - hour)) : 0;   // partly cloudy: around noon
    }

    // The files, far to near, of the misty set and the clear one: name, top and height (px at 1920x1080), parallax travel.
    // They are stored at the pictures' own size, 1672 px across, and load at the screen's resolution or at theirs,
    // whichever is smaller: 10 MB for the misty set at 720p, 8 MB for the clear one.
    static final int LAYERS = 4;
    private static final String[] NAMES = {"far", "ridge", "forest", "near"};
    private static final float[][] TOP = {{-4, 3.4f, 426.4f, 698.8f}, {61.9f, 5.9f, 425.1f, 706.3f}};
    private static final float[][] HEIGHT = {{863.3f, 768.8f, 659.3f, 386.9f}, {476.5f, 630.7f, 660.6f, 379.4f}};
    private static final float[] DEPTH = {12, 26, 45, 60};   // past 75 the art's edge would show
    private static final float LEFT = -80, WIDTH = 2080, RES = 1672 / WIDTH;
    private static final float[] MIST_Y = {185, 360, 540}, MIST_A = {0.55f, 0.85f, 0.24f};
    // Partly cloudy around noon: soft white clouds behind the hills. x, y, size, opacity
    private static final float[][] CLOUDS = {{560, -8, 0.42f, 0.8f}, {930, 22, 0.34f, 0.65f}, {1500, 18, 0.32f, 0.7f}};

    /** One loaded set, at one screen width. */
    private static final class Art {
        final int set;
        final Bitmap[] layers = new Bitmap[LAYERS], clouds = new Bitmap[3];

        Art(int set) { this.set = set; }

        void recycle() {
            for (Bitmap b : layers) if (b != null) b.recycle();
            for (Bitmap b : clouds) if (b != null) b.recycle();
        }
    }

    private final Object lock = new Object();
    private Art ready;                 // guarded by lock
    private int generation;            // guarded by lock: a set loaded for an older one is thrown away
    private boolean loading;           // guarded by lock
    private final boolean[] failed = new boolean[2];   // guarded by lock
    private Art art, old, pass;        // on screen; the one fading out over it; the one being drawn
    private long shownAt;
    private float fade = 1;            // 0 to 1: of the first art fading in, or of the old one fading out
    private float lastParallax;
    private boolean still;
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final RectF dst = new RectF();
    private long tintKey = -1;
    private final ColorMatrixColorFilter[] tints = new ColorMatrixColorFilter[LAYERS];

    /** Frees the images (another scenery, or the home screen going away); they load again when drawn. */
    void release() {
        synchronized (lock) {
            generation++;
            loading = failed[0] = failed[1] = false;
            if (ready != null) ready.recycle();
            ready = null;
        }
        if (art != null) art.recycle();
        if (old != null) old.recycle();
        art = old = pass = null;
    }

    /**
     * Whether there is art to draw. When it isn't the set asked for (or there is none yet), that one starts loading on
     * a worker thread, and `done` runs there after it. Call once a frame, before the layers.
     */
    boolean prepare(AssetManager assets, float k, boolean clear, float parallax, boolean motion, Runnable done) {
        int want = clear ? 1 : 0;
        long now = SystemClock.uptimeMillis();
        synchronized (lock) {
            if (ready != null) {
                if (old != null) old.recycle();
                old = art;
                art = ready;
                ready = null;
                loading = false;
                shownAt = now;
            }
            if (!loading && !failed[want] && (art == null || art.set != want)) {
                loading = true;
                int mine = generation;
                new Thread(() -> read(assets, k, want, mine, done), "Forest").start();
            }
        }
        if (art == null) return false;
        float t = motion ? Math.min(1, (now - shownAt) / (old == null ? 600f : 2000f)) : 1;
        if (t >= 1 && old != null) {
            old.recycle();
            old = null;
        }
        fade = t;
        still = parallax == lastParallax;
        lastParallax = parallax;
        return true;
    }

    private void read(AssetManager assets, float k, int set, int mine, Runnable done) {
        Art a = new Art(set);
        boolean ok = false;
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inScaled = true;
            o.inDensity = 1920;
            o.inTargetDensity = Math.max(1, Math.round(1920 * Math.min(1, k / RES)));   // never larger than the file
            for (int i = 0; i < LAYERS; i++) {
                try (InputStream in = assets.open("forest/" + (set == 1 ? "clear_" : "mist_") + NAMES[i] + ".webp")) {
                    a.layers[i] = BitmapFactory.decodeStream(in, null, o);
                }
                if (a.layers[i] == null) throw new java.io.IOException(NAMES[i]);
                a.layers[i].setDensity(Bitmap.DENSITY_NONE);
            }
            if (set == 1) for (int i = 0; i < 3; i++) a.clouds[i] = InkSky.cloud(i, 0xFFFFFFFF, 1, k);
            ok = true;
        } catch (java.io.IOException | RuntimeException | OutOfMemoryError e) {
            AppLog.w("forest: " + e);
        }
        synchronized (lock) {
            if (mine != generation) ok = false;
            else if (ok) ready = a;
            else { loading = false; failed[set] = true; }   // what was there stays, until the scenery or the screen changes
        }
        if (!ok) a.recycle();
        else if (done != null) done.run();
    }

    /**
     * The opacity to draw the art on screen with (`before` false), or the one going away, over it (true); 0: nothing to
     * draw. Each is drawn as a whole, through a layer when it isn't solid: faded one by one, the depths' hidden edges
     * would show. What's drawn next is that one.
     */
    float pass(boolean before) {
        pass = before ? old : art;
        return pass == null ? 0 : before ? 1 - fade : old == null ? fade : 1;
    }

    /** The misty set is being drawn: the sun shines through its far hills, and mist drifts between its depths. */
    boolean misty() { return pass.set == 0; }

    /** The colors for this moment: filters made again only when the look changes (at most once a minute). */
    void tint(long key, int sky1, int light, float mist) {
        if (key == tintKey) return;
        tintKey = key;
        float haze = Math.max(0, mist - 0.45f) * 0.4f + Math.max(0, mist - 0.8f) * 0.8f;
        for (int i = 0; i < LAYERS; i++) {
            float z = haze * (1 - Math.min(i, 2) * 0.32f), s = (1 - z) / 255f;
            tints[i] = new ColorMatrixColorFilter(new float[] {
                ((light >> 16) & 255) * s, 0, 0, 0, ((sky1 >> 16) & 255) * z,
                0, ((light >> 8) & 255) * s, 0, 0, ((sky1 >> 8) & 255) * z,
                0, 0, (light & 255) * s, 0, (sky1 & 255) * z,
                0, 0, 0, 1, 0});
        }
    }

    void drawClouds(Canvas c, float t, float parallax, float k) {
        if (pass.set != 1) return;
        for (int i = 0; i < CLOUDS.length; i++) {
            float[] q = CLOUDS[i];
            float x = (q[0] + (float) Math.sin(t * 2 * Math.PI / (140 + i * 35) + i * 1.7) * 60 - parallax * 8) * k, y = q[1] * k;
            dst.set(x, y, x + 1100 * q[2] * k, y + 300 * q[2] * k);
            paint.setAlpha(Math.round(255 * q[3]));
            c.drawBitmap(pass.clouds[i], null, dst, paint);
        }
    }

    /** One depth, far (0) to near (3). */
    void drawLayer(Canvas c, int i, float parallax, float k) {
        Bitmap b = pass.layers[i];
        float x = (LEFT - parallax * DEPTH[i]) * k, y = TOP[pass.set][i] * k, w = WIDTH * k, h = HEIGHT[pass.set][i] * k;
        // Pixel for pixel when it loaded at the screen's size: on whole pixels once the scene rests, so it stays sharp
        if (Math.abs(b.getWidth() - w) < 1.5f && Math.abs(b.getHeight() - h) < 1.5f) {
            w = b.getWidth();
            h = b.getHeight();
            y = Math.round(y);
            if (still) x = Math.round(x);
        }
        dst.set(x, y, x + w, y + h);
        paint.setAlpha(255);
        paint.setColorFilter(tints[i]);
        c.drawBitmap(b, null, dst, paint);
        paint.setColorFilter(null);
    }

    /** The mist drifting in front of depth `i`. */
    void drawMist(Canvas c, int i, float t, float parallax, float k, float mist, int color, Bitmap streaks) {
        float a = i < MIST_Y.length ? MIST_A[i] * mist : 0;
        if (streaks == null || a < 0.01f) return;
        paint.setColor(Ui.alpha(color | 0xFF000000, a));
        float x = ((float) Math.sin(t * 2 * Math.PI / (50 + i * 15) + i * 2) * 200 - 340 - parallax * (DEPTH[i] + 8)) * k;
        c.drawBitmap(streaks, x, MIST_Y[i] * k, paint);
        paint.setColor(0xFF000000);
    }
}
