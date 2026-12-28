package io.freemytv;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Build;

/**
 * One image of a live scene. A normal bitmap that is drawn is in memory twice, here and as the GPU's own copy; this keeps the
 * GPU's alone, and a sixteenth of the pixels for the frosted glass, which is painted off screen (HomeView.frost) and
 * blurred anyway. Small images, and those that hold only a shape, stay as they are.
 * The scenes' images are mostly see-through, and the GPU pays for clear pixels as for any others (a 1 GB TCL's took 18 ms a
 * frame, over the 16.7 there are), so only the parts that hold something are drawn (`parts`).
 */
final class SceneImage {
    final int width, height;
    /** The first row from which the image is solid all the way down, but for SIDE px at its sides and foot, which must be off screen (height: none). */
    final int solidFrom;
    private static final int CELL = 32, SIDE = 8;
    static boolean toGpu;         // what is drawn now is being recorded for the GPU, whatever its canvas says (LastLook)
    private Bitmap screen, small;   // small: null while `screen` can be drawn anywhere
    // The parts that hold something, as rectangles of two triangles each: corners in the image's px, and on screen
    private float[] parts, at;
    private short[] corners;
    private BitmapShader shader;
    private Rect trim;                    // a shape: the rectangle that holds it (null: all of it)
    private final RectF inner = new RectF();

    /** Takes over `b` (on a worker thread: copying it to the GPU takes a moment). */
    SceneImage(Bitmap b) {
        b.setDensity(Bitmap.DENSITY_NONE);
        width = b.getWidth();
        height = b.getHeight();
        screen = b;
        if (b.getConfig() != Bitmap.Config.ARGB_8888 || width * height < 60_000) {
            solidFrom = height;
            trim = trimmed(b);
            return;
        }
        solidFrom = findParts(b);
        Bitmap gpu = null, quarter = null;
        try {
            quarter = Bitmap.createScaledBitmap(b, Math.max(1, width / 4), Math.max(1, height / 4), true);
            gpu = b.copy(Bitmap.Config.HARDWARE, false);
        } catch (RuntimeException | OutOfMemoryError e) {
            AppLog.w("scene image: " + e);
        }
        if (gpu == null || quarter == null) {   // no room on the GPU: the plain bitmap does
            if (gpu != null) gpu.recycle();
            if (quarter != null) quarter.recycle();
            return;
        }
        gpu.setDensity(Bitmap.DENSITY_NONE);
        quarter.setDensity(Bitmap.DENSITY_NONE);
        screen = gpu;
        small = quarter;
        b.recycle();
        if (parts != null) shader = new BitmapShader(gpu, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
    }

    /** The rectangle that holds what a mask shows, with a clear pixel around it; null if that is most of it. */
    private static Rect trimmed(Bitmap b) {
        if (b.getConfig() != Bitmap.Config.ALPHA_8) return null;
        int w = b.getWidth(), h = b.getHeight(), left = w, top = h, right = 0, bottom = 0;
        int[] line = new int[w];
        for (int y = 0; y < h; y++) {
            b.getPixels(line, 0, w, 0, y, w, 1);
            for (int x = 0; x < w; x++) {
                if (line[x] >>> 24 == 0) continue;
                left = Math.min(left, x);
                right = Math.max(right, x + 1);
                top = Math.min(top, y);
                bottom = y + 1;
            }
        }
        if (right == 0) return null;
        Rect r = new Rect(Math.max(0, left - 1), Math.max(0, top - 1), Math.min(w, right + 1), Math.min(h, bottom + 1));
        return (long) r.width() * r.height() < w * (long) h * 0.9f ? r : null;
    }

    /** Finds the cells that hold something, joined into rectangles, if leaving the others out is worth it. Returns solidFrom. */
    private int findParts(Bitmap b) {
        int cols = (width + CELL - 1) / CELL, rows = (height + CELL - 1) / CELL, solid = height;
        boolean[] full = new boolean[cols * rows];
        int[] line = new int[width];
        boolean allSolid = true;
        for (int y = height - 1; y >= 0; y--) {
            b.getPixels(line, 0, width, 0, y, width, 1);
            for (int x = 0; x < width; x++) {
                int a = line[x] >>> 24;
                if (a < 255 && x >= SIDE && x < width - SIDE && y < height - SIDE) allSolid = false;
                if (a == 0) continue;
                // A pixel also shows in its neighbors when the image moves by part of a pixel
                for (int cy = Math.max(0, y - 1) / CELL; cy <= Math.min(height - 1, y + 1) / CELL; cy++) {
                    for (int cx = Math.max(0, x - 1) / CELL; cx <= Math.min(width - 1, x + 1) / CELL; cx++) full[cy * cols + cx] = true;
                }
            }
            if (allSolid) solid = y;
        }
        float[] found = new float[cols * rows * 8];
        int n = 0, area = 0;
        for (int cy = 0; cy < rows; cy++) {
            for (int cx = 0; cx < cols; cx++) {
                if (!full[cy * cols + cx]) continue;
                int x1 = cx, y1 = cy + 1;
                while (x1 < cols && full[cy * cols + x1]) x1++;
                grow:
                for (; y1 < rows; y1++) {
                    for (int x = cx; x < x1; x++) if (!full[y1 * cols + x]) break grow;
                }
                for (int y = cy; y < y1; y++) java.util.Arrays.fill(full, y * cols + cx, y * cols + x1, false);
                float left = cx * CELL, top = cy * CELL, right = Math.min(width, x1 * CELL), bottom = Math.min(height, y1 * CELL);
                found[n] = found[n + 4] = left;
                found[n + 2] = found[n + 6] = right;
                found[n + 1] = found[n + 3] = top;
                found[n + 5] = found[n + 7] = bottom;
                n += 8;
                area += (right - left) * (bottom - top);
            }
        }
        if (Build.VERSION.SDK_INT < 29 || n == 0 || width * height - area < 30_000) return solid;   // Android 9 can't draw them on the GPU
        parts = java.util.Arrays.copyOf(found, n);
        at = new float[n];
        corners = new short[n / 8 * 6];
        for (int i = 0, v = 0; i < corners.length; i += 6, v += 4) {
            corners[i] = (short) v;
            corners[i + 1] = corners[i + 3] = (short) (v + 1);
            corners[i + 2] = corners[i + 5] = (short) (v + 2);
            corners[i + 4] = (short) (v + 3);
        }
        return solid;
    }

    /** Draws the image over `dst`. */
    void draw(Canvas c, RectF dst, Paint paint) {
        if (trim != null) {
            float sx = dst.width() / width, sy = dst.height() / height;
            inner.set(dst.left + trim.left * sx, dst.top + trim.top * sy, dst.left + trim.right * sx, dst.top + trim.bottom * sy);
            c.drawBitmap(screen, trim, inner, paint);
            return;
        }
        if (shader == null || !gpu(c)) {
            c.drawBitmap(on(c), null, dst, paint);
            return;
        }
        float sx = dst.width() / width, sy = dst.height() / height;
        for (int i = 0; i < at.length; i += 2) {
            at[i] = dst.left + parts[i] * sx;
            at[i + 1] = dst.top + parts[i + 1] * sy;
        }
        Shader before = paint.getShader();
        paint.setShader(shader);
        c.drawVertices(Canvas.VertexMode.TRIANGLES, at.length, at, 0, parts, 0, null, 0, corners, 0, corners.length, paint);
        paint.setShader(before);
    }

    /** The bitmap to draw on `c`, at this image's width and height: the small one off screen. */
    Bitmap on(Canvas c) {
        return small == null || gpu(c) ? screen : small;
    }

    private static boolean gpu(Canvas c) { return toGpu || c.isHardwareAccelerated(); }

    void recycle() {
        screen.recycle();
        if (small != null) small.recycle();
    }

    static void recycle(SceneImage[] all) {
        if (all != null) for (SceneImage i : all) if (i != null) i.recycle();
    }
}
