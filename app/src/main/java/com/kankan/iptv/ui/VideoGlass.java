package com.kankan.iptv.ui;

import android.app.Activity;
import android.animation.ValueAnimator;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.BitmapDrawable;
import android.os.*;
import android.util.Log;
import android.view.*;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Button;
import android.content.pm.ApplicationInfo;
import com.kankan.iptv.R;
import java.util.ArrayList;
import java.util.List;

/** One scene capture shared by every panel; never captures UI or changes the player. */
final class VideoGlass {
    private final ViewGroup video;
    private final ImageView preview;
    private final List<View> panels = new ArrayList<>();
    private final List<GlassDrawable> materials = new ArrayList<>();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final HandlerThread workerThread = new HandlerThread("video-glass");
    private final Handler worker;
    private final GlassCaptureGate gate = new GlassCaptureGate();
    private Bitmap backdrop;
    private Bitmap previousBackdrop;
    private long framePublishedAt, lastCaptureAt;
    private static final long LIVE_INTERVAL_MS = 30L;
    private static final long BLEND_MS = 32L;
    private View sourceView;
    private final int[] videoPosition = new int[2];
    private int videoWidth, videoHeight;
    private boolean advanced;
    private boolean hardwareBlur;
    private boolean compatibilityOptics;
    private GlassCompat compatibilityRenderer;
    private int opticalSignature;
    private final boolean debug;
    private final boolean reference;
    private int captures, published, discarded;
    private float lightX = -1;
    private float lightY = -1;
    private ValueAnimator lightAnimation;

    void focus(View target) {
        if (target == null || target.getWidth() == 0) return;
        int[] location = new int[2];
        target.getLocationOnScreen(location);
        illuminate(location[0] + target.getWidth() / 2f, location[1] + target.getHeight() / 2f);
    }

    void illuminate(float screenX) {
        illuminate(screenX, -1f);
    }

    void illuminate(float screenX, float screenY) {
        if (lightAnimation != null) lightAnimation.cancel();
        if (lightX < 0 || (Build.VERSION.SDK_INT >= 26 && !ValueAnimator.areAnimatorsEnabled())) {
            lightX = screenX;
            if (screenY >= 0f) lightY = screenY;
            invalidatePanels(); refreshStaticOptics(); return;
        }
        final float startX = lightX;
        final float startY = lightY >= 0f ? lightY : screenY;
        final float endY = screenY >= 0f ? screenY : lightY;
        lightAnimation = ValueAnimator.ofFloat(0f, 1f);
        lightAnimation.setDuration(190);
        lightAnimation.setInterpolator(SettingsFocusAnimator.fluidInterpolator());
        lightAnimation.addUpdateListener(a -> {
            float f = (float) a.getAnimatedValue();
            lightX = startX + (screenX - startX) * f;
            if (startY >= 0f && endY >= 0f) lightY = startY + (endY - startY) * f;
            invalidatePanels(); refreshStaticOptics();
        });
        lightAnimation.start();
    }

    VideoGlass(ViewGroup video, ImageView preview, View... panels) {
        this.video = video;
        this.preview = preview;
        debug = (video.getContext().getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0;
        reference = debug && video.getContext() instanceof Activity
                && ((Activity) video.getContext()).getIntent().getBooleanExtra("glass_reference", false);
        boolean forceFallback = debug && video.getContext() instanceof Activity
                && ((Activity) video.getContext()).getIntent().getBooleanExtra("glass_force_fallback", false);
        advanced = Build.VERSION.SDK_INT >= 33 && !forceFallback;
        hardwareBlur = Build.VERSION.SDK_INT >= 31 && !forceFallback;
        compatibilityOptics = !forceFallback;
        workerThread.start();
        worker = new Handler(workerThread.getLooper());
        for (View panel : panels) addPanel(panel, false);
        if (debug) Log.i("VideoGlass", "backend=" + (advanced ? "AGSL" : compatibilityOptics ? "OpenGL" : hardwareBlur ? "RenderEffect" : "CPU")
                + " optics=" + (reference ? "upstream" : advanced ? "linguang-5dp" : "20261027"));
    }

    void addPanel(View panel, boolean regular) {
        if (panels.contains(panel)) return;
        GlassDrawable material = new GlassDrawable(panel, regular);
        panels.add(panel);
        materials.add(material);
        panel.setBackground(material);
        protectText(panel);
    }

    void removePanel(View panel) {
        int index = panels.indexOf(panel);
        if (index < 0) return;
        GlassDrawable material = materials.remove(index);
        panels.remove(index);
        if (material.lens != null) material.lens.clear();
        if (material.blur != null) material.blur.clear();
        material.opticalFrame = material.previousOpticalFrame = null;
        panel.setBackground(null);
    }

    private void protectText(View view) {
        if (view instanceof TextView && !(view instanceof Button)) {
            GlassForeground.protect((TextView) view, view.isSelected() || view.isFocused());
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) protectText(group.getChildAt(i));
        }
    }

    void start() { gate.start(); video.removeCallbacks(tick); main.removeCallbacks(tick); main.post(tick); }
    void stop() {
        if (lightAnimation != null) lightAnimation.cancel();
        gate.stop();
        video.removeCallbacks(tick);
        main.removeCallbacks(tick);
        if (debug) Log.i("VideoGlass", "stopped captures=" + captures
                + " published=" + published + " discarded=" + discarded);
    }
    void clear() {
        gate.invalidate();
        backdrop = null;
        previousBackdrop = null;
        sourceView = null;
        for (GlassDrawable material : materials) {
            if (material.lens != null) material.lens.clear();
            if (material.blur != null) material.blur.clear();
            material.opticalFrame = material.previousOpticalFrame = null;
        }
        opticalSignature = 0;
        worker.post(() -> { if (compatibilityRenderer != null) compatibilityRenderer.clear(); });
        lastCaptureAt = 0;
        invalidatePanels();
        if (gate.isActive()) { video.removeCallbacks(tick); main.removeCallbacks(tick); main.post(tick); }
    }
    void release() {
        stop(); gate.release(); clear();
        worker.post(() -> { if (compatibilityRenderer != null) compatibilityRenderer.release(); });
        workerThread.quitSafely();
    }
    private void invalidatePanels() { for (View panel : panels) panel.invalidate(); }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!gate.isActive()) return;
            boolean visible = false;
            for (View panel : panels) visible |= panel.isShown();
            boolean live = visible && !preview.isShown();
            long now = SystemClock.uptimeMillis();
            long interval = advanced ? LIVE_INTERVAL_MS : compatibilityOptics || hardwareBlur ? 40L : 80L;
            if (visible && (!live || now - lastCaptureAt >= interval)) {
                lastCaptureAt = now;
                capture();
            }
            boolean blending = live && previousBackdrop != null && now - framePublishedAt <= blendDuration() + 17L;
            if (blending) invalidatePanels();
            if (blending) video.postOnAnimation(this);
            else if (live) main.postDelayed(this, Math.max(16L, interval - (now - lastCaptureAt)));
            else main.postDelayed(this, 250L);
        }
    };

    private void capture() {
        View renderer = preview.isShown() ? preview : findRenderer(video);
        if (renderer == null || renderer.getWidth() == 0 || renderer.getHeight() == 0) return;
        boolean still = renderer == preview;
        if (renderer != sourceView || videoWidth != renderer.getWidth() || videoHeight != renderer.getHeight()) {
            gate.invalidate();
            backdrop = null;
            previousBackdrop = null;
            sourceView = renderer;
            videoWidth = renderer.getWidth(); videoHeight = renderer.getHeight();
        }
        if (still && backdrop != null) { refreshStaticOptics(); return; }
        int token = gate.begin();
        if (token < 0) return;
        int longest = advanced ? (still ? 1920 : 960) : compatibilityOptics ? 960 : hardwareBlur ? 640 : 320;
        int rw = renderer.getWidth(), rh = renderer.getHeight();
        float ratio = (float) longest / Math.max(rw, rh);
        Bitmap sample = Bitmap.createBitmap(Math.max(1, Math.round(rw * ratio)),
                Math.max(1, Math.round(rh * ratio)), Bitmap.Config.ARGB_8888);
        int[] position = new int[2];
        renderer.getLocationOnScreen(position);
        captures++;
        final long started = SystemClock.uptimeMillis();
        try {
            if (still) {
                Drawable drawable = preview.getDrawable();
                if (drawable instanceof BitmapDrawable) {
                    // Copy immutable photo pixels off the UI thread; never call View.draw on a worker.
                    Bitmap photo = ((BitmapDrawable) drawable).getBitmap();
                    Matrix transform = new Matrix();
                    transform.setRectToRect(new RectF(0, 0, photo.getWidth(), photo.getHeight()),
                            new RectF(drawable.getBounds()), Matrix.ScaleToFit.FILL);
                    transform.postConcat(preview.getImageMatrix());
                    transform.postTranslate(preview.getPaddingLeft(), preview.getPaddingTop());
                    transform.postScale((float) sample.getWidth() / rw, (float) sample.getHeight() / rh);
                    worker.post(() -> {
                        new Canvas(sample).drawBitmap(photo, transform, new Paint(Paint.FILTER_BITMAP_FLAG));
                        main.post(() -> process(sample, position, rw, rh, token, renderer, started));
                    });
                } else {
                    Canvas canvas = new Canvas(sample);
                    canvas.scale((float) sample.getWidth() / rw, (float) sample.getHeight() / rh);
                    preview.draw(canvas);
                    process(sample, position, rw, rh, token, renderer, started);
                }
            } else if (renderer instanceof SurfaceView && Build.VERSION.SDK_INT >= 24) {
                SurfaceView surface = (SurfaceView) renderer;
                Surface output = surface.getHolder().getSurface();
                if (output == null || !output.isValid()) { reject(sample, token); return; }
                PixelCopy.request(surface, sample, result -> {
                    if (result == PixelCopy.SUCCESS) process(sample, position, rw, rh, token, renderer, started);
                    else reject(sample, token);
                }, main);
            } else if (renderer instanceof TextureView && ((TextureView) renderer).isAvailable()) {
                Bitmap result = ((TextureView) renderer).getBitmap(sample);
                if (result == null) reject(sample, token);
                else process(sample, position, rw, rh, token, renderer, started);
            } else reject(sample, token);
        } catch (IllegalArgumentException | IllegalStateException e) {
            reject(sample, token);
        }
        if (debug && (captures <= 3 || captures % 150 == 0))
            Log.d("VideoGlass", "capture-main-ms=" + (SystemClock.uptimeMillis() - started)
                    + " count=" + captures + " source=" + renderer.getClass().getSimpleName());
    }

    private void reject(Bitmap sample, int token) {
        gate.finish(token);
        sample.recycle();
        discarded++;
    }

    private void process(Bitmap sample, int[] position, int width, int height, int token, View renderer, long started) {
        boolean optics = !advanced && compatibilityOptics;
        boolean gpu = (advanced || hardwareBlur) && video.isHardwareAccelerated();
        List<OpticalShot> shots = optics ? opticalShots(position, width, height) : null;
        worker.post(() -> {
            GlassCompat.Frame optical = optics ? renderOptics(sample, shots) : null;
            if (!gpu && optical == null) blurFallback(sample);
            final GlassCompat.Frame frame = optical;
            main.post(() -> {
                if (!gate.finish(token) || renderer != sourceView
                        || renderer.getWidth() != width || renderer.getHeight() != height
                        || (renderer == preview) != preview.isShown()) {
                    sample.recycle(); discarded++; return;
                }
                previousBackdrop = renderer == preview ? null : backdrop;
                backdrop = sample; // Immutable after publication; HWUI owns its remaining lifetime.
                framePublishedAt = SystemClock.uptimeMillis();
                videoPosition[0] = position[0]; videoPosition[1] = position[1];
                videoWidth = width; videoHeight = height;
                if (frame != null) publishOptics(frame, shots);
                published++;
                invalidatePanels();
                if (gate.isActive() && previousBackdrop != null && !preview.isShown()) {
                    video.removeCallbacks(tick);
                    main.removeCallbacks(tick);
                    video.postOnAnimation(tick);
                }
                if (debug && (published <= 3 || published % 150 == 0))
                    Log.d("VideoGlass", "published=" + published + " age-ms="
                            + (SystemClock.uptimeMillis() - started));
            });
        });
    }

    private long blendDuration() { return advanced ? BLEND_MS : compatibilityOptics || hardwareBlur ? 48L : 80L; }

    private float frameBlend() {
        return previousBackdrop == null ? 1f : Math.min(1f,
                (float) (SystemClock.uptimeMillis() - framePublishedAt) / blendDuration());
    }

    private static final class OpticalShot {
        final GlassDrawable material;
        final GlassCompat.Panel panel;
        OpticalShot(GlassDrawable material, GlassCompat.Panel panel) { this.material = material; this.panel = panel; }
    }

    private List<OpticalShot> opticalShots(int[] sourcePosition, int width, int height) {
        List<OpticalShot> shots = new ArrayList<>();
        int[] location = new int[2];
        for (GlassDrawable material : materials) {
            View panel = material.panel;
            int w = panel.getWidth(), h = panel.getHeight();
            if (!panel.isShown() || w == 0 || h == 0) continue;
            panel.getLocationOnScreen(location);
            float x = sourcePosition[0] - location[0], y = sourcePosition[1] - location[1];
            float localLightY = (material.regular || h > w) && lightY >= 0f ? lightY - location[1] : Float.NaN;
            shots.add(new OpticalShot(material, new GlassCompat.Panel(new RectF(x, y, x + width, y + height),
                    w, h, panel.getResources().getDisplayMetrics().density,
                    lightX < 0 ? w * .25f : lightX - location[0], localLightY, material.regular || h > w,
                    DeviceUi.isPhone(panel.getContext()) && panel.getId() == R.id.glass_top_bar)));
        }
        return shots;
    }

    private static int signature(List<OpticalShot> shots) {
        int value = 1;
        for (OpticalShot shot : shots) {
            GlassCompat.Panel panel = shot.panel;
            value = 31 * value + System.identityHashCode(shot.material);
            value = 31 * value + panel.width; value = 31 * value + panel.height;
            value = 31 * value + panel.image.hashCode();
            value = 31 * value + Float.floatToIntBits(panel.lightX);
            value = 31 * value + Float.floatToIntBits(panel.lightY);
        }
        return value;
    }

    private GlassCompat.Frame renderOptics(Bitmap sample, List<OpticalShot> shots) {
        if (shots.isEmpty()) return null;
        try {
            if (compatibilityRenderer == null) {
                compatibilityRenderer = new GlassCompat(video.getResources());
                Log.i("VideoGlass", "optical-renderer=OpenGL ES 2; shared liquidglass shader");
            }
            List<GlassCompat.Panel> panels = new ArrayList<>();
            for (OpticalShot shot : shots) panels.add(shot.panel);
            return compatibilityRenderer.render(sample, panels);
        } catch (RuntimeException error) {
            if (compatibilityRenderer != null) { compatibilityRenderer.release(); compatibilityRenderer = null; }
            main.post(() -> compatibilityOptics = false);
            Log.w("VideoGlass", "Compatibility optics unavailable; frosted glass", error);
            return null;
        }
    }

    private void publishOptics(GlassCompat.Frame frame, List<OpticalShot> shots) {
        opticalSignature = signature(shots);
        for (int i = 0; i < shots.size(); i++) {
            GlassDrawable material = shots.get(i).material;
            if (!materials.contains(material)) continue;
            material.previousOpticalFrame = material.opticalFrame;
            material.previousOpticalTile.set(material.opticalTile);
            material.opticalFrame = frame.bitmap;
            material.opticalTile.set(frame.tiles[i]);
        }
    }

    private void refreshStaticOptics() {
        if (advanced || !compatibilityOptics || backdrop == null || !preview.isShown() || !gate.isActive()) return;
        List<OpticalShot> shots = opticalShots(videoPosition, videoWidth, videoHeight);
        if (signature(shots) == opticalSignature) return;
        int token = gate.begin();
        if (token < 0) return;
        Bitmap sample = backdrop;
        worker.post(() -> {
            GlassCompat.Frame frame = renderOptics(sample, shots);
            main.post(() -> {
                if (!gate.finish(token) || sample != backdrop || frame == null) return;
                publishOptics(frame, shots); invalidatePanels();
            });
        });
    }

    private static void blurFallback(Bitmap sample) {
        int w = sample.getWidth(), h = sample.getHeight();
        int[] source = new int[w * h], target = new int[w * h];
        sample.getPixels(source, 0, w, 0, 0, w, h);
        for (int pass = 0; pass < 2; pass++) {
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
                int red = 0, green = 0, blue = 0;
                for (int offset = -3; offset <= 3; offset++) {
                    int sx = pass == 1 ? x : Math.max(0, Math.min(w - 1, x + offset));
                    int sy = pass == 1 ? Math.max(0, Math.min(h - 1, y + offset)) : y;
                    int color = source[sy * w + sx];
                    red += (color >> 16) & 255; green += (color >> 8) & 255; blue += color & 255;
                }
                target[y * w + x] = 0xff000000 | ((red / 7) << 16) | ((green / 7) << 8) | (blue / 7);
            }
            int[] swap = source; source = target; target = swap;
        }
        sample.setPixels(source, 0, w, 0, 0, w, h);
    }

    private View findRenderer(View view) {
        if (view instanceof SurfaceView || view instanceof TextureView) return view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = findRenderer(group.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    private final class GlassDrawable extends Drawable {
        private final View panel;
        private final boolean regular;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Path clip = new Path();
        private final int[] position = new int[2];
        private final RectF bounds = new RectF(), imageBounds = new RectF();
        private GlassLens lens;
        private GlassBlur blur;
        private Bitmap opticalFrame, previousOpticalFrame;
        private final Rect opticalTile = new Rect(), previousOpticalTile = new Rect();

        GlassDrawable(View panel, boolean regular) {
            this.panel = panel;
            this.regular = regular;
            if (advanced) {
                try { lens = new GlassLens(panel.getResources(), reference); }
                catch (RuntimeException e) { advanced = false; Log.w("VideoGlass", "AGSL unavailable; readable fallback", e); }
            }
        }

        @Override public void draw(Canvas canvas) {
            bounds.set(getBounds());
            float density = panel.getResources().getDisplayMetrics().density;
            float radius = Math.min(28 * density, bounds.height() / 2);
            boolean drawer = regular || bounds.height() > bounds.width();
            panel.getLocationOnScreen(position);
            float x = videoPosition[0] - position[0], y = videoPosition[1] - position[1];
            imageBounds.set(x, y, x + videoWidth, y + videoHeight);
            boolean gpu = advanced && lens != null && canvas.isHardwareAccelerated() && backdrop != null;
            if (gpu) {
                try {
                    float localLightY = drawer && lightY >= 0f ? lightY - position[1] : Float.NaN;
                    lens.draw(canvas, backdrop, previousBackdrop, frameBlend(), imageBounds, bounds, density, radius, drawer,
                            lightX < 0 ? bounds.width() * .25f : lightX - position[0], localLightY,
                            DeviceUi.isPhone(panel.getContext()) && panel.getId() == R.id.glass_top_bar);
                }
                catch (RuntimeException e) {
                    advanced = false; gpu = false;
                    lens.clear(); lens = null;
                    Log.w("VideoGlass", "AGSL draw failed; readable fallback", e);
                }
            }
            clip.reset(); clip.addRoundRect(bounds, radius, radius, Path.Direction.CW);
            canvas.save(); canvas.clipPath(clip);
            boolean optical = !gpu && compatibilityOptics && backdrop != null && opticalFrame != null;
            if (optical) {
                paint.setColor(Color.WHITE);
                float blend = frameBlend();
                if (previousOpticalFrame != null && blend < 1f) {
                    canvas.drawBitmap(previousOpticalFrame, previousOpticalTile, bounds, paint);
                    paint.setAlpha(Math.round(255 * blend));
                }
                canvas.drawBitmap(opticalFrame, opticalTile, bounds, paint);
                paint.setAlpha(255);
            }
            if (!gpu && !optical) {
                boolean blurred = false;
                if (backdrop != null && hardwareBlur && canvas.isHardwareAccelerated()) {
                    try {
                        if (blur == null) blur = new GlassBlur();
                        blur.draw(canvas, backdrop, previousBackdrop, frameBlend(), imageBounds, bounds,
                                (drawer ? 9f : 3f) * density);
                        blurred = true;
                    } catch (RuntimeException e) {
                        hardwareBlur = false;
                        if (blur != null) blur.clear();
                        Log.w("VideoGlass", "GPU blur unavailable; CPU glass", e);
                    }
                }
                if (!blurred && backdrop != null) {
                    paint.setColor(Color.BLACK);
                    canvas.drawRect(bounds, paint);
                    float blend = frameBlend();
                    if (previousBackdrop != null && blend < 1f) {
                        canvas.drawBitmap(previousBackdrop, null, imageBounds, paint);
                        paint.setAlpha(Math.round(255 * blend));
                    }
                    canvas.drawBitmap(backdrop, null, imageBounds, paint);
                    paint.setAlpha(255);
                } else if (backdrop == null) {
                    // A failed/unsupported capture must not turn the video into an opaque card.
                    paint.setColor(0x8810141b);
                    canvas.drawRect(bounds, paint);
                }
            }
            if (!gpu && !optical) {
                // Neutral dimming preserves the programme's colours; reading surfaces get more protection.
                paint.setShader(new LinearGradient(0, 0, bounds.width() * .3f, bounds.height(),
                        drawer ? new int[]{0x60000000, 0x78000000, 0x80000000}
                                : new int[]{0x20000000, 0x30000000, 0x40000000},
                        new float[]{0f, .5f, 1f}, Shader.TileMode.CLAMP));
                paint.setAlpha(255);
                canvas.drawRect(bounds, paint); paint.setShader(null);
                paint.setShader(new LinearGradient(0, 0, 0, bounds.height(),
                        new int[]{0x20ffffff, 0x02ffffff, 0x0cffffff},
                        new float[]{0f, .45f, 1f}, Shader.TileMode.CLAMP));
                canvas.drawRect(bounds, paint); paint.setShader(null);
            }
            canvas.restore();
            if (gpu || optical) return; // Both optical backends compute curved-surface contour lighting.
            bounds.inset(density / 2, density / 2);
            paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(density);
            float reflectionX = lightX < 0 ? 0 : lightX - position[0] - bounds.width() * .35f;
            paint.setShader(new LinearGradient(reflectionX, 0, reflectionX + bounds.width() * .75f, bounds.height(),
                    new int[]{0xc0ffffff, 0x18ffffff, 0x08ffffff, 0x65ffffff},
                    new float[]{0f, .28f, .65f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRoundRect(bounds, radius, radius, paint);
            bounds.inset(1.5f * density, 1.5f * density);
            paint.setShader(null); paint.setColor(0x16000000);
            canvas.drawRoundRect(bounds, Math.max(0, radius - 1.5f * density),
                    Math.max(0, radius - 1.5f * density), paint);
            paint.setStyle(Paint.Style.FILL); paint.setShader(null);
        }
        @Override public void setAlpha(int alpha) { }
        @Override public void getOutline(Outline outline) {
            float density = panel.getResources().getDisplayMetrics().density;
            outline.setRoundRect(getBounds(), Math.min(28f * density, getBounds().height() / 2f));
        }
        @Override public void setColorFilter(ColorFilter filter) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
