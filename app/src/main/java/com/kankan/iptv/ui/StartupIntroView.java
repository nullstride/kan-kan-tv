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
import android.os.Build;
import android.util.Log;
import android.view.View;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.ImageView;

/** Scene-owned glass: no screen capture, player readback, or per-frame bitmap allocation. */
final class StartupIntroView extends FrameLayout {
    private final Runnable firstFrame;
    private final Runnable frameCommitted = this::startAfterCommit;
    private final Paint background = new Paint();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Shader spectralRim = new SweepGradient(0, 0,
            new int[]{0xfff5f8ff, 0xff78c5f5, 0xffb299ed, 0xfff5c17c, 0xfff5f8ff},
            new float[]{0f, .20f, .43f, .72f, 1f});
    private final RectF body = new RectF();
    private final Path clip = new Path();
    private final StartupBrandMark brand;
    private final View playerContent;
    private final float contentAlpha;
    private final ImageView landingLogo;
    private final View landingIdentity;
    private final float landingAlpha, identityAlpha;
    private final int[] sceneLocation = new int[2], logoLocation = new int[2];
    private final RectF landingBounds = new RectF();
    private final RectF movingLogoBounds = new RectF();
    private StartupGlassShader optics;
    private StartupGlassTexture texture;
    private boolean textureFailed;
    private boolean posted, opticsAttempted, released, landingChecked, hasLanding, contentPrepared;
    private float phase, exit, unit = 1f;

    StartupIntroView(Context context, Runnable firstFrame, ImageView landingLogo, StartupBrandMark brand,
                     View playerContent) {
        super(context);
        setWillNotDraw(false);
        this.firstFrame = firstFrame;
        this.playerContent = playerContent;
        contentAlpha = playerContent == null ? 1f : playerContent.getAlpha();
        // Keep layout and playback active, but avoid drawing panels behind an opaque opening.
        if (playerContent != null) playerContent.setAlpha(0f);
        if (playerContent instanceof StartupContentLayout) {
            ((StartupContentLayout) playerContent).setCovered(true);
        }
        this.landingLogo = landingLogo;
        landingIdentity = landingLogo == null ? null : (View) landingLogo.getParent();
        landingAlpha = landingLogo == null ? 1f : landingLogo.getAlpha();
        identityAlpha = landingIdentity == null ? 1f : landingIdentity.getAlpha();
        // One mark owns the transition; restore the real one at the same bounds.
        if (landingLogo != null) landingLogo.setAlpha(0f);
        if (landingIdentity != null) landingIdentity.setAlpha(0f);
        this.brand = brand;
        setFocusable(false);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (!isHardwareAccelerated() || released || texture != null || textureFailed) return;
        texture = new StartupGlassTexture(getContext(), brand, firstFrame, () -> {
            textureFailed = true;
            texture.release();
            removeView(texture);
            texture = null;
            posted = false;
            invalidate();
        });
        int size = Math.round(432f * unit);
        addView(texture, new FrameLayout.LayoutParams(size, size, Gravity.CENTER));
    }

    void setElapsed(float milliseconds) {
        if (!contentPrepared && milliseconds >= StartupIntro.SETTLED_MS) {
            contentPrepared = true;
            // Prepare the hidden page during the settled hold, before the exit reveals it.
            if (playerContent != null) playerContent.setAlpha(contentAlpha);
            if (playerContent instanceof StartupContentLayout) {
                ((StartupContentLayout) playerContent).setCovered(false);
            }
        }
        // Begin spreading on the first animated frame; no stationary bead lead-in.
        phase = Math.max(0f, Math.min(1f, milliseconds / StartupIntro.SPREAD_MS));
        exit = smooth(StartupIntro.SPREAD_MS,
                StartupIntro.SPREAD_MS + StartupIntro.EXIT_MS, milliseconds);
        if (texture != null) {
            if (milliseconds >= StartupIntro.SETTLED_MS) texture.setVisibility(INVISIBLE);
            else texture.setFilmTime(phase * 4f);
        }
        background.setAlpha(Math.round(255f * (1f - exit)));
        if (landingIdentity != null) {
            landingIdentity.setAlpha(identityAlpha * smooth(.6f, 1f, exit));
        }
        invalidate();
    }

    private void fitUnit(int w, int h) {
        float density = getResources().getDisplayMetrics().density;
        float fit = Math.min(Math.min(w, h) / density / 360f, Math.max(w, h) / density / 780f);
        unit = density * 1.35f * Math.max(.65f, Math.min(1.3f, fit));
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        fitUnit(MeasureSpec.getSize(widthSpec), MeasureSpec.getSize(heightSpec));
        if (texture != null) {
            FrameLayout.LayoutParams bounds = (FrameLayout.LayoutParams) texture.getLayoutParams();
            bounds.width = bounds.height = Math.round(432f * unit);
        }
        super.onMeasure(widthSpec, heightSpec);
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        fitUnit(w, h);
        background.setShader(new LinearGradient(0, 0, 0, h,
                new int[]{0xff13161b, 0xff0b0d11, 0xff07080c}, new float[]{0f, .5f, 1f}, Shader.TileMode.CLAMP));
    }

    @Override protected void onDraw(Canvas canvas) {
        if (released) return;
        canvas.drawRect(0, 0, getWidth(), getHeight(), background);
        if (!posted) {
            posted = true;
            // The first submission also uploads artwork and prepares the GPU pipeline.
            // Start the film after that frame commits, so preparation cannot skip its opening frames.
            if (texture != null) {
                // Its first presented frame starts the same movie clock and audio cue.
            } else if (Build.VERSION.SDK_INT >= 29 && canvas.isHardwareAccelerated()) {
                getViewTreeObserver().registerFrameCommitCallback(frameCommitted);
            } else postOnAnimation(firstFrame);
        }
        if (exit > 0f) {
            drawExit(canvas);
            return;
        }
        if (texture != null && phase * 4f < 3.25f) return;
        // An oil dome spreads in every direction, then flattens out of sight.
        // Its footprint is a reveal front, never the logo's final container.
        float spread = Math.min(1f, phase / .78f);
        float radius = 2f + 108f * (1f - (1f - spread) * (1f - spread));
        body.set(-radius, -radius, radius, radius);
        canvas.save();
        canvas.translate(getWidth() * .5f, getHeight() * .5f);
        canvas.scale(unit, unit);
        if (phase * 4f >= 3.25f) {
            brand.drawWordmark(canvas, 1f);
            canvas.restore();
            return;
        }
        if (!opticsAttempted && canvas.isHardwareAccelerated()) {
            opticsAttempted = true;
            if (Build.VERSION.SDK_INT >= 33) {
                try {
                    optics = new StartupGlassShader(getResources(), brand);
                    Log.d("StartupIntro", "glass backend=AGSL");
                } catch (RuntimeException error) {
                    Log.w("StartupIntro", "Glass shader unavailable; using Canvas", error);
                }
            }
        }
        if (optics != null && canvas.isHardwareAccelerated()) {
            try { optics.draw(canvas, phase, 1f); }
            catch (RuntimeException error) {
                optics.release();
                optics = null;
                Log.w("StartupIntro", "Glass draw failed; using Canvas", error);
                drawCompatibleGlass(canvas, 1f);
            }
        } else drawCompatibleGlass(canvas, 1f);
        canvas.restore();
    }

    private void startAfterCommit() {
        if (!released) postOnAnimation(firstFrame);
    }

    private void drawExit(Canvas canvas) {
        if (!landingChecked) {
            landingChecked = true;
            hasLanding = captureLanding();
        }
        float centreX = getWidth() * .5f, centreY = getHeight() * .5f;
        movingLogoBounds.set(centreX + brand.logoBounds.left * unit,
                centreY + brand.logoBounds.top * unit,
                centreX + brand.logoBounds.right * unit,
                centreY + brand.logoBounds.bottom * unit);
        if (hasLanding) {
            movingLogoBounds.set(
                    movingLogoBounds.left + (landingBounds.left - movingLogoBounds.left) * exit,
                    movingLogoBounds.top + (landingBounds.top - movingLogoBounds.top) * exit,
                    movingLogoBounds.right + (landingBounds.right - movingLogoBounds.right) * exit,
                    movingLogoBounds.bottom + (landingBounds.bottom - movingLogoBounds.bottom) * exit);
        }
        brand.drawOriginal(canvas, movingLogoBounds, hasLanding ? 1f : 1f - exit);
        canvas.save();
        canvas.translate(centreX, centreY);
        canvas.scale(unit, unit);
        brand.drawTitle(canvas, 1f - smooth(0f, .4f, exit));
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
        float time = phase * 4f;
        if (time >= 3.25f) {
            brand.drawWordmark(canvas, opacity);
            return;
        }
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
        if (time < 1.465f) {
            brand.drawPlaySymbol(canvas, 1f - .7f * smooth(1.2f, 1.465f, time),
                    smooth(.035f, .24f, phase) * opacity);
        } else {
            brand.drawWordmark(canvas, opacity);
        }
        canvas.restore();
    }

    static float smooth(float a, float b, float value) {
        float t = Math.max(0f, Math.min(1f, (value - a) / (b - a)));
        return t * t * (3f - 2f * t);
    }

    void release() {
        released = true;
        removeCallbacks(firstFrame);
        if (Build.VERSION.SDK_INT >= 29 && posted) {
            getViewTreeObserver().unregisterFrameCommitCallback(frameCommitted);
        }
        if (landingLogo != null) landingLogo.setAlpha(landingAlpha);
        if (landingIdentity != null) landingIdentity.setAlpha(identityAlpha);
        if (playerContent != null) playerContent.setAlpha(contentAlpha);
        if (playerContent instanceof StartupContentLayout) {
            ((StartupContentLayout) playerContent).setCovered(false);
        }
        if (optics != null) optics.release();
        if (texture != null) {
            texture.release();
            removeView(texture);
            texture = null;
        }
        optics = null;
        brand.release();
        background.setShader(null);
    }
}
