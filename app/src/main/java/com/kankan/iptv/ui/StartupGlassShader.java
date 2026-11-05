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
    private static final Curve ICON_RADIUS = new Curve(.05f,.1f, .12f,.29f, .21f,.415f, .42f,.478f, .75f,.526f, 1.17f,.54f);
    private static final Curve ICON_HEIGHT = new Curve(.05f,0, .12f,.1f, .21f,.1507f, .45f,.1796f, .75f,.2432f, 1f,.245f, 1.15f,.22f, 1.3f,.022f);
    private static final Curve ICON_SETTLE = new Curve(.21f,0, .6f,.7379f, 1f,1f);
    private static final Curve ICON_RING = new Curve(.1f,0, .2f,.012f, .3f,.008f, .42f,0, .5f,0, .62f,.012f, .85f,.008f, 1f,0);
    private static final Curve ICON_REACH = new Curve(.1f,.05f, .42f,.05f, .55f,.03f, .63f,.07f, .8f,.16f, 1f,.26f);
    private static final Curve ICON_RECEDE = new Curve(1.2f,1f, 1.24f,.973f, 1.273f,.926f,
            1.307f,.87f, 1.34f,.814f, 1.373f,.743f, 1.407f,.612f, 1.44f,.426f, 1.465f,.3f);
    private static final Curve WORD_RADIUS = new Curve(0,.15f, .135f,.24f, .295f,.35f, .375f,.4f, .6f,.5f, .94f,.66f, 1.2f,.65f, 1.5f,.62f, 1.8f,.6f);
    private static final Curve WORD_HEIGHT = new Curve(0,.0136f, .135f,.041f, .295f,.0682f, .375f,.0864f, .6f,.0385f, .94f,.0409f, 1.2f,.012f, 1.6f,0);
    private static final Curve WORD_RING = new Curve(.7f,0, .9f,.003f, 1f,.003f, 1.2f,.0035f, 1.45f,.0025f, 1.62f,0);
    private static final Curve WORD_GLOSS = new Curve(.25f,1, .42f,.1f, .6f,0);
    private final RuntimeShader shader;
    private final StartupBrandMark brand;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int[] layerSizes = {384, 768, RENDER_SIZE};
    private final RenderNode[] layers = new RenderNode[layerSizes.length];
    private final float[] wordInkBounds = new float[4];

    StartupGlassShader(Resources resources, StartupBrandMark brand) {
        this.brand = brand;
        try (InputStream input = resources.openRawResource(R.raw.startup_glass);
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int length;
            while ((length = input.read(buffer)) != -1) output.write(buffer, 0, length);
            shader = new RuntimeShader(output.toString("UTF-8"));
        } catch (Exception error) {
            throw new IllegalStateException("Cannot initialize startup oil optics", error);
        }
        paint.setShader(shader);
        shader.setFloatUniform("spectralSamples", spectralSamples());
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
        wordInkBounds[0] = brand.inkBounds.left / 100f;
        wordInkBounds[1] = brand.inkBounds.top / 100f;
        wordInkBounds[2] = brand.inkBounds.right / 100f;
        wordInkBounds[3] = brand.inkBounds.bottom / 100f;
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
        boolean word = filmTime >= 1.465f;
        float t = word ? filmTime - 1.465f : filmTime;
        // Begin the word shot at the receded symbol's scale, then open to the full line.
        // A full-width dome on the cut makes the small opening look like a heavy grey disc.
        float spread = word ? mix(1.15f, 1.9f, ease(0f, .35f, t)) : 1f;
        float settle = word ? ease(.375f, .58f, t) : ICON_SETTLE.at(t);
        float radius = word ? WORD_RADIUS.at(t) : ICON_RADIUS.at(t);
        float height = word ? WORD_HEIGHT.at(t) * .92f : ICON_HEIGHT.at(t) * .9f;
        float ringWidth = (word ? .06f : .02f) * spread;
        float ringReach = word ? 0f : ICON_REACH.at(t);
        float extent = (radius * spread + ringReach + 4f * ringWidth) * 100f;
        float fade = word ? mix(.3f, 1f, ease(0, .035f, t)) : ease(.04f, .25f, t);
        float gloss = word ? .42f * WORD_GLOSS.at(t) : 1f - .85f * ease(1.2f, 1.465f, t);
        shader.setFloatUniform("filmTime", filmTime);
        float logoScale = word ? 1f : ICON_RECEDE.at(t);
        shader.setFloatUniform("logoScale", logoScale);
        shader.setFloatUniform("sourceBounds", word ? wordInkBounds[0] : -.4f * logoScale,
                word ? wordInkBounds[1] : -.5f * logoScale,
                word ? wordInkBounds[2] : .4f * logoScale,
                word ? wordInkBounds[3] : .5f * logoScale);
        shader.setFloatUniform("shot", word ? 1f : 0f);
        shader.setFloatUniform("shotFade", fade);
        // Transient circular footprints, with no permanent glass container.
        // The horizontal wordmark is wider, but its strokes are not taller.
        // Widen the footprint without doubling the dome's vertical thickness.
        shader.setFloatUniform("lens", radius * spread, height);
        shader.setFloatUniform("opticalDepth", spread);
        shader.setFloatUniform("profile", word ? 0f : mix(.4597f,.1004f,settle),
                word ? 0f : mix(.7245f,.4008f,settle), word ? mix(2f,11.67f,settle) : 45f,
                word ? mix(.8f,2.84f,settle) : .2f);
        shader.setFloatUniform("ring", (word ? WORD_RING.at(t) : ICON_RING.at(t)) * spread,
                ringWidth, word ? .06f * spread : 0f, ringReach);
        shader.setFloatUniform("ringPhase", word ? t * .08f * 6.2831853f / .06f : 0f);
        shader.setFloatUniform("ripple", word ? .005f * (float)Math.exp(-t / .5f) * (1f-settle) : 0f,
                .08f * spread, t * .4f * 6.2831853f / .08f, .9f);
        shader.setFloatUniform("look", word ? 56f * mix(.2f,1f,ease(.375f,.58f,t)) : 85f * mix(.3f,1f,ease(.1f,.21f,t)),
                word ? .3f : .9f, word ? 0f : 1.4f, gloss);
        shader.setFloatUniform("lighting", word ? 2f : 4f, word ? .12f : 6f, word ? .9f : 0f, .45f);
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
    private static float mix(float a, float b, float t) { return a + (b - a) * t; }
    private static float ease(float a, float b, float t) { return StartupIntroView.smooth(a, b, t); }

    /** Fixed 24-band CIE response and Cauchy coefficients, evaluated once on the CPU. */
    private static float[] spectralSamples() {
        float[] samples = new float[24 * 4];
        double[] sums = new double[3];
        for (int i = 0; i < 24; i++) {
            double wavelength = .38 + (.72 - .38) * (i + .5) / 24;
            double l = wavelength * 1000;
            double x = 1.056 * lobe(l,599.8,37.9,31.0) + .362 * lobe(l,442,16,26.7)
                    - .065 * lobe(l,501.1,20.4,26.2);
            double y = .821 * lobe(l,568.8,46.9,40.5) + .286 * lobe(l,530.9,16.3,31.1);
            double z = 1.217 * lobe(l,437,11.8,36) + .681 * lobe(l,459,26,13.8);
            samples[4*i] = (float)(3.2406*x - 1.5372*y - .4986*z);
            samples[4*i+1] = (float)(-.9689*x + 1.8758*y + .0415*z);
            samples[4*i+2] = (float)(.0557*x - .2040*y + 1.0570*z);
            samples[4*i+3] = (float)(.0044 * (1/(wavelength*wavelength) - 1/(.5893*.5893)));
            for (int channel = 0; channel < 3; channel++) sums[channel] += samples[4*i+channel];
        }
        for (int i = 0; i < 24; i++) {
            for (int channel = 0; channel < 3; channel++) samples[4*i+channel] /= sums[channel];
        }
        return samples;
    }

    private static double lobe(double x, double centre, double left, double right) {
        double t = (x - centre) / (x < centre ? left : right);
        return Math.exp(-.5 * t * t);
    }

    /** Monotone C1 film curves. Tangents are allocated once, never during drawing. */
    private static final class Curve {
        private final float[] keys, slopes;
        Curve(float... keys) {
            this.keys = keys;
            int n = keys.length / 2;
            slopes = new float[n];
            float[] d = new float[n - 1];
            for (int i = 0; i < n - 1; i++) {
                d[i] = (keys[2*i + 3] - keys[2*i + 1]) / (keys[2*i + 2] - keys[2*i]);
            }
            for (int i = 1; i < n - 1; i++) slopes[i] = (d[i - 1] + d[i]) * .5f;
            for (int i = 0; i < n - 1; i++) {
                if (d[i] == 0f) {
                    slopes[i] = 0f;
                    slopes[i + 1] = 0f;
                    continue;
                }
                float a = slopes[i] / d[i], b = slopes[i + 1] / d[i];
                if (a < 0f) slopes[i] = 0f;
                if (b < 0f) slopes[i + 1] = 0f;
                float r = (float) Math.hypot(a, b);
                if (r > 3f) {
                    slopes[i] = 3f * a * d[i] / r;
                    slopes[i + 1] = 3f * b * d[i] / r;
                }
            }
        }
        float at(float t) {
            int n = slopes.length;
            if (t <= keys[0]) return keys[1];
            if (t >= keys[2*n - 2]) return keys[2*n - 1];
            int i = 0;
            while (t > keys[2*i + 2]) i++;
            float h = keys[2*i + 2] - keys[2*i];
            float s = (t - keys[2*i]) / h, s2 = s*s, s3 = s2*s;
            return (2*s3 - 3*s2 + 1) * keys[2*i + 1] + (s3 - 2*s2 + s) * h * slopes[i]
                    + (-2*s3 + 3*s2) * keys[2*i + 3] + (s3 - s2) * h * slopes[i + 1];
        }
    }
}
