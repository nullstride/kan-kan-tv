package com.kankan.iptv.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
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
import android.widget.ImageView;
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
    private final ImageView landingLogo;
    private final View landingIdentity;
    private final float landingAlpha, identityAlpha;
    private final int[] sceneLocation = new int[2], logoLocation = new int[2];
    private final RectF landingBounds = new RectF();
    private StartupGlassShader optics;
    private boolean posted, opticsAttempted, released, landingChecked, hasLanding;
    private float phase, exit, unit = 1f;

    StartupIntroView(Context context, Runnable firstFrame, ImageView landingLogo) {
        super(context);
        this.firstFrame = firstFrame;
        this.landingLogo = landingLogo;
        landingIdentity = landingLogo == null ? null : (View) landingLogo.getParent();
        landingAlpha = landingLogo == null ? 1f : landingLogo.getAlpha();
        identityAlpha = landingIdentity == null ? 1f : landingIdentity.getAlpha();
        // One mark owns the transition; restore the real one at the same bounds.
        if (landingLogo != null) landingLogo.setAlpha(0f);
        if (landingIdentity != null) landingIdentity.setAlpha(0f);
        logo = AppCompatResources.getDrawable(context, R.drawable.ic_launcher_foreground).mutate();
        logo.setBounds(-128, -128, 128, 128);
        label.setColor(0xffb8bec8);
        label.setTextSize(12f);
        label.setTextAlign(Paint.Align.CENTER);
        label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        setFocusable(false);
    }

    void setElapsed(float milliseconds) {
        // Begin spreading on the first animated frame; no stationary bead lead-in.
        phase = Math.max(0f, Math.min(1f, milliseconds / StartupIntro.SPREAD_MS));
        exit = smooth(StartupIntro.SPREAD_MS,
                StartupIntro.SPREAD_MS + StartupIntro.EXIT_MS, milliseconds);
        background.setAlpha(Math.round(255f * (1f - exit)));
        if (landingIdentity != null) {
            landingIdentity.setAlpha(identityAlpha * smooth(.6f, 1f, exit));
        }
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
        float spread = Math.min(1f, phase / .78f);
        float radius = 2f + 108f * (1f - (1f - spread) * (1f - spread));
        body.set(-radius, -radius, radius, radius);
        if (exit > 0f && !landingChecked) {
            landingChecked = true;
            hasLanding = captureLanding();
        }
        float centreX = getWidth() * .5f, centreY = getHeight() * .5f;
        float drawUnit = unit;
        if (hasLanding) {
            centreX += (landingBounds.centerX() - centreX) * exit;
            centreY += (landingBounds.centerY() - centreY) * exit;
            drawUnit += (landingBounds.width() / 256f - unit) * exit;
        }
        float opacity = hasLanding ? 1f : 1f - exit;
        canvas.save();
        canvas.translate(centreX, centreY);
        canvas.scale(drawUnit, drawUnit);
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
            try { optics.draw(canvas, radius, phase, getWidth() / unit, getHeight() / unit, opacity); }
            catch (RuntimeException error) {
                optics = null;
                Log.w("StartupIntro", "Glass draw failed; using Canvas", error);
                drawCompatibleGlass(canvas, opacity);
            }
        } else drawCompatibleGlass(canvas, opacity);

        label.setAlpha(Math.round(190 * smooth(.54f, .87f, phase) * (1f - smooth(0f, .35f, exit))));
        canvas.drawText(getResources().getString(R.string.app_name), 0, 76f, label);
        canvas.restore();
    }

    private boolean captureLanding() {
        if (landingLogo == null || !landingLogo.isShown() || landingLogo.getWidth() == 0
                || landingLogo.getDrawable() == null) return false;
        landingBounds.set(landingLogo.getDrawable().getBounds());
        Matrix matrix = landingLogo.getImageMatrix();
        matrix.mapRect(landingBounds);
        landingLogo.getLocationInWindow(logoLocation);
        getLocationInWindow(sceneLocation);
        landingBounds.offset(logoLocation[0] - sceneLocation[0] + landingLogo.getPaddingLeft(),
                logoLocation[1] - sceneLocation[1] + landingLogo.getPaddingTop());
        return landingBounds.width() > 0f && landingBounds.height() > 0f;
    }

    private void drawCompatibleGlass(Canvas canvas, float opacity) {
        float material = smooth(0f, .05f, phase) * (1f - smooth(.36f, .9f, phase));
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
        logo.setAlpha(Math.round(255 * smooth(.035f, .24f, phase) * opacity));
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
        if (landingLogo != null) landingLogo.setAlpha(landingAlpha);
        if (landingIdentity != null) landingIdentity.setAlpha(identityAlpha);
        optics = null;
        background.setShader(null);
    }
}
