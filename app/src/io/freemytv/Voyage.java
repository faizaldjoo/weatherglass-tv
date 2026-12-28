package io.freemytv;

import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;

/**
 * A private scenery: a crew on a cliff above the sea, under a waving flag, with their ship rocking below. Its art and its
 * name (assets/voyage, title.txt) belong to someone else, so they stay out of the repository; without them the scenery
 * isn't offered (Prefs.voyage). InkSky draws the sky, the sun and the rain around it, with these colors.
 */
final class Voyage {
    static final float HORIZON = 520;   // px at 1920

    // Through the day, at InkSky's HOURS. Colors: sky top, sky bottom, the light on the land, on the clouds, sun top, sun
    // bottom (0: no sun or moon; at noon it is above the picture). Values: as InkSky's, the last one the haze.
    static final int[][] COLORS = {
        {0xFF040A1C, 0xFF1E3C68, 0xFF46608C, 0xFF4A6494, 0xFFF8F0DA, 0xFFEBE2C8},
        {0xFF0A1228, 0xFF2A4470, 0xFF4C6690, 0xFF52699A, 0xFFF8F0DA, 0xFFEBE2C8},
        {0xFF2C3C74, 0xFFA88A9C, 0xFF8084A4, 0xFF9C90AC, 0, 0},
        {0xFF5A78B4, 0xFFFFC49C, 0xFFE8B8A8, 0xFFFFCCB0, 0xFFFF9A62, 0xFFFFAE78},
        {0xFF3F93DC, 0xFFFFEFD2, 0xFFFFF3DC, 0xFFFFF6E6, 0xFFFFF6D8, 0xFFFFF4D2},
        {0xFF0162D3, 0xFF9ADDFC, 0xFFFFFFFF, 0xFFFFFFFF, 0xFFFFFBEA, 0xFFFFFBEA},
        {0xFF2676D0, 0xFFDCEBE4, 0xFFFFF4E2, 0xFFFFF8EE, 0xFFFFF6D4, 0xFFFFF4CC},
        {0xFF4E86BE, 0xFFFFD690, 0xFFFFD9A2, 0xFFFFE2B4, 0xFFFFF0B8, 0xFFFFE8AC},
        {0xFF4A3F86, 0xFFFF9A62, 0xFFE89C84, 0xFFFFB094, 0xFFFFC078, 0xFFFFB06C},
        {0xFF1E2450, 0xFF7E5A7C, 0xFF6C6488, 0xFF7A6C92, 0, 0},
        {0xFF040A1C, 0xFF1E3C68, 0xFF46608C, 0xFF4A6494, 0xFFF8F0DA, 0xFFEBE2C8},
        {0xFF040A1C, 0xFF1E3C68, 0xFF46608C, 0xFF4A6494, 0xFFF8F0DA, 0xFFEBE2C8}};
    static final int[] SEA = {0xFF3A5684, 0xFF406090, 0xFF6A7CA4, 0xFFD8B4B4, 0xFFEAF6FF, 0xFFFFFFFF, 0xFFFBF6F0, 0xFFF6D6B0,
        0xFFDC9A9C, 0xFF585E8C, 0xFF3A5684, 0xFF3A5684};
    // The sun and the moon keep to the open sky between the clock and the flag.
    static final float[][] VALUES = {
        {1, 1, 880, 200, 40, 1, 0.02f}, {1, 0.7f, 880, 300, 40, 1, 0.02f}, {0, 0, 880, 590, 60, 0.8f, 0.03f},
        {0, 1, 880, 470, 62, 0.15f, 0.04f}, {0, 1, 880, 300, 50, 0, 0.03f}, {0, 1, 880, -70, 46, 0, 0},
        {0, 1, 880, 200, 50, 0, 0}, {0, 1, 880, 350, 58, 0, 0.03f}, {0, 1, 880, 440, 66, 0.25f, 0.04f},
        {0, 0, 880, 600, 66, 0.8f, 0.03f}, {1, 1, 880, 215, 40, 1, 0.02f}, {1, 1, 880, 200, 40, 1, 0.02f}};

    // Each weather (WeatherSky's kinds) by day and by night: sky top, sky bottom, light on the land, the clouds, the sea.
    static final int[][] DAY = {{0, 0, 0, 0, 0}, {0, 0, 0, 0, 0}, {0xFF8FA6B6, 0xFFCFDAE0, 0xFFD2DADC, 0xFFD6DDE2, 0xFFB8C6CE},
        {0xFF5F7382, 0xFFA3B2BA, 0xFFA2B0B4, 0xFFA4B0B8, 0xFF8496A2}, {0xFF252F3E, 0xFF5E6F7C, 0xFF6E7D86, 0xFF66737F, 0xFF4C5C6A},
        {0xFFCDD6D8, 0xFFE6EBEA, 0xFFDDE3E1, 0xFFE6EAEA, 0xFFCBD5D6}};
    static final int[][] NIGHT = {{0, 0, 0, 0, 0}, {0, 0, 0, 0, 0}, {0xFF0C1624, 0xFF2A3C50, 0xFF3E5268, 0xFF43566A, 0xFF34485C},
        {0xFF0A121C, 0xFF243240, 0xFF36485A, 0xFF384858, 0xFF2C3E50}, {0xFF070B13, 0xFF1A2634, 0xFF2A3A4A, 0xFF2C3A48, 0xFF22303E},
        {0xFF1A2430, 0xFF3A4856, 0xFF4A5A6A, 0xFF4E5E6E, 0xFF42525F}};
    static final float[] TINT = {0, 0, 0.94f, 0.96f, 0.97f, 0.94f};
    static final float[] HAZE = {0, 0, 0.06f, 0.12f, 0.12f, 0.42f};

    // The images: where each one's corner goes and its parallax travel (px at 1920), px at 1920 per px, share of the haze
    private static final int CLOUD = 0, SEA_ = 1, SHIP = 2, LEFT = 3, NEAR = 4, FLAG = 5;
    private static final float[][] AT = {{-80, -90, 14, 1}, {-80, 416.5f, 24, 1}, {766.1f, 536.2f, 40, 0.7f}, {-80, 650.3f, 58, 0.4f},
        {705.8f, -6.7f, 60, 0.25f}, {1268.5f, 0.4f, 60, 0.25f}};
    private static final float[] SCALE = {1.244f, 1.5f, 0.9455f, 1.244f, 1.182f, 1.182f};
    private static final float SHIP_X = 878, SHIP_Y = 764;   // the point it rocks around
    private static final float CLOUD_W = 1672 * 1.244f;
    // The wind on the flag by weather: how far it waves and how fast
    private static final float[] WAVE = {0.85f, 0.95f, 1.1f, 1.25f, 1.6f, 0.6f}, WIND = {2.2f, 2.4f, 2.6f, 3, 4.2f, 1.7f};
    private static final int COLS = 24, ROWS = 6;            // the flag's mesh
    private static final float POLE = 471, REACH = 460;      // in the flag image's own px: where it is tied, how far it reaches
    private static final float FLAG_W = 480, FLAG_H = 379;

    private final Layers art = new Layers("voyage", new String[] {"cloud", "sea", "ship", "left", "near", "flag"}, SCALE, 0);
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG), glint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shade = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final ColorMatrixColorFilter[] tints = new ColorMatrixColorFilter[AT.length];
    private final float[] mesh = new float[(COLS + 1) * (ROWS + 1) * 2];
    private final int[] folds = new int[(COLS + 1) * (ROWS + 1)];
    private long tintKey = -1;

    Voyage() {
        glint.setStrokeCap(Paint.Cap.ROUND);
        // The ship's shadow, a unit circle: soft like exp(-r²)
        shade.setShader(new RadialGradient(0, 0, 2, new int[] {0x70001020, 0x57001020, 0x29001020, 0x0C001020, 0x00001020},
                new float[] {0, 0.25f, 0.5f, 0.75f, 1}, Shader.TileMode.CLAMP));
    }

    void release() { art.release(); }

    float prepare(AssetManager assets, float k, float parallax, boolean motion, Runnable done) {
        return art.prepare(assets, k, parallax, motion, done);
    }

    boolean loaded() { return art.loaded(); }

    /** Where the sea hides the sky behind it from (px on screen). */
    float skyEnd(float k) { return art.solidFrom(SEA_, AT[SEA_][1] * k + 1); }

    /** The colors for this moment: filters made again only when the look changes (at most once a minute). */
    void tint(long key, InkSky.Look l) {
        if (key == tintKey) return;
        tintKey = key;
        for (int i = 0; i < tints.length; i++) tints[i] = Layers.light(i == CLOUD ? l.near : i == SEA_ ? l.sea : l.far, l.sky1, l.mist * AT[i][3]);
    }

    /** The clouds, swaying in place; more of them, mirrored, on a gray day. */
    void drawClouds(Canvas c, float t, float parallax, float k, boolean gray) {
        float sway = (float) Math.sin(t * 2 * Math.PI / 60) * 22;
        paint.setColorFilter(tints[CLOUD]);
        if (gray) {
            mirrored(c, -620 - parallax * 10 - sway, -60, 1.15f, k);
            mirrored(c, -700 - parallax * 11 + sway, -140, 1.05f, k);
        }
        art.draw(c, CLOUD, (AT[CLOUD][0] - parallax * AT[CLOUD][2] + sway) * k, AT[CLOUD][1] * k, paint);
        paint.setColorFilter(null);
    }

    private void mirrored(Canvas c, float x, float y, float size, float k) {
        c.save();
        c.translate((x + CLOUD_W * size) * k, y * k);
        c.scale(-size, size);
        art.draw(c, CLOUD, 0, 0, paint);
        c.restore();
    }

    private void layer(Canvas c, int i, float parallax, float k) {
        paint.setColorFilter(tints[i]);
        art.draw(c, i, (AT[i][0] - parallax * AT[i][2]) * k, AT[i][1] * k, paint);
        paint.setColorFilter(null);
    }

    /** The sea and everything on it, far to near. */
    void draw(Canvas c, InkSky.Look l, int kind, float t, float parallax, float k) {
        layer(c, SEA_, parallax, k);
        if (l.sun0 != 0 && l.sunA > 0.02f) drawGlints(c, l, t, parallax, k);

        float travel = parallax * AT[SHIP][2];
        c.save();
        c.translate((874 - travel) * k, 789 * k);
        c.scale(125 * k, 16 * k);
        c.drawCircle(0, 0, 2, shade);
        c.restore();
        c.save();
        c.translate(0, 3 * k * (float) Math.sin(t * 1.3f + 1));
        c.rotate(-1.3f * (float) Math.sin(t * 1.3f), (SHIP_X - travel) * k, SHIP_Y * k);
        layer(c, SHIP, parallax, k);
        c.restore();

        layer(c, LEFT, parallax, k);
        layer(c, NEAR, parallax, k);
        drawFlag(c, kind, t, parallax, k);
    }

    /** The sun's or the moon's light on the water: short strokes that twinkle, wider apart nearer to us. */
    private void drawGlints(Canvas c, InkSky.Look l, float t, float parallax, float k) {
        for (int i = 0; i < 44; i++) {
            float u = i / 44f, y = HORIZON + 5 + 300 * u * u;
            float r = (float) Math.sin(i * 12.9898) * 43758.547f, q = (r - (float) Math.floor(r)) * 2 - 1;   // -1..1, fixed for each
            float x = l.sx + q * Math.abs(q) * (70 + 110 * u) - parallax * 20 + 5 * (float) Math.sin(t * 0.7f + i);
            float a = l.sunA * (1 - u) * (0.35f + 0.35f * (float) Math.sin(t * 2 + i * 2.4f)), half = (7 + 20 * u) * (1.2f - Math.abs(q));
            if (a < 0.02f) continue;
            glint.setColor(Ui.alpha(l.sun0, a));
            glint.setStrokeWidth((1.6f + 2.4f * u) * k);
            c.drawLine((x - half) * k, y * k, (x + half) * k, y * k, glint);
        }
    }

    /** The flag: a ripple that runs from the pole to the torn end, on a mesh, its folds a little darker. */
    private void drawFlag(Canvas c, int kind, float t, float parallax, float k) {
        Bitmap b = art.get(FLAG, c);
        float s = SCALE[FLAG] * k, x0 = (AT[FLAG][0] - parallax * AT[FLAG][2]) * k, y0 = AT[FLAG][1] * k, wave = WAVE[kind];
        for (int i = 0, v = 0; i <= ROWS; i++) {
            for (int j = 0; j <= COLS; j++, v++) {
                float x = FLAG_W * j / COLS, y = FLAG_H * i / ROWS;
                float d = Math.max(0, Math.min(1.05f, (POLE - x) / REACH)), ph = d * 7.5f - t * WIND[kind];
                float dx = (float) Math.cos(ph) * 6 * d, dy = (float) (Math.sin(ph) * 17 * Math.pow(d, 1.2) + Math.sin(ph * 1.9f + 1) * 5 * d);
                mesh[v * 2] = x0 + (x - dx * wave) * s;
                mesh[v * 2 + 1] = y0 + (y - dy * wave) * s;
                int g = Math.round(255 * (1 - 0.13f * wave * (1 - (float) Math.cos(ph)) * Math.min(1, d * 3)));
                folds[v] = 0xFF000000 | g << 16 | g << 8 | g;
            }
        }
        paint.setColorFilter(tints[FLAG]);
        c.drawBitmapMesh(b, COLS, ROWS, mesh, 0, folds, 0, paint);
        paint.setColorFilter(null);
    }
}
