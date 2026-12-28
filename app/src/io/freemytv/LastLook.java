package io.freemytv;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Picture;
import android.graphics.RectF;

/**
 * The live scene as it was when the home screen went away. Its images leave the memory then, and take a moment to load
 * on the way back: this one still (1280 px wide at most, 3.5 MB, only on the GPU) stands in for them, instead of a bare sky.
 */
final class LastLook {
    private static final int WIDTH = 1280, NEAR = 28;
    private Bitmap image;
    private int art, color;      // the scenery it shows, and the color it gave the glass: the light of that moment
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);

    boolean on() { return image != null; }

    void drop() {
        if (image != null) image.recycle();
        image = null;
    }

    /** Paints `sky` (w x h, with its images loaded) once more, into a still. On the main thread. */
    void take(InkSky sky, int w, int h, int code, float hour, long ms, float parallax, boolean motion) {
        drop();
        int tw = Math.min(WIDTH, w), th = Math.round(h * (float) tw / w);
        Picture picture = new Picture();
        try {
            Canvas c = picture.beginRecording(tw, th);
            c.scale((float) tw / w, (float) th / h);
            SceneImage.toGpu = sky.whole = true;   // a Picture's canvas says it isn't the GPU's, but this one is replayed there
            try {
                sky.draw(c, code, hour, ms, parallax, motion);
            } finally {
                SceneImage.toGpu = sky.whole = false;
                picture.endRecording();
            }
            image = Bitmap.createBitmap(picture, tw, th, Bitmap.Config.HARDWARE);
            art = Prefs.art();
            color = sky.glassColor(code, hour);
        } catch (RuntimeException | OutOfMemoryError e) {
            AppLog.w("last look: " + e);
        }
    }

    /** Whether it still looks like the scene does now: the same scenery, in much the same light and weather. */
    boolean fits(int art, int color) {
        if (image == null || art != this.art) return false;
        for (int s = 0; s <= 16; s += 8) if (Math.abs((color >> s & 255) - (this.color >> s & 255)) > NEAR) return false;
        return true;
    }

    void draw(Canvas c, RectF dst, float alpha) {
        paint.setAlpha(Math.round(255 * Ui.clamp(alpha)));
        c.drawBitmap(image, null, dst, paint);
    }
}
