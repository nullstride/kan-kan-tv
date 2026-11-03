package com.kankan.iptv.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.BitmapDrawable;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.LinearInterpolator;
import androidx.appcompat.widget.AppCompatImageView;

/** A six-second coastal loop, with one reusable mesh and no decoded video or frame bitmaps. */
public final class WaitingBackdropView extends AppCompatImageView {
    private boolean initialized = true;
    private CoastalSurf surf;
    private ValueAnimator motion;
    private float progress;
    private long lastFrame;

    public WaitingBackdropView(Context context, AttributeSet attributes) {
        super(context, attributes);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        updateMotion();
    }

    @Override protected void onDetachedFromWindow() {
        stopMotion();
        surf = null;
        super.onDetachedFromWindow();
    }

    @Override protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        updateMotion();
    }

    @Override protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        updateMotion();
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused) updateMotion();
    }

    private void updateMotion() {
        // Visibility callbacks can arrive while ImageView's constructor is still running.
        if (!initialized) return;
        boolean enabled = StartupIntro.animationsEnabled(getContext());
        if (!isAttachedToWindow() || !isShown() || getWindowVisibility() != VISIBLE || !enabled) {
            stopMotion();
            return;
        }
        if (motion != null) return;
        motion = ValueAnimator.ofFloat(0, 1);
        motion.setDuration(CoastalMotion.PERIOD_MS);
        motion.setRepeatCount(ValueAnimator.INFINITE);
        motion.setInterpolator(new LinearInterpolator());
        motion.addUpdateListener(animation -> {
            progress = (float) animation.getAnimatedValue();
            long now = SystemClock.uptimeMillis();
            if (now - lastFrame >= 32) {
                lastFrame = now;
                invalidate();
            }
        });
        float resumeProgress = progress;
        motion.start();
        motion.setCurrentPlayTime((long) (resumeProgress * CoastalMotion.PERIOD_MS));
    }

    private void stopMotion() {
        if (motion == null) return;
        motion.cancel();
        motion.removeAllUpdateListeners();
        motion = null;
    }

    boolean isMotionRunning() { return motion != null && motion.isStarted(); }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (!isMotionRunning() || !(getDrawable() instanceof BitmapDrawable)) {
            return;
        }
        Bitmap photo = ((BitmapDrawable) getDrawable()).getBitmap();
        if (surf == null || !surf.uses(photo)) surf = new CoastalSurf(photo);
        int save = canvas.save();
        canvas.clipRect(getPaddingLeft(), getPaddingTop(), getWidth() - getPaddingRight(),
                getHeight() - getPaddingBottom());
        canvas.translate(getPaddingLeft(), getPaddingTop());
        canvas.concat(getImageMatrix());
        surf.draw(canvas, progress);
        canvas.restoreToCount(save);
    }
}
