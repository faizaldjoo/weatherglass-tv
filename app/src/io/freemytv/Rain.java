package io.freemytv;

import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Build;

import java.util.Random;

/**
 * The rain over the live scenes, far to near: soft curtains drifting in the distance, streaks at three depths, ripples and
 * splashes where the scene has water or ground, and the drops on the glass in front. A drop lands, grows a little and dries
 * up; the big ones slide down by fits and starts, leave a wet trail and wipe what is in their way. Everything comes from the
 * time alone (nothing is stored between frames), stamped from four small images (assets/rain) with no allocation. The stamps
 * go to the GPU in batches, one drawing call for hundreds: one by one, a storm took a small TV too long.
 */
final class Rain {
    static final int DRIZZLE = 0, RAIN = 1, STORM = 2;

    // The images: drops.webp holds 8 big ones (the first is a running drop) over 16 small; marks.webp a streak, a ripple, a splash
    static final int DROPS = 0, TRAIL = 1, MARKS = 2;
    private static final int CURTAIN = 3;
    private static final int ATLAS_W = 640, BIG_W = 80, BIG_H = 96, SMALL = 32, MARKS_W = 256;
    private static final float BIG_R = 31, SMALL_R = 11.5f;   // a drop's radius inside its cell

    // Streaks, by depth: how many (drizzle, rain, storm), length, width, speed (px at 1920), opacity
    private static final int[][] COUNT = {{46, 100, 150}, {0, 50, 84}, {0, 9, 18}};
    private static final float[] LENGTH = {58, 125, 270}, WIDTH = {3.2f, 5.5f, 13}, SPEED = {1250, 2100, 3300}, SEEN = {0.5f, 0.5f, 0.2f};
    private static final float[] SLANT = {4, 7, 13}, GUST = {1, 1.6f, 3.5f};   // degrees

    // Where the rain lands: left, right, top, bottom (px at 1920), the parallax travel there, 1 for ripples or 2 for splashes
    private static final float[][] NOWHERE = {};
    private static final float[][] PADDIES = {{740, 1240, 955, 1062, 62, 1}, {60, 420, 985, 1066, 62, 1}, {1300, 1860, 960, 1066, 62, 1}};
    private static final float[][] SHORE = {{420, 750, 610, 780, 24, 1}, {400, 740, 780, 935, 24, 1}, {190, 520, 560, 690, 24, 1}, {980, 1390, 975, 1062, 60, 2}};
    private static final int[] LANDINGS = {14, 34, 54};

    private static final int GLASS = 230, RUNNERS = 6, STEPS = 16;
    private static final int[] ON_GLASS = {90, 165, 230}, RUNNING = {1, 4, 6};
    private static final float TOP = -120, SPAN = 1080 + 700, WET = 460;   // a running drop's way down, and its trail's length

    private final Layers art = new Layers("rain", new String[] {"drops", "trail", "marks", "curtain"}, new float[] {1, 1, 1, 4}, 1);
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Rect src = new Rect();

    // The batch being gathered: four corners for each stamp
    private static final int ROOM = 360;
    private static final boolean BATCHES = Build.VERSION.SDK_INT >= 29;   // Android 9's GPU canvas can't draw vertices
    private static final short[] CORNERS = new short[ROOM * 6];
    static {
        for (int i = 0; i < ROOM; i++) {
            int v = i * 4, o = i * 6;
            CORNERS[o] = (short) v;
            CORNERS[o + 1] = CORNERS[o + 4] = (short) (v + 1);
            CORNERS[o + 2] = CORNERS[o + 3] = (short) (v + 2);
            CORNERS[o + 5] = (short) (v + 3);
        }
    }
    private final float[] at = new float[ROOM * 8], from = new float[ROOM * 8];
    private final int[] colors = new int[ROOM * 4];
    private final Paint batch = new Paint(Paint.FILTER_BITMAP_FLAG), one = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private Bitmap sheet;              // the image the batch is cut from
    private int gathered, oneColor;
    private final Bitmap[] shaded = new Bitmap[MARKS + 1];
    private final BitmapShader[] shaders = new BitmapShader[MARKS + 1];
    private final RectF dst = new RectF();
    private final float[] size = new float[GLASS], life = new float[GLASS], phase = new float[GLASS];
    private final float[] runX = new float[RUNNERS], runY = new float[RUNNERS], runR = new float[RUNNERS], runBend = new float[RUNNERS];
    private final float[] runSpeed = new float[RUNNERS], runPhase = new float[RUNNERS], runSize = new float[RUNNERS];
    private final float[] mesh = new float[(STEPS + 1) * 4];
    private ColorMatrixColorFilter tint;
    private int tintOf;
    // As the last frame had them, for the splashes in front of the scene (Splashes): how much of the rain shows, how hard it falls
    float shown;
    int level;
    private int drops = 0xFFFFFFFF, water = 0xFFFFFFFF;

    Rain() {
        Random r = new Random(41);
        for (int i = 0; i < GLASS; i++) {
            float u = r.nextFloat();
            size[i] = u < 0.62f ? 2.6f + r.nextFloat() * 3.4f : u < 0.9f ? 6 + r.nextFloat() * 6 : 12 + r.nextFloat() * 9;
            life[i] = 14 + r.nextFloat() * 26;
            phase[i] = r.nextFloat();
        }
        for (int i = 0; i < RUNNERS; i++) {
            runSpeed[i] = 60 + r.nextFloat() * 75;
            runPhase[i] = (i + 0.7f * r.nextFloat()) / RUNNERS;
            runSize[i] = 10 + r.nextFloat() * 6;
        }
    }

    void release() {
        shown = 0;
        art.release();
        batch.setShader(null);
        sheet = null;
        for (int i = 0; i < shaded.length; i++) {
            shaded[i] = null;
            shaders[i] = null;
        }
    }

    /** Starts a batch cut from image `i`. */
    void begin(Canvas c, int i) {
        sheet = art.get(i, c);
        gathered = 0;
        if (!BATCHES) return;
        if (shaded[i] != sheet) {   // just loaded, or on its way to or from the frosted glass
            shaded[i] = sheet;
            shaders[i] = new BitmapShader(sheet, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        }
        batch.setShader(shaders[i]);
    }

    /** One stamp: this part of the image (its own px) into `dst`, times `color`. */
    private void add(Canvas c, float left, float top, float right, float bottom, int color) {
        if (color >>> 24 == 0) return;
        if (!BATCHES) {
            src.set(Math.round(left), Math.round(top), Math.round(right), Math.round(bottom));
            if (one.getColorFilter() == null || (color | 0xFF000000) != oneColor) {
                oneColor = color | 0xFF000000;
                one.setColorFilter(Layers.ramp(0xFF000000, oneColor));
            }
            one.setAlpha(color >>> 24);
            c.drawBitmap(sheet, src, dst, one);
            return;
        }
        if (gathered == ROOM) end(c);
        int o = gathered * 8, v = gathered * 4;
        at[o] = at[o + 4] = dst.left;
        at[o + 2] = at[o + 6] = dst.right;
        at[o + 1] = at[o + 3] = dst.top;
        at[o + 5] = at[o + 7] = dst.bottom;
        from[o] = from[o + 4] = left;
        from[o + 2] = from[o + 6] = right;
        from[o + 1] = from[o + 3] = top;
        from[o + 5] = from[o + 7] = bottom;
        colors[v] = colors[v + 1] = colors[v + 2] = colors[v + 3] = color;
        gathered++;
    }

    void end(Canvas c) {
        if (gathered > 0) c.drawVertices(Canvas.VertexMode.TRIANGLES, gathered * 8, at, 0, from, 0, colors, 0, CORNERS, 0, gathered * 6, batch);
        gathered = 0;
    }

    /** `ground`: the scenery (Prefs.INK…), for where the rain lands. `sky` and `land`: the look's colors, for the light in the water. */
    void draw(Canvas c, AssetManager assets, int level, int ground, int sky, int land, float night, float t, float parallax, int w, int h, float k,
              boolean motion, boolean whole, Runnable onArt) {
        float shown = art.prepare(assets, k, parallax, motion, onArt);
        if (whole && shown > 0) shown = 1;
        this.shown = shown;
        this.level = level;
        if (shown <= 0) return;
        // Rain takes the sky's light; on paper white skies (the ink) it is drawn darker than the sky, as a brush would
        boolean paper = ground == Prefs.INK && lum(sky) > 0.62f;
        int water = paper ? InkSky.blend(land, sky, 0.25f) : InkSky.blend(sky, 0xFFFFFFFF, 0.55f - 0.25f * night);
        // Up close it catches more light than the rain far away
        this.water = (paper ? water : InkSky.blend(water, 0xFFFFFFFF, 0.55f)) | 0xFF000000;
        float strength = shown * (paper ? 0.62f : 1 - 0.35f * night);
        drawCurtains(c, level, InkSky.blend(sky, 0xFFFFFFFF, 0.18f * (1 - night)), shown, t, parallax, w, h, k);
        drawLandings(c, level, ground == Prefs.VOYAGE ? SHORE : ground == Prefs.TERRACES ? PADDIES : NOWHERE, water, strength, t, parallax, k);
        drawStreaks(c, level, water, strength, t, parallax, w, h, k);
        int light = InkSky.blend(sky, 0xFFFFFFFF, 0.72f - 0.42f * night) | 0xFF000000;
        drops = InkSky.blend(light, 0xFFFFFFFF, 0.4f * night) | 0xFF000000;
        if (tint == null || light != tintOf) {
            tintOf = light;
            tint = Layers.ramp(0xFF000000, light);
        }
        drawGlass(c, level, light, shown, t, -parallax * 21, k);
    }

    private static float lum(int color) {
        return (0.299f * ((color >> 16) & 255) + 0.587f * ((color >> 8) & 255) + 0.114f * (color & 255)) / 255;
    }

    /** A number from 0 to 1 that depends only on a and b. */
    static float hash(int a, int b) {
        int n = a * 374761393 + b * 668265263;
        n = (n ^ (n >>> 13)) * 1274126177;
        return ((n ^ (n >>> 16)) & 0xFFFFFF) / 16777216f;
    }

    private static float smooth(float a, float b, float x) {
        float v = Ui.clamp((x - a) / (b - a));
        return v * v * (3 - 2 * v);
    }

    /** The far rain: one wide soft image whose left and right edges meet, drifting with the wind. */
    private void drawCurtains(Canvas c, int level, int color, float shown, float t, float parallax, int w, int h, float k) {
        Bitmap b = art.get(CURTAIN, c);
        float wide = w * 1.25f, x = (float) ((t * (level == STORM ? 46.0 : 22.0) * k + parallax * 30 * k) % wide);
        x = -(x + wide) % wide;
        paint.setColor(Ui.alpha(color | 0xFF000000, shown * (level == STORM ? 0.38f : level == RAIN ? 0.3f : 0.18f)));
        for (; x < w; x += wide) {
            dst.set(x, 0, x + wide, h);
            c.drawBitmap(b, null, dst, paint);
        }
    }

    private void drawStreaks(Canvas c, int level, int color, float strength, float t, float parallax, int w, int h, float k) {
        begin(c, MARKS);
        float f = sheet.getWidth() / (float) MARKS_W;
        // The whole fall leans with the wind, which comes in gusts: the canvas turns, so every streak stays an upright stamp
        float gust = (float) (Math.sin(t * 0.37) * 0.6 + Math.sin(t * 0.91 + 1) * 0.4);
        c.save();
        c.rotate(SLANT[level] + GUST[level] * gust, w / 2f, h * 0.4f);
        for (int d = 0; d < 3; d++) {
            float reach = 1080 + 2 * 300, wide = 1920 + 2 * 220, speed = SPEED[d] * (level == STORM ? 1.2f : level == RAIN ? 1 : 0.8f);
            for (int i = 0; i < COUNT[d][level]; i++) {
                int id = d * 1000 + i;
                double way = t * speed * (0.85 + 0.3 * hash(id, 1)) / reach + hash(id, 2);
                int fall = (int) way;   // each fall somewhere else
                float y = (float) (way - fall) * reach - 300, x = hash(id, fall + 10) * wide - 220 - parallax * (40 + 50 * d);
                float s = 0.75f + 0.5f * hash(id, 3), len = LENGTH[d] * s, half = WIDTH[d] * s / 2;
                dst.set((x - half) * k, (y - len) * k, (x + half) * k, y * k);
                add(c, 0, 0, 16 * f, 160 * f, Ui.alpha(color | 0xFF000000, strength * SEEN[d] * (0.55f + 0.45f * hash(id, 4))));
            }
        }
        end(c);
        c.restore();
    }

    /** Ripples on the water and small splashes on the ground, each a moment long, somewhere else every time. */
    private void drawLandings(Canvas c, int level, float[][] places, int color, float strength, float t, float parallax, float k) {
        if (places.length == 0) return;
        begin(c, MARKS);
        float f = sheet.getWidth() / (float) MARKS_W;
        for (int i = 0; i < LANDINGS[level]; i++) {
            float[] p = places[i % places.length];
            boolean ripple = p[5] == 1;
            double way = t / (ripple ? 1.1 + 0.6 * hash(i, 1) : 0.5 + 0.4 * hash(i, 1)) + hash(i, 2);
            int turn = (int) way;
            float u = (float) (way - turn), v = hash(i, turn * 2 + 5), y = p[2] + (p[3] - p[2]) * v;
            float x = p[0] + (p[1] - p[0]) * hash(i, turn * 2 + 6) - parallax * p[4];
            float near = Ui.clamp((y - 540) / 540);   // farther up the picture is farther away
            if (ripple) {
                float half = (9 + 21 * near) * (0.25f + 0.75f * (float) Math.sqrt(u));
                dst.set((x - half) * k, (y - half * 0.4f) * k, (x + half) * k, (y + half * 0.4f) * k);
                add(c, 24 * f, 0, 104 * f, 36 * f, Ui.alpha(color | 0xFF000000, strength * 0.75f * (1 - u) * smooth(0, 0.08f, u)));
            } else {
                float half = 9 + 9 * near, up = half * 1.5f * (0.35f + 0.65f * (float) Math.sin(Math.min(1, u * 1.6f) * Math.PI / 2));
                dst.set((x - half) * k, (y - up) * k, (x + half) * k, y * k);
                add(c, 24 * f, 88 * f, 104 * f, 152 * f, Ui.alpha(color | 0xFF000000, strength * 0.7f * (1 - u)));
            }
        }
        end(c);
    }

    private void drawGlass(Canvas c, int level, int light, float shown, float t, float shift, float k) {
        int running = RUNNING[level];
        for (int i = 0; i < running; i++) {
            double way = t * runSpeed[i] / SPAN + runPhase[i];
            int turn = (int) way;
            float u = (float) (way - turn);
            // It holds on, lets go, holds on again: never backwards
            u += (float) Math.sin(u * 2 * Math.PI * 6) / (2 * (float) Math.PI * 6) * 0.94f;
            runY[i] = TOP + u * SPAN;
            runX[i] = 70 + hash(i, turn + 40) * 1780;
            runBend[i] = hash(i, turn + 80) * 6;
            runR[i] = runSize[i] * (0.85f + 0.3f * hash(i, turn + 120));
        }
        begin(c, DROPS);
        float f = sheet.getWidth() / (float) ATLAS_W;
        for (int i = 0; i < ON_GLASS[level]; i++) {
            double way = t / life[i] + phase[i];
            int turn = (int) way;
            float u = (float) (way - turn), age = u * life[i];
            float x = hash(i, turn * 2 + 200) * 1920, y = hash(i, turn * 2 + 201) * 1080;
            float r = size[i] * (level == DRIZZLE ? 0.75f : 1) * smooth(0, 0.16f, age) * (0.86f + 0.2f * u), seen = 1 - smooth(0.9f, 1, u);
            for (int j = 0; j < running && r > 0; j++) {   // wiped by a drop on its way down; new ones gather in its track
                float behind = runY[j] - y;
                if (behind < -runR[j] || behind > WET + 200 || Math.abs(x - track(j, y)) > runR[j] * 0.8f + r) continue;
                r *= smooth(WET * 0.55f, WET + 200, behind);
            }
            if (r < 0.9f || seen < 0.02f) continue;
            stamp(c, f, size[i] >= 6 ? 1 + i % 7 : -1 - i % 16, x + shift, y, r, 1, light, shown * seen, k);
        }
        end(c);
        Bitmap wet = art.get(TRAIL, c);
        paint.setColorFilter(tint);
        for (int i = 0; i < running; i++) {
            float r = runR[i], y = runY[i], top = Math.max(TOP - 60, y - WET);
            // The trail, bent along the way it came
            for (int s = 0; s <= STEPS; s++) {
                float yy = top + (y - r * 0.5f - top) * s / STEPS, x = track(i, yy) + shift, half = r * 0.72f;
                mesh[s * 4] = (x - half) * k;
                mesh[s * 4 + 2] = (x + half) * k;
                mesh[s * 4 + 1] = mesh[s * 4 + 3] = yy * k;
            }
            paint.setColor(Ui.alpha(0xFF000000, shown * 0.75f));
            c.drawBitmapMesh(wet, 1, STEPS, mesh, 0, null, 0, paint);
        }
        paint.setColorFilter(null);
        begin(c, DROPS);
        for (int i = 0; i < running; i++) {
            float r = runR[i], y = runY[i], top = Math.max(TOP - 60, y - WET);
            // Beads it left behind: they stay where they are and shrink
            for (int n = (int) Math.ceil(top / 38); n * 38 < y - r * 2.2f; n++) {
                float yy = n * 38 + 16 * hash(n, i + 7), old = (y - yy) / WET, br = (1.6f + 3.2f * hash(n, i + 9)) * (1 - 0.7f * old);
                if (hash(n, i + 11) < 0.35f || old > 1 || old < 0) continue;
                stamp(c, f, -1 - (n & 15), track(i, yy) + shift + (hash(n, i + 13) - 0.5f) * r * 0.7f, yy, br, 1, light, shown * (1 - old * old), k);
            }
            float fast = 1 + (float) Math.cos((runY[i] - TOP) / SPAN * 2 * Math.PI * 6);
            stamp(c, f, 0, track(i, y) + shift, y, r, 1.02f + 0.13f * fast, light, shown, k);
        }
        end(c);
    }

    /** Where a running drop passes at a height: down, but never straight. */
    private float track(int i, float y) {
        return runX[i] + (float) (Math.sin(y * 0.011 + runBend[i]) * 8 + Math.sin(y * 0.031 + runBend[i] * 2) * 3);
    }

    /** One drop: `cell` 0 to 7 a big one, -1 to -16 a small one. */
    private void stamp(Canvas c, float f, int cell, float x, float y, float r, float tall, int light, float seen, float k) {
        float cw = cell >= 0 ? BIG_W : SMALL, ch = cell >= 0 ? BIG_H : SMALL, left = cell >= 0 ? cell * BIG_W : (-1 - cell) * SMALL, top = cell >= 0 ? 0 : BIG_H;
        float s = r / (cell >= 0 ? BIG_R : SMALL_R) / 2;
        dst.set((x - cw * s) * k, (y - ch * s * tall) * k, (x + cw * s) * k, (y + ch * s * tall) * k);
        add(c, left * f, top * f, (left + cw) * f, (top + ch) * f, Ui.alpha(light, seen));
    }

    /** A drop in the light of the last frame, in a batch of DROPS. */
    void stamp(Canvas c, int cell, float x, float y, float r, float tall, float seen, float k) {
        stamp(c, sheet.getWidth() / (float) ATLAS_W, cell, x, y, r, tall, drops, seen, k);
    }

    /** A part of the marks' image (px of the file) in the color of the falling rain, in a batch of MARKS. */
    void mark(Canvas c, float left, float top, float right, float bottom, float x0, float y0, float x1, float y1, float seen, float k) {
        float f = sheet.getWidth() / (float) MARKS_W;
        dst.set(left * k, top * k, right * k, bottom * k);
        add(c, x0 * f, y0 * f, x1 * f, y1 * f, Ui.alpha(water, seen));
    }

    /** The end of a falling streak at x, y, leaning like the others. `up`: how far it still has to fall. */
    void streak(Canvas c, float x, float y, float up, float seen, float k) {
        float lean = (float) Math.tan(Math.toRadians(SLANT[level])), at0 = x + up * lean;
        int before = gathered;
        mark(c, at0 - 2.2f, y - up - 95, at0 + 2.2f, y - up, 0, 0, 16, 160, seen, k);
        if (gathered == before) return;   // drawn one by one (Android 9), or not at all
        int o = (gathered - 1) * 8;
        at[o] += 95 * lean * k;
        at[o + 2] += 95 * lean * k;
    }
}
