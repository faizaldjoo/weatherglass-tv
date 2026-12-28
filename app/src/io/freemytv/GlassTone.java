package io.freemytv;

import android.graphics.RectF;

/**
 * The transparent glass (Android 12 and older): how bright the live scene is behind each panel, read from a tiny copy
 * of it. From that, the least tint that keeps the panel's text readable, and whether the text is dark or white.
 */
final class GlassTone {
    static final int W = 96, H = 54;
    /** The least white in the glass. */
    private static final float CLEAR = 0.14f;

    final int[] px = new int[W * H];
    boolean ready;
    private float mean, spread, red, green, blue;

    /** Mean brightness (0 to 1) and color behind `r` on a w × h screen, and how much the brightness varies there. */
    private void measure(RectF r, float w, float h) {
        int x0 = clamp((int) (r.left * W / w), W - 1), x1 = clamp((int) Math.ceil(r.right * W / w), W);
        int y0 = clamp((int) (r.top * H / h), H - 1), y1 = clamp((int) Math.ceil(r.bottom * H / h), H);
        float sum = 0, squares = 0, reds = 0, greens = 0, blues = 0;
        int n = 0;
        for (int y = y0; y < Math.max(y1, y0 + 1); y++) {
            for (int x = x0; x < Math.max(x1, x0 + 1); x++) {
                int p = px[y * W + x];
                float v = (0.3f * (p >> 16 & 255) + 0.59f * (p >> 8 & 255) + 0.11f * (p & 255)) / 255;
                reds += p >> 16 & 255;
                greens += p >> 8 & 255;
                blues += p & 255;
                sum += v;
                squares += v * v;
                n++;
            }
        }
        red = reds / n;
        green = greens / n;
        blue = blues / n;
        mean = sum / n;
        spread = (float) Math.sqrt(Math.max(0, squares / n - mean * mean));
    }

    /** White text on the glass over `r`? `now`: what it has, kept near the limit so it doesn't go back and forth. */
    boolean white(RectF r, float w, float h, boolean now) {
        measure(r, w, h);
        return mean < (now ? 0.59f : 0.53f);
    }

    /** The glass's tint over `r` for dark text (`ink` 0), white text (1) or in between. */
    int tint(RectF r, float w, float h, float ink) { return tint(r, w, h, ink, 0); }

    /** `veil`: how much the scene behind the glass is dimmed (white text) or lightened (dark text) on top of what was read. */
    int tint(RectF r, float w, float h, float ink, float veil) {
        measure(r, w, h);
        int deep = smokeColor();
        mean = mean * (1 - veil) + veil * (1 - ink);
        spread *= 1 - veil;
        float dim = mean - spread, bright = mean + spread;
        // The drawer's cards are full of small text: a step darker (or lighter) than the other panels
        float goal = veil > 0 ? 0.3f : 0.36f, least = veil > 0 ? 0.05f : CLEAR, pale = veil > 0 ? 0.63f : 0.58f;
        float light = Math.max(CLEAR, Math.min(0.42f, (pale - dim) / (1 - dim)));
        if (ink <= 0) return white(light);
        // White text: a little white where the scene is dark enough for it, a little smoke where it isn't
        int smoke = bright > goal ? Math.round(255 * Math.min(0.6f, (bright - goal) / (bright - 0.12f))) << 24 | deep
                : white(Math.min(least, (goal - bright) / (1 - bright)));
        return ink >= 1 ? smoke : mix(white(light), smoke, ink);
    }

    /** The shelf's, day and night: no text on it, so almost none (as on Apple TV), a little more over a bright scene, where glass is hard to see. */
    int shelf(RectF r, float w, float h) {
        measure(r, w, h);
        return white(0.05f + 0.1f * Math.max(0, Math.min(1, (mean - 0.5f) * 4)));
    }

    /** Smoke in the scene's own color, deep and a little richer: plain black turns a misty scene muddy. */
    private int smokeColor() {
        float grey = 255 * mean, scale = 0.12f / Math.max(0.12f, mean);
        return deep(red, grey, scale) << 16 | deep(green, grey, scale) << 8 | deep(blue, grey, scale);
    }

    private static int deep(float v, float grey, float scale) {
        return clamp(Math.round((grey + (v - grey) * 2) * scale), 90);
    }

    /** The color of the flat panels: the scene's own, nearly black under white text (`ink` 1), nearly white under dark (0). */
    int flat(float ink) { return mix(palest, deepest, ink); }

    private int palest, deepest;

    /** Once per reading of the scene: `flat` is asked for every panel. */
    void readFlat() {
        measure(ALL, W, H);
        float grey = 255 * mean, scale = 0.075f / Math.max(0.12f, mean);
        deepest = 0xFF000000 | deep(red, grey, scale) << 16 | deep(green, grey, scale) << 8 | deep(blue, grey, scale);
        palest = 0xFF000000 | pale(red, grey) << 16 | pale(green, grey) << 8 | pale(blue, grey);
    }

    /** White text over the whole scene (flat panels: one color of text everywhere)? */
    boolean white(boolean now) { return white(ALL, W, H, now); }

    private static final RectF ALL = new RectF(0, 0, W, H);

    private static int pale(float v, float grey) { return clamp(Math.round(244 + (v - grey) * 0.2f), 255); }

    private static int white(float alpha) { return Math.round(255 * alpha) << 24 | 0xFFFFFF; }

    private static int clamp(int v, int max) { return Math.max(0, Math.min(max, v)); }

    private static int mix(int a, int b, float f) {
        int out = 0;
        for (int s = 24; s >= 0; s -= 8) {
            int from = a >>> s & 255, to = b >>> s & 255;
            out |= Math.round(from + (to - from) * f) << s;
        }
        return out;
    }
}
