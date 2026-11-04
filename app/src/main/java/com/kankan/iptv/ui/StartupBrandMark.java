// SPDX-License-Identifier: MIT
package com.kankan.iptv.ui;

import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import com.kankan.iptv.R;

/** Startup-only artwork. The launcher vector and the player page are not edited. */
final class StartupBrandMark {
    static final float HALF_WIDTH = 192f, HALF_HEIGHT = 96f;
    private Bitmap original, wordmark;
    private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final RectF wordBounds = new RectF(-HALF_WIDTH, -HALF_HEIGHT, HALF_WIDTH, HALF_HEIGHT);
    private final RectF originalBounds = new RectF(-128, -128, 128, 128);
    final RectF logoBounds = new RectF();
    final RectF inkBounds = new RectF();
    private final String title;
    private final float textX, textY;

    StartupBrandMark(Resources resources) {
        original = Bitmap.createBitmap(1024, 1024, Bitmap.Config.ARGB_8888);
        Drawable source = resources.getDrawable(R.drawable.ic_launcher_foreground, null).mutate();
        source.setBounds(0, 0, 1024, 1024);
        source.draw(new Canvas(original));
        Rect visible = visibleBounds(original);
        title = resources.getString(R.string.app_name);
        textPaint.setColor(0xfff8f9fc);
        textPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        textPaint.setTextSize(30f);
        Rect textInk = new Rect();
        textPaint.getTextBounds(title, 0, title.length(), textInk);
        float logoWidth = 64f, gap = 16f;
        float left = -(logoWidth + gap + textPaint.measureText(title)) * .5f;
        float scale = logoWidth / visible.width();
        float top = -visible.height() * scale * .5f;
        // Full original-square bounds, so the end frame can land on the real ImageView exactly.
        logoBounds.set(left - visible.left * scale, top - visible.top * scale,
                left + (1024 - visible.left) * scale, top + (1024 - visible.top) * scale);
        textX = left + logoWidth + gap;
        textY = -textInk.exactCenterY();
        inkBounds.set(left - 2f, Math.min(top, textY + textInk.top) - 2f,
                textX + Math.max(textPaint.measureText(title), textInk.right) + 2f,
                Math.max(-top, textY + textInk.bottom) + 2f);
        wordmark = Bitmap.createBitmap(1536, 768, Bitmap.Config.ARGB_8888);
        Canvas artwork = new Canvas(wordmark);
        artwork.scale(4f, 4f);
        artwork.translate(HALF_WIDTH, HALF_HEIGHT);
        artwork.drawBitmap(original, null, logoBounds, bitmapPaint);
        artwork.drawText(title, textX, textY, textPaint);
    }

    Bitmap original() { return original; }
    Bitmap wordmark() { return wordmark; }

    void drawOriginal(Canvas canvas, RectF bounds, float alpha) {
        bitmapPaint.setAlpha(Math.round(255f * alpha));
        canvas.drawBitmap(original, null, bounds, bitmapPaint);
    }

    void drawOriginal(Canvas canvas, float alpha) { drawOriginal(canvas, originalBounds, alpha); }

    void drawPlaySymbol(Canvas canvas, float scale, float alpha) {
        canvas.save();
        canvas.scale(1.65f * scale, 1.65f * scale);
        canvas.translate(34.75f, 3.95f);
        canvas.clipRect(-128, -128, -15, 128);
        drawOriginal(canvas, alpha);
        canvas.restore();
    }

    void drawWordmark(Canvas canvas, float alpha) {
        bitmapPaint.setAlpha(Math.round(255f * alpha));
        canvas.drawBitmap(wordmark, null, wordBounds, bitmapPaint);
    }

    void drawTitle(Canvas canvas, float alpha) {
        textPaint.setAlpha(Math.round(255f * alpha));
        canvas.drawText(title, textX, textY, textPaint);
    }

    void release() {
        // Do not recycle a bitmap while a submitted GPU frame may still reference it.
        original = null;
        wordmark = null;
    }

    private static Rect visibleBounds(Bitmap bitmap) {
        int size = bitmap.getWidth();
        int[] pixels = new int[size * size];
        bitmap.getPixels(pixels, 0, size, 0, 0, size, size);
        int left = size, top = size, right = 0, bottom = 0;
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                if ((pixels[y * size + x] >>> 24) == 0) continue;
                left = Math.min(left, x);
                top = Math.min(top, y);
                right = Math.max(right, x + 1);
                bottom = Math.max(bottom, y + 1);
            }
        }
        if (right <= left || bottom <= top) return new Rect(0, 0, size, size);
        return new Rect(Math.max(0, left - 1), Math.max(0, top - 1),
                Math.min(size, right + 1), Math.min(size, bottom + 1));
    }
}
