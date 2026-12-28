package io.freemytv;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;

import java.util.Random;

/**
 * The rain landing on what stands in front of the scene: the home screen's glass shelf and the screensaver's clock. Drops
 * break on the top edge, a little water runs down the glass, and drops gather under the lower edge, swell and fall. Like
 * Rain, whose images and batches it uses, it comes from the time alone, with nothing allocated between frames.
 */
final class Splashes {
    // On the shelf's full width at once (drizzle, rain, storm), then on the clock. Few and low: more of them took the eye off the apps
    private static final int[] HITS = {5, 16, 26}, RUNS = {2, 8, 13}, BEADS = {16, 44, 64}, CLOCK_HITS = {2, 7, 11}, CLOCK_FEET = {3, 6, 8};
    private static final float SHELF_W = 1560, FALL = 0.09f, FLIGHT = 0.55f, GRAVITY = 575;   // s, s, half of px/s²
    private static final float BIG = 4.2f;   // from this radius a splash's drop is drawn as a drop, not a dot

    // The ways a drop can fly off, worked out once: sideways and up (px/s), its radius
    private static final int WAYS = 256;
    private final float[] wayX = new float[WAYS], wayY = new float[WAYS], wayR = new float[WAYS];

    // What the rain lands on (px at 1920): the shelf's glass and the rates' chip above it, or the clock's outline
    private float left, right, top, bottom, radius, chipLeft, chipRight, chipTop, chipRadius;
    private final float[] roofX = new float[1024], roofY = new float[1024], footX = new float[1024], footY = new float[1024];
    private int roofs, feet;
    private String outlined = "";
    private float outlinedSize;

    Splashes() {
        Random r = new Random(12);
        for (int i = 0; i < WAYS; i++) {
            double angle = Math.PI * (0.12 + 0.76 * r.nextFloat()), speed = 170 + 330 * Math.pow(r.nextFloat(), 1.4);
            wayX[i] = (float) (Math.cos(angle) * speed * 0.62);
            wayY[i] = (float) (Math.sin(angle) * speed);
            wayR[i] = (float) (1.7 + 4.2 * Math.pow(r.nextFloat(), 2.6));
        }
    }

    /** One glass of the shelf. `chip`: the glass above it that keeps part of it dry (may be empty). `flying`: how much of the splashes shows. Still: only the drops at rest. */
    void drawShelf(Canvas c, Rain rain, RectF glass, float glassRadius, RectF chip, int seed, float t, float seen, float flying, float k, boolean still) {
        seen *= rain.shown;
        if (seen <= 0.01f || glass.isEmpty()) return;
        left = glass.left / k;
        right = glass.right / k;
        top = glass.top / k;
        bottom = glass.bottom / k;
        radius = Math.min(glassRadius / k, (bottom - top) / 2);
        chipLeft = chip.left / k;
        chipRight = chip.right / k;
        chipTop = chip.top / k;
        chipRadius = chip.height() / 2 / k;
        float share = (right - left) / SHELF_W;
        int hits = still || flying <= 0.02f ? 0 : Math.max(1, Math.round(HITS[rain.level] * share)), runs = still ? 0 : Math.round(RUNS[rain.level] * share);
        int beads = Math.round(BEADS[rain.level] * share);
        int hanging = Math.max(1, Math.round((right - left - 2 * radius) / 62));

        rain.begin(c, Rain.MARKS);
        for (int i = 0; i < runs; i++) run(c, rain, seed + 500 + i, t, seen, k, true);
        for (int i = 0; i < hits; i++) hit(c, rain, seed + i, t, seen * flying, k, true, false);
        rain.end(c);

        rain.begin(c, Rain.DROPS);
        for (int i = 0; i < beads; i++) {
            int id = seed + 900 + i;
            double way = t / (5 + 6 * Rain.hash(id, 1)) + Rain.hash(id, 2);
            int turn = (int) way;
            float u = (float) (way - turn), x = left + 14 + Rain.hash(id, turn + 5) * (right - left - 28), in = corner(x) + 8;
            float y = top + in + Rain.hash(id, turn + 6) * (bottom - top - 2 * in);
            rain.stamp(c, -1 - (i & 15), x, y, (1.8f + 3.6f * Rain.hash(id, 3)) * Math.min(1, u * 8), 1, 0.9f * seen * Math.min(1, (1 - u) * 6), k);
        }
        for (int i = 0; i < runs; i++) run(c, rain, seed + 500 + i, t, seen, k, false);
        for (int i = 0; i <= hanging; i++) {
            int id = seed + 300 + i;
            if (Rain.hash(id, 8) < (rain.level == Rain.DRIZZLE ? 0.7f : 0.45f)) continue;
            hang(c, rain, id, left + radius + i * (right - left - 2 * radius) / hanging, bottom, 30, 7, t, seen, k, 400, still);
        }
        for (int i = 0; i < hits; i++) hit(c, rain, seed + i, t, seen * flying, k, true, true);
        rain.end(c);
    }

    /** The clock's digits, as they were just drawn with `p` at x, base (px on screen). */
    void drawClock(Canvas c, Rain rain, String s, float x, float base, Paint p, float t, float k, boolean still) {
        if (rain.shown <= 0.01f) return;
        if (!s.equals(outlined) || p.getTextSize() != outlinedSize) outline(s, p, k);
        if (roofs == 0 || feet == 0) return;
        c.save();
        c.translate(x, base);
        int hits = CLOCK_HITS[rain.level], hanging = CLOCK_FEET[rain.level];
        if (!still) {
            rain.begin(c, Rain.MARKS);
            for (int i = 0; i < hits; i++) hit(c, rain, 7000 + i, t, rain.shown, k, false, false);
            rain.end(c);
        }
        rain.begin(c, Rain.DROPS);
        for (int i = 0; i < hanging; i++) {
            int id = 8000 + i, turn = (int) (t / hangTime(id) + Rain.hash(id, 2)), at = (int) ((i + Rain.hash(id, turn + 4)) / hanging * feet);
            // Gone before it reaches the line of text below
            hang(c, rain, id, footX[at], footY[at], 0, 4.5f, t, rain.shown, k, 40, still);
        }
        if (!still) for (int i = 0; i < hits; i++) hit(c, rain, 7000 + i, t, rain.shown, k, false, true);
        rain.end(c);
        c.restore();
    }

    /** How far the shelf's edge curves in at x. */
    private float corner(float x) {
        float d = Math.max(0, Math.max(left + radius - x, x - (right - radius)));
        return radius - (float) Math.sqrt(Math.max(0, radius * radius - d * d));
    }

    /** The first glass the rain meets at x. */
    private float roof(float x) {
        if (x <= chipLeft || x >= chipRight) return top + corner(x);
        float d = Math.max(0, Math.max(chipLeft + chipRadius - x, x - (chipRight - chipRadius)));
        return chipTop + chipRadius - (float) Math.sqrt(Math.max(0, chipRadius * chipRadius - d * d));
    }

    /** One drop of rain: it falls, breaks and flies apart. `drops`: only the drops big enough to look like one; else the rest. */
    private void hit(Canvas c, Rain rain, int id, float t, float seen, float k, boolean shelf, boolean drops) {
        float every = 0.62f + 0.5f * Rain.hash(id, 1);
        double way = t / every + Rain.hash(id, 2);
        int turn = (int) way;
        float u = (float) (way - turn) * every - FALL;
        if (u > FLIGHT || drops && u < 0) return;
        float x, y, big;
        if (shelf) {
            x = left + 16 + Rain.hash(id, turn + 9) * (right - left - 32);
            y = roof(x);
            big = 0.5f + 0.4f * Rain.hash(id, turn + 30);
        } else {
            int at = (int) (Rain.hash(id, turn + 9) * roofs);
            x = roofX[at];
            y = roofY[at];
            big = 0.45f + 0.35f * Rain.hash(id, turn + 30);
        }
        if (u < 0) {
            rain.streak(c, x, y, -u * 2600, 0.75f * seen, k);
            return;
        }
        float gone = u / FLIGHT;
        if (!drops && u < 0.24f) {   // the crown, for a moment
            float q = u / 0.24f, half = (11 + 13 * q) * big, up = half * 1.45f * (0.45f + 0.55f * Math.min(1, q * 1.5f));
            rain.mark(c, x - half, y + 2 - up, x + half, y + 2, 24, 88, 104, 152, 0.45f * (1 - q * q) * seen, k);
        }
        float fade = 0.8f * (1 - gone * gone) * seen;
        int n = 5 + (int) (5 * Rain.hash(id, turn + 31)), first = (int) (Rain.hash(id, turn + 32) * WAYS);
        for (int j = 0; j < n; j++) {
            int i = (first + j) % WAYS;
            float r = wayR[i] * (0.35f + 0.65f * big);
            if (r > BIG != drops) continue;
            float px = x + wayX[i] * big * u, py = y - 3 - wayY[i] * big * u + GRAVITY * u * u;
            if (shelf ? px > left && px < right && py > roof(px) - 1 : py > y + 26) continue;   // back on the glass
            if (drops) rain.stamp(c, 1 + (i & 3), px, py, r, 1.05f, fade, k);
            else rain.mark(c, px - r, py - r, px + r, py + r, 60, 93, 68, 101, fade, k);   // one dot of the crown's
        }
    }

    /** Water running down the glass, behind the apps: its trail, or the drop. */
    private void run(Canvas c, Rain rain, int id, float t, float seen, float k, boolean trail) {
        double way = t / (2.2f + 2.4f * Rain.hash(id, 1)) + Rain.hash(id, 2);
        int turn = (int) way;
        float u = (float) (way - turn), x = left + 22 + Rain.hash(id, turn + 9) * (right - left - 44), r = 2.6f + 2.4f * Rain.hash(id, turn + 4);
        float in = corner(x) + r, from = top + in, y = from + u * u * (3 - 2 * u) * (bottom - top - 2 * in), fade = seen * Math.min(1, (1 - u) * 10);
        if (trail) rain.mark(c, x - r * 0.8f, Math.max(from - r, y - 26 - 40 * Rain.hash(id, turn + 3)), x + r * 0.8f, y, 0, 0, 16, 160, 0.3f * fade, k);
        else rain.stamp(c, 0, x, y, r, 1.25f, 0.95f * fade, k);
    }

    private static float hangTime(int id) { return 2.6f + 3.2f * Rain.hash(id, 1); }

    /** A drop under an edge: it swells, stretches and lets go, and is gone `reach` px further down. */
    private void hang(Canvas c, Rain rain, int id, float x, float y, float around, float size, float t, float seen, float k, float reach, boolean still) {
        float every = hangTime(id);
        double way = t / every + Rain.hash(id, 2);
        int turn = (int) way;
        float u = (float) (way - turn), r = size + 6 * Rain.hash(id, turn + 5);
        if (still) u = Math.min(u, 0.8f);
        x += (Rain.hash(id, turn + 4) - 0.5f) * around;
        if (u < 0.86f) {
            float q = u / 0.86f, grown = r * (0.3f + 0.7f * Math.min(1, q * 1.25f)), tall = 1 + 0.5f * q * q * q * q * q;
            rain.stamp(c, 0, x, y + grown * 0.55f * tall, grown, tall, 0.97f * seen, k);
            return;
        }
        float s = (u - 0.86f) * every, down = 750 * s * s;
        if (down < reach) rain.stamp(c, 0, x, y + r * 0.8f + down, r * 0.8f, 1.2f, 0.95f * seen * (1 - down / reach), k);
    }

    /** Finds where the digits face up and where they end below, from a small picture of them: once a minute. */
    private void outline(String s, Paint p, float k) {
        outlined = s;
        outlinedSize = p.getTextSize();
        roofs = feet = 0;
        float scale = 960 / 1920f / k, size = outlinedSize * scale;   // half of 1920's px, on any screen
        int bw = Math.min(roofX.length, (int) Math.ceil(p.measureText(s) * scale) + 4), base = (int) Math.ceil(size), bh = base + 6;
        if (bw < 12 || bh < 12) return;
        Bitmap b;
        try {
            b = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
        } catch (OutOfMemoryError e) {
            return;   // no splashes this minute
        }
        Canvas c = new Canvas(b);
        c.scale(scale, scale);
        c.drawText(s, 0, base / scale, p);
        int[] px = new int[bw * bh];
        b.getPixels(px, 0, bw, 0, 0, bw, bh);
        b.recycle();
        int[] first = new int[bw], last = new int[bw];
        for (int x = 0; x < bw; x++) {
            first[x] = last[x] = -1;
            for (int y = 0; y < bh; y++) {
                if (Color.alpha(px[y * bw + x]) < 128) continue;
                if (first[x] < 0) first[x] = y;
                last[x] = y;
            }
        }
        for (int x = 2; x < bw - 2; x++) {
            int a = x - 2, z = x + 2;
            if (first[a] >= 0 && first[x] >= 0 && first[z] >= 0 && Math.abs(first[a] - first[z]) < 5) {
                roofX[roofs] = x * 2;
                roofY[roofs++] = (first[x] - base) * 2;
            }
            if (last[a] > base - 8 && last[x] > base - 8 && last[z] > base - 8 && Math.abs(last[a] - last[z]) < 4) {
                footX[feet] = x * 2;
                footY[feet++] = (last[x] + 1 - base) * 2;
            }
        }
    }
}
