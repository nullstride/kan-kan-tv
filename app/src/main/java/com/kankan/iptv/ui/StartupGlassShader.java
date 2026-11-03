package com.kankan.iptv.ui;

import android.annotation.TargetApi;
import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RuntimeShader;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Matrix;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import com.kankan.iptv.R;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;

/** An oil lens over the app's own monochrome logo; no background plate survives the reveal. */
@TargetApi(33)
final class StartupGlassShader {
    private final RuntimeShader shader;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    StartupGlassShader(Resources resources) {
        try (InputStream input = resources.openRawResource(R.raw.startup_glass);
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int length;
            while ((length = input.read(buffer)) != -1) output.write(buffer, 0, length);
            shader = new RuntimeShader(output.toString("UTF-8"));
        } catch (Exception error) {
            throw new IllegalStateException("Cannot initialize startup glass", error);
        }
        paint.setShader(shader);
        // Rasterize the existing pure-color vector once. During the travelling
        // wave, wavelengths follow different rays; at rest they share one sample
        // again, preserving the original silver-white mark exactly.
        Bitmap mark = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888);
        Drawable logo = resources.getDrawable(R.drawable.ic_launcher_foreground, null).mutate();
        logo.setBounds(0, 0, 512, 512);
        logo.draw(new Canvas(mark));
        BitmapShader ink = new BitmapShader(mark, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        ink.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
        Matrix mapping = new Matrix();
        mapping.setScale(.5f, .5f);
        mapping.postTranslate(-128f, -128f);
        ink.setLocalMatrix(mapping);
        shader.setInputShader("mark", ink);
    }

    void draw(Canvas canvas, float radius, float phase, float viewportW, float viewportH, float opacity) {
        paint.setAlpha(Math.round(255f * opacity));
        shader.setFloatUniform("radius", radius);
        shader.setFloatUniform("viewport", viewportW, viewportH);
        shader.setFloatUniform("phase", phase);
        // The optical region disappears after flattening; only the logo remains.
        canvas.drawRect(-144, -144, 144, 144, paint);
    }
}
