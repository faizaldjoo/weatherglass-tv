package io.freemytv;

import android.graphics.Bitmap;
import android.graphics.Canvas;

/**
 * One image of a live scene. A normal bitmap that is drawn is in memory twice, here and as the GPU's own copy; this keeps the
 * GPU's alone, and a sixteenth of the pixels for the frosted glass, which is painted off screen (HomeView.frost) and
 * blurred anyway. Small images, and those that hold only a shape, stay as they are.
 */
final class SceneImage {
    final int width, height;
    private Bitmap screen, small;   // small: null while `screen` can be drawn anywhere

    /** Takes over `b` (on a worker thread: copying it to the GPU takes a moment). */
    SceneImage(Bitmap b) {
        b.setDensity(Bitmap.DENSITY_NONE);
        width = b.getWidth();
        height = b.getHeight();
        screen = b;
        if (b.getConfig() != Bitmap.Config.ARGB_8888 || width * height < 60_000) return;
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
    }

    /** The bitmap to draw on `c`, at this image's width and height: the small one off screen. */
    Bitmap on(Canvas c) {
        return small == null || c.isHardwareAccelerated() ? screen : small;
    }

    void recycle() {
        screen.recycle();
        if (small != null) small.recycle();
    }

    static void recycle(SceneImage[] all) {
        if (all != null) for (SceneImage i : all) if (i != null) i.recycle();
    }
}
