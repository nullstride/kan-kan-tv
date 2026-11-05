// SPDX-License-Identifier: MIT
// Oil curves and interpolation adapted from apple-music-effect, Copyright 2026 Travis Fischer.
// See assets/licenses/apple-music-effect-MIT.txt.
package com.kankan.iptv.ui;

import android.annotation.TargetApi;
import android.content.res.Resources;
import android.graphics.BitmapShader;
import android.graphics.BlendMode;
import android.graphics.Canvas;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import com.kankan.iptv.R;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;

/** Native spectral oil optics over the app's own vector. */
@TargetApi(33)
final class StartupGlassShader {
    private static final int RENDER_SIZE = 1536;
    private static final float HALF_SIZE = 216f;
    private static final float RENDER_SCALE = RENDER_SIZE / (HALF_SIZE * 2f);
    private final RuntimeShader shader;
    private final StartupBrandMark brand;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int[] layerSizes = {384, 768, RENDER_SIZE};
    private final RenderNode[] layers = new RenderNode[layerSizes.length];
    private final StartupGlassScene scene;
    private final StartupGlassScene.Uniforms uniforms;

    StartupGlassShader(Resources resources, StartupBrandMark brand) {
        this.brand = brand;
        scene = new StartupGlassScene(brand);
        try (InputStream input = resources.openRawResource(R.raw.startup_glass);
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int length;
            while ((length = input.read(buffer)) != -1) output.write(buffer, 0, length);
            shader = new RuntimeShader(output.toString("UTF-8"));
        } catch (Exception error) {
            throw new IllegalStateException("Cannot initialize startup oil optics", error);
        }
        uniforms = shader::setFloatUniform;
        paint.setShader(shader);
        shader.setFloatUniform("spectralSamples", StartupGlassScene.spectralSamples());
        BitmapShader ink = new BitmapShader(brand.original(), Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        ink.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
        Matrix mapping = new Matrix();
        mapping.setScale(.25f, .25f);
        mapping.postTranslate(-128f, -128f);
        ink.setLocalMatrix(mapping);
        shader.setInputShader("mark", ink);
        BitmapShader words = new BitmapShader(brand.wordmark(), Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        words.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
        Matrix wordMapping = new Matrix();
        wordMapping.setScale(.25f, .25f);
        wordMapping.postTranslate(-StartupBrandMark.HALF_WIDTH, -StartupBrandMark.HALF_HEIGHT);
        words.setLocalMatrix(wordMapping);
        shader.setInputShader("wordmark", words);
        RenderEffect glow = RenderEffect.createColorFilterEffect(new ColorMatrixColorFilter(new float[]{
                .11f,0,0,0,0, 0,.14f,0,0,0, 0,0,.19f,0,0, 0,0,0,.20f,0
        }), RenderEffect.createBlurEffect(1.35f * RENDER_SCALE, 1.35f * RENDER_SCALE, Shader.TileMode.DECAL));
        RenderEffect bloom = RenderEffect.createBlendModeEffect(glow, RenderEffect.createOffsetEffect(0, 0), BlendMode.PLUS);
        for (int i = 0; i < layers.length; i++) {
            int half = layerSizes[i] / 2;
            layers[i] = new RenderNode("Startup oil optics " + layerSizes[i]);
            layers[i].setPosition(-half, -half, half, half);
            layers[i].setRenderEffect(bloom);
        }
    }

    void draw(Canvas canvas, float phase, float opacity) {
        // Use the reference film clock directly, including its receding symbol and settled hold.
        float filmTime = phase * 4f;
        if (filmTime >= 3.25f) {
            brand.drawWordmark(canvas, opacity);
            return;
        }
        float extent = scene.apply(filmTime, uniforms);
        paint.setAlpha(Math.round(255f * opacity));
        // Keep the same pixel density, but do not blur a full-size empty square
        // while the footprint is small. Reuse three sizes rather than reallocating every frame.
        int needed = (int)Math.ceil((extent + 5f) * 2f * RENDER_SCALE);
        int index = 0;
        while (index < layerSizes.length - 1 && layerSizes[index] < needed) index++;
        int size = layerSizes[index];
        RenderNode layer = layers[index];
        Canvas recording = layer.beginRecording(size, size);
        try {
            recording.translate(size * .5f, size * .5f);
            recording.scale(RENDER_SCALE, RENDER_SCALE);
            float drawExtent = Math.min(HALF_SIZE, extent);
            recording.drawRect(-drawExtent, -drawExtent, drawExtent, drawExtent, paint);
        } finally {
            layer.endRecording();
        }
        canvas.save();
        canvas.scale(1f / RENDER_SCALE, 1f / RENDER_SCALE);
        canvas.drawRenderNode(layer);
        canvas.restore();
    }

    void release() { for (RenderNode layer : layers) layer.discardDisplayList(); }
}
