package com.kankan.iptv.ui;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;

/** Photo-specific water matte and wash underlay; all pixels are prepared once per source. */
final class CoastalSurf {
    private final Bitmap source, wash, cleared, matte;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint maskPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final CoastalMotion motion;
    private final int left, top, width, height;

    CoastalSurf(Bitmap photo) {
        source = photo;
        left = Math.round(photo.getWidth() * .20f);
        top = Math.round(photo.getHeight() * .50f);
        width = Math.max(2, Math.round(photo.getWidth() * .34f));
        height = Math.max(2, photo.getHeight() - top);
        int[] pixels = new int[width * height], clean = new int[pixels.length], alpha = new int[pixels.length];
        int[] offshore = new int[photo.getHeight()];
        photo.getPixels(pixels, 0, width, left, top, width, height);
        photo.getPixels(offshore, 0, 1, Math.round(photo.getWidth() * .62f), 0, 1, photo.getHeight());
        float[] water = new float[pixels.length];
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) {
            int i = y * width + x, pixel = pixels[i];
            water[i] = CoastalMotion.waterCoverage(pixel);
            float area = CoastalMotion.areaCoverage((float) (left + x) / photo.getWidth(),
                    (float) (top + y) / photo.getHeight());
            alpha[i] = (Math.round(255 * water[i] * area) << 24) | 0x00ffffff;
            float foam = CoastalMotion.foamCoverage(pixel) * .60f;
            int sea = offshore[top + y];
            int r = mix((pixel >> 16) & 255, (sea >> 16) & 255, foam);
            int g = mix((pixel >> 8) & 255, (sea >> 8) & 255, foam);
            int b = mix(pixel & 255, sea & 255, foam);
            clean[i] = 0xff000000 | (r << 16) | (g << 8) | b;
        }
        wash = Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888);
        cleared = Bitmap.createBitmap(clean, width, height, Bitmap.Config.ARGB_8888);
        matte = Bitmap.createBitmap(alpha, width, height, Bitmap.Config.ARGB_8888);
        motion = new CoastalMotion(width, height, water);
        maskPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
    }

    boolean uses(Bitmap photo) { return source == photo; }

    void draw(Canvas canvas, float progress) {
        motion.update(progress);
        int position = canvas.save();
        canvas.translate(left, top);
        int layer = canvas.saveLayer(0, 0, width, height, null);
        canvas.drawBitmap(cleared, 0, 0, paint);
        canvas.drawBitmapMesh(wash, CoastalMotion.COLUMNS, CoastalMotion.ROWS,
                motion.vertices, 0, motion.colors, 0, paint);
        canvas.drawBitmap(matte, 0, 0, maskPaint);
        canvas.restoreToCount(layer);
        canvas.restoreToCount(position);
    }

    private static int mix(int a, int b, float t) { return Math.round(a + (b - a) * t); }
}
