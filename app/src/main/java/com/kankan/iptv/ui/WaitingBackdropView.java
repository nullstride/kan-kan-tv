package com.kankan.iptv.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.BitmapDrawable;
import android.os.SystemClock;
import android.os.Handler;
import android.os.Looper;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.LinearInterpolator;
import androidx.appcompat.widget.AppCompatImageView;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

/** A six-second coastal loop, with one reusable mesh and no decoded video or frame bitmaps. */
public final class WaitingBackdropView extends AppCompatImageView {
    private static final Executor SURF_WORKER = Executors.newSingleThreadExecutor(task -> {
        Thread worker = new Thread(() -> {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
            task.run();
        }, "Coastal preparation");
        worker.setDaemon(true);
        return worker;
    });
    private final Executor surfWorker;
    private final Handler main = new Handler(Looper.getMainLooper());
    private boolean initialized = true;
    private CoastalSurf surf;
    private Bitmap preparingPhoto;
    private int preparationGeneration;
    private ValueAnimator motion;
    private float progress;
    private long lastFrame;

    public WaitingBackdropView(Context context, AttributeSet attributes) {
        this(context, attributes, SURF_WORKER);
    }

    WaitingBackdropView(Context context, AttributeSet attributes, Executor surfWorker) {
        super(context, attributes);
        this.surfWorker = surfWorker;
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        updateMotion();
    }

    @Override protected void onDetachedFromWindow() {
        stopMotion();
        surf = null;
        preparingPhoto = null;
        preparationGeneration++;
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
        if (surf == null || !surf.uses(photo)) {
            prepareSurf(photo);
            return;
        }
        int save = canvas.save();
        canvas.clipRect(getPaddingLeft(), getPaddingTop(), getWidth() - getPaddingRight(),
                getHeight() - getPaddingBottom());
        canvas.translate(getPaddingLeft(), getPaddingTop());
        canvas.concat(getImageMatrix());
        surf.draw(canvas, progress);
        canvas.restoreToCount(save);
    }

    private void prepareSurf(Bitmap photo) {
        if (preparingPhoto == photo) return;
        preparingPhoto = photo;
        int generation = ++preparationGeneration;
        // The first frame needs the photo, not its per-pixel water matte and mesh.
        surfWorker.execute(() -> {
            CoastalSurf prepared = new CoastalSurf(photo);
            main.post(() -> {
                if (generation != preparationGeneration || !isAttachedToWindow()) return;
                preparingPhoto = null;
                if (!(getDrawable() instanceof BitmapDrawable)
                        || ((BitmapDrawable) getDrawable()).getBitmap() != photo) return;
                surf = prepared;
                invalidate();
            });
        });
    }
}
