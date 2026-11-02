package com.kankan.iptv.ui;

import android.annotation.TargetApi;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.Shader;

/** API 31 boundary. Blur the sampled video alone, never the panel's text or icons. */
@TargetApi(31)
final class GlassBlur {
    private final RenderNode node = new RenderNode("glass-backdrop");
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF lastImage = new RectF(), lastBounds = new RectF();
    private Bitmap source, previousSource;
    private float lastBlend = -1, lastRadius = -1;

    void draw(Canvas canvas, Bitmap bitmap, Bitmap previous, float blend,
              RectF image, RectF bounds, float blurRadius) {
        if (source != bitmap || previousSource != previous || lastBlend != blend
                || !lastImage.equals(image) || !lastBounds.equals(bounds) || lastRadius != blurRadius) {
            // Sample beyond the contour so blurring doesn't stretch a panel's edge pixels.
            int padding = (int) Math.ceil(blurRadius * 3);
            int left = (int) Math.floor(bounds.left) - padding;
            int top = (int) Math.floor(bounds.top) - padding;
            int right = (int) Math.ceil(bounds.right) + padding;
            int bottom = (int) Math.ceil(bounds.bottom) + padding;
            node.setPosition(left, top, right, bottom);
            if (lastRadius != blurRadius) {
                node.setRenderEffect(RenderEffect.createBlurEffect(blurRadius, blurRadius, Shader.TileMode.CLAMP));
            }
            Canvas recording = node.beginRecording(right - left, bottom - top);
            try {
                recording.translate(-left, -top);
                recording.drawColor(0xff000000);
                paint.setAlpha(255);
                if (previous != null && blend < 1f) {
                    recording.drawBitmap(previous, null, image, paint);
                    paint.setAlpha(Math.round(255 * blend));
                }
                recording.drawBitmap(bitmap, null, image, paint);
                paint.setAlpha(255);
            } finally {
                node.endRecording();
            }
            source = bitmap; previousSource = previous; lastBlend = blend;
            lastImage.set(image); lastBounds.set(bounds); lastRadius = blurRadius;
        }
        canvas.drawRenderNode(node);
    }

    void clear() {
        node.discardDisplayList();
        source = null; previousSource = null;
    }
}
