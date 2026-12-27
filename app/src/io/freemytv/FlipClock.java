package io.freemytv;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;

/**
 * The live wallpaper's flip clock (Theme → Clock style): two white split-flap cards, the hour and the minute, over a dark
 * bar with the date and the weather. When a number changes its card turns: the top half falls to the hinge, then the
 * new bottom half falls into place. HomeView draws the shadows, the weather icon and the strip under it.
 */
final class FlipClock {
    static final int FLIP_MS = 640;
    /** Its size, in its own units (the `u` of layout). */
    static final float WIDTH = 772, HEIGHT = 538;
    static final float RADIUS = 23, BAR_RADIUS = 16;
    private static final float CARD_W = 349, CARD_H = 338, BAR_TOP = 368, PAD = 36;
    // The stacked cards' edges showing above and below the front one: inset, grey
    private static final float[] EDGE = {0, 4, 7.5f, 11};
    private static final int[] EDGE_COLOR = {0xFF9A9A9D, 0xFFEDEDEF, 0xFFA8A8AB};
    private static final float NARROW = 0.82f;   // the digits, taller than they are wide

    final RectF hour = new RectF(), minute = new RectF(), bar = new RectF();
    /** Where the weather icon goes: over the bar and the cards' lower corners. */
    float iconX, iconY, iconSize;

    private final RectF face = new RectF(), edge = new RectF();
    private final Paint card = new Paint(Paint.ANTI_ALIAS_FLAG), flat = new Paint(Paint.ANTI_ALIAS_FLAG),
            dark = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Paint digits, big, small;
    private float u, digitBase;
    private String hh = "", mm = "", oldHh = "", oldMm = "";
    private long flipAt = -1;
    private String date = "", condition = "", temp = "", range = "";
    private float dateSize, conditionSize, line1, line2;

    void layout(float unit, float x, float y) {
        u = unit;
        if (digits == null) {
            digits = Ui.numbers(Ui.displayMedium, 100, 0xFF000000);
            digits.setTextScaleX(NARROW);
            digits.setTextAlign(Paint.Align.CENTER);
            big = Ui.numbers(Ui.light, 100, 0xFFFFFFFF);
            big.setTextAlign(Paint.Align.RIGHT);
            small = Ui.text(Ui.medium, 100, 0xFFFFFFFF);
        }
        digits.setTextSize(306 * u);
        big.setTextSize(74 * u);
        hour.set(x, y, x + CARD_W * u, y + CARD_H * u);
        minute.set(x + (WIDTH - CARD_W) * u, y, x + WIDTH * u, y + CARD_H * u);
        bar.set(x, y + BAR_TOP * u, x + WIDTH * u, y + HEIGHT * u);
        float top = hour.top + EDGE[3] * u, bottom = hour.bottom - EDGE[3] * u;
        // White above the hinge, a step darker right below it, white again at the foot
        card.setShader(new LinearGradient(0, top, 0, bottom, new int[] {0xFFFDFDFD, 0xFFE8E8EA, 0xFFCACACD, 0xFFE4E4E6, 0xFFFAFAFA},
                new float[] {0, 0.498f, 0.502f, 0.8f, 1}, Shader.TileMode.CLAMP));
        dark.setShader(new LinearGradient(0, bar.top, 0, bar.bottom, new int[] {0xFF4A4A4C, 0xFF343436, 0xFF1F1F21, 0xFF141416, 0xFF232325},
                new float[] {0, 0.06f, 0.498f, 0.502f, 1}, Shader.TileMode.CLAMP));
        // The digits catch the same light: grey at their top and right below the hinge, black elsewhere
        float mid = (top + bottom) / 2, cap = Ui.cap(digits) / 2;
        digits.setShader(new LinearGradient(0, mid - cap, 0, mid + cap, new int[] {0xFF48484A, 0xFF0A0A0B, 0xFF000000, 0xFF77777A, 0xFF0C0C0D, 0xFF000000},
                new float[] {0, 0.3f, 0.498f, 0.502f, 0.75f, 1}, Shader.TileMode.CLAMP));
        digitBase = (top + bottom) / 2 + Ui.halfCap(digits);
        iconSize = 186 * u;
        iconX = bar.centerX();
        iconY = bar.top + 24 * u;
    }

    /** The bar's text. Without the weather (empty texts) only the date shows, in the middle of the bar's height. */
    void text(String date, String condition, String temp, String range) {
        this.date = date;
        this.condition = condition;
        this.temp = temp;
        this.range = range;
        boolean weather = !temp.isEmpty();
        float width = (WIDTH - 2 * PAD) * u;
        small.setTextSize(35 * u);
        float right = small.measureText(range);
        // Long words shrink before they reach the icon or the day's range
        dateSize = fit(date, 33 * u, weather ? width / 2 - iconSize * WeatherIcons.ASPECT / 2 : width);
        conditionSize = fit(condition, 35 * u, width - right - 24 * u);
        small.setTextSize(33 * u);
        line1 = weather ? bar.top + 60 * u : bar.centerY() + Ui.halfCap(small);
        line2 = bar.bottom - 27 * u;
    }

    private float fit(String s, float size, float room) {
        small.setTextSize(size);
        float w = small.measureText(s);
        return w > room && w > 0 ? size * Math.max(0.5f, room / w) : size;
    }

    /** "16:48". With `flip`, the cards whose number changed turn, from `now` on. */
    void time(String clock, long now, boolean flip) {
        int colon = clock.indexOf(':');
        String h = colon < 0 ? clock : clock.substring(0, colon), m = colon < 0 ? "" : clock.substring(colon + 1);
        if (h.equals(hh) && m.equals(mm)) return;
        oldHh = hh;
        oldMm = mm;
        hh = h;
        mm = m;
        flipAt = flip && !oldHh.isEmpty() ? now : -1;
    }

    boolean flipping(long now) {
        return flipAt >= 0 && now - flipAt < FLIP_MS + 50;
    }

    void draw(Canvas c, long now) {
        float p = flipAt < 0 ? 1 : Ui.clamp((now - flipAt) / (float) FLIP_MS);
        if (p >= 1) flipAt = -1;
        drawCard(c, hour, oldHh, hh, p);
        drawCard(c, minute, oldMm, mm, p);
        c.drawRoundRect(bar, BAR_RADIUS * u, BAR_RADIUS * u, dark);
        float left = bar.left + PAD * u, right = bar.right - PAD * u;
        small.setTextAlign(Paint.Align.LEFT);
        small.setTextSize(dateSize);
        c.drawText(date, left, line1, small);
        if (temp.isEmpty()) return;
        small.setTextSize(conditionSize);
        c.drawText(condition, left, line2, small);
        small.setTextSize(35 * u);
        small.setTextAlign(Paint.Align.RIGHT);
        c.drawText(range, right, line2, small);
        c.drawText(temp, right, bar.top + 81 * u, big);
    }

    private void drawCard(Canvas c, RectF r, String from, String to, float p) {
        for (int i = 0; i < EDGE_COLOR.length; i++) {
            float side = (i == 2 ? 1.5f : 3) * u;
            edge.set(r.left + side, r.top + EDGE[i] * u, r.right - side, r.bottom - EDGE[i] * u);
            flat.setColor(EDGE_COLOR[i]);
            c.drawRoundRect(edge, RADIUS * u, RADIUS * u, flat);
        }
        face.set(r.left, r.top + EDGE[3] * u, r.right, r.bottom - EDGE[3] * u);
        if (p >= 1 || from.equals(to)) {
            half(c, to, true, 1, 0);
            half(c, to, false, 1, 0);
        } else {
            // Falling like a real flap: slowly off the top, fast past the hinge, and down
            float a = p * p * (3 - 2 * p) * 180;
            half(c, to, true, 1, a < 90 ? 0.25f * (1 - a / 90) : 0);
            half(c, from, false, 1, a < 90 ? 0 : 0.3f * (a - 90) / 90);
            float turn = Math.abs((float) Math.cos(Math.toRadians(a)));
            if (turn > 0.01f) half(c, a < 90 ? from : to, a < 90, turn, 0.35f * (1 - turn));
        }
        float y = face.centerY(), line = Math.max(1, 1.5f * u);
        flat.setColor(0xFF949497);
        c.drawRect(face.left, y - line, face.right, y, flat);
        flat.setColor(0xFFF0F0F2);
        c.drawRect(face.left, y, face.right, y + line, flat);
    }

    /** One half of a card with its number, squeezed toward the hinge by `turn` and darkened by `shade`. */
    private void half(Canvas c, String s, boolean top, float turn, float shade) {
        float y = face.centerY();
        c.save();
        if (turn < 1) c.scale(1, turn, face.centerX(), y);
        c.clipRect(face.left, top ? face.top : y, face.right, top ? y : face.bottom);
        c.drawRoundRect(face, RADIUS * u, RADIUS * u, card);
        c.drawText(s, face.centerX(), digitBase, digits);
        if (shade > 0.01f) {
            flat.setColor(Ui.alpha(0xFF000000, shade));
            c.drawRoundRect(face, RADIUS * u, RADIUS * u, flat);
        }
        c.restore();
    }
}
