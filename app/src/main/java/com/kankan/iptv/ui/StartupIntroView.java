package com.kankan.iptv.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.util.Log;
import android.view.View;
import androidx.appcompat.content.res.AppCompatResources;
import com.kankan.iptv.R;

/** Scene-owned glass: no screen capture, player readback, or per-frame bitmap allocation. */
final class StartupIntroView extends View {
    private final Runnable firstFrame;
    private final Paint background = new Paint();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Shader spectralRim = new SweepGradient(0, 0,
            new int[]{0xfff5f8ff, 0xff78c5f5, 0xffb299ed, 0xfff5c17c, 0xfff5f8ff},
            new float[]{0f, .20f, .43f, .72f, 1f});
    private final RectF body = new RectF();
    private final Path clip = new Path();
    private final Drawable logo;
    private StartupGlassShader optics;
    private boolean posted, opticsAttempted, released;
    private float phase, unit = 1f;

    StartupIntroView(Context context, Runnable firstFrame) {
        super(context);
        this.firstFrame = firstFrame;
        logo = AppCompatResources.getDrawable(context, R.drawable.ic_launcher_foreground).mutate();
        logo.setBounds(-128, -128, 128, 128);
        label.setColor(0xffb8bec8);
        label.setTextSize(12f);
        label.setTextAlign(Paint.Align.CENTER);
        label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        setFocusable(false);
    }

    void setElapsed(float milliseconds) {
        float progress = Math.min(1f, milliseconds / StartupIntro.SPREAD_MS);
        // Same circular 160ms lead-in and normalized spread clock as the Mac reveal.
        phase = progress * 900f <= 160f ? .06f * progress * 900f / 160f
                : .06f + .94f * (progress * 900f - 160f) / 740f;
        setAlpha(1f - smooth(StartupIntro.SPREAD_MS,
                StartupIntro.SPREAD_MS + StartupIntro.EXIT_MS, milliseconds));
        invalidate();
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        float density = getResources().getDisplayMetrics().density;
        float fit = Math.min(Math.min(w, h) / density / 360f, Math.max(w, h) / density / 780f);
        unit = density * 1.35f * Math.max(.65f, Math.min(1.3f, fit));
        background.setShader(new LinearGradient(0, 0, 0, h,
                new int[]{0xff13161b, 0xff0b0d11, 0xff07080c}, new float[]{0f, .5f, 1f}, Shader.TileMode.CLAMP));
    }

    @Override protected void onDraw(Canvas canvas) {
        if (released) return;
        canvas.drawRect(0, 0, getWidth(), getHeight(), background);
        if (!posted) {
            posted = true;
            postOnAnimation(firstFrame);
        }
        // An oil dome spreads in every direction, then flattens out of sight.
        // Its footprint is a reveal front, never the logo's final container.
        float radius = 19.125f + 91f * smooth(.06f, .78f, phase);
        body.set(-radius, -radius, radius, radius);
        canvas.save();
        canvas.translate(getWidth() * .5f, getHeight() * .5f);
        canvas.scale(unit, unit);
        if (!opticsAttempted && canvas.isHardwareAccelerated()) {
            opticsAttempted = true;
            if (Build.VERSION.SDK_INT >= 33) {
                try {
                    optics = new StartupGlassShader(getResources());
                    Log.d("StartupIntro", "glass backend=AGSL");
                } catch (RuntimeException error) {
                    Log.w("StartupIntro", "Glass shader unavailable; using Canvas", error);
                }
            }
        }
        if (optics != null && canvas.isHardwareAccelerated()) {
            try { optics.draw(canvas, radius, phase, getWidth() / unit, getHeight() / unit); }
            catch (RuntimeException error) {
                optics = null;
                Log.w("StartupIntro", "Glass draw failed; using Canvas", error);
                drawCompatibleGlass(canvas);
            }
        } else drawCompatibleGlass(canvas);

        label.setAlpha(Math.round(190 * smooth(.54f, .87f, phase)));
        canvas.drawText(getResources().getString(R.string.app_name), 0, 76f, label);
        canvas.restore();
    }

    private void drawCompatibleGlass(Canvas canvas) {
        float material = 1f - smooth(.36f, .9f, phase);
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new LinearGradient(0, body.top, 0, body.bottom,
                new int[]{0xff626c77, 0xff19212b, 0xff10151c, 0xff394552},
                new float[]{0f, .16f, .70f, 1f}, Shader.TileMode.CLAMP));
        paint.setAlpha(Math.round(255 * material));
        canvas.drawOval(body, paint);
        paint.setShader(null);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(.65f);
        paint.setColor(0xffa7b5c5);
        paint.setAlpha(Math.round(150 * material));
        canvas.drawOval(body, paint);
        // Older Android approximates the short-lived optical colour at two
        // reflected rim segments. The final mark remains the original vector.
        float colour = smooth(.08f, .24f, phase) * (1f - smooth(.52f, .90f, phase));
        paint.setShader(spectralRim);
        paint.setStrokeWidth(1.05f);
        paint.setAlpha(Math.round(210 * colour));
        canvas.drawArc(body, -55f, 65f, false, paint);
        canvas.drawArc(body, 120f, 75f, false, paint);
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        clip.reset();
        clip.addOval(body, Path.Direction.CW);
        canvas.save();
        canvas.clipPath(clip);
        float magnification = 1f + 1.8f * (1f - smooth(.06f, .73f, phase));
        canvas.scale(magnification, magnification);
        logo.setAlpha(Math.round(255 * smooth(.035f, .24f, phase)));
        logo.draw(canvas);
        canvas.restore();
    }

    static float smooth(float a, float b, float value) {
        float t = Math.max(0f, Math.min(1f, (value - a) / (b - a)));
        return t * t * (3f - 2f * t);
    }

    void release() {
        released = true;
        removeCallbacks(firstFrame);
        optics = null;
        background.setShader(null);
    }
}
