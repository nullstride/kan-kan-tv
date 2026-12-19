package com.kankan.iptv.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.annotation.TargetApi;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.provider.Settings;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import com.kankan.iptv.R;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;

/** A cold-launch decoration in the real Activity. Loading never waits on its animator. */
final class StartupIntro {
    static final long SPREAD_MS = 4000;
    static final long SETTLED_MS = 3250;
    static final long EXIT_MS = 220;
    private final ViewGroup host;
    private final StartupIntroView view;
    private final StartupSound sound;
    private final List<Runnable> pending = new ArrayList<>();
    private ValueAnimator animator;
    private boolean running = true, resumed, destroyed, started;

    static final class Preparation {
        final FutureTask<StartupBrandMark> artwork;
        final StartupSound sound;
        Preparation(FutureTask<StartupBrandMark> artwork, StartupSound sound) {
            this.artwork = artwork;
            this.sound = sound;
        }
        void releaseSound() { if (sound != null) sound.release(); }
    }

    static Preparation prepare(Activity activity, boolean coldStart, Intent intent) {
        boolean launcher = intent != null && Intent.ACTION_MAIN.equals(intent.getAction())
                && (intent.hasCategory(Intent.CATEGORY_LAUNCHER)
                    || intent.hasCategory(Intent.CATEGORY_LEANBACK_LAUNCHER));
        if (!coldStart || !launcher || !animationsEnabled(activity)) {
            StartupSound.discardWarmUp();
            return null;
        }
        // Software artwork can be prepared alongside layout inflation, without owning a View.
        android.content.res.Resources resources = activity.getResources();
        FutureTask<StartupBrandMark> artwork = new FutureTask<>(() -> new StartupBrandMark(resources));
        Thread worker = new Thread(artwork, "Startup artwork");
        worker.setDaemon(true);
        worker.start();
        return new Preparation(artwork, StartupSound.preload(activity));
    }

    static StartupIntro attach(Activity activity, Preparation preparation) {
        if (preparation == null) return null;
        StartupBrandMark brand;
        try {
            brand = preparation.artwork.get();
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            preparation.releaseSound();
            return null;
        } catch (ExecutionException error) {
            Log.w("StartupIntro", "Startup artwork unavailable; opening the player", error.getCause());
            preparation.releaseSound();
            return null;
        }
        StartupIntro intro = new StartupIntro(activity, brand, preparation.sound);
        if (Build.VERSION.SDK_INT >= 31) SystemSplash.connect(activity);
        return intro;
    }

    static boolean animationsEnabled(Context context) {
        if (Settings.Global.getFloat(context.getContentResolver(),
                Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f) return false;
        return Build.VERSION.SDK_INT < 26 || ValueAnimator.areAnimatorsEnabled();
    }

    private StartupIntro(Activity activity, StartupBrandMark brand, StartupSound sound) {
        this.sound = sound;
        host = activity.findViewById(android.R.id.content);
        view = new StartupIntroView(activity, this::start, activity.findViewById(R.id.waiting_logo), brand,
                activity.findViewById(R.id.root_container));
        view.setId(R.id.startup_intro);
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        view.setOnClickListener(v -> finish());
        host.addView(view, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void start() {
        if (started || !running || destroyed) return;
        started = true;
        Log.d("StartupIntro", "begin: " + SPREAD_MS + "ms spread + " + EXIT_MS + "ms exit");
        animator = ValueAnimator.ofFloat(0f, SPREAD_MS + EXIT_MS);
        animator.setDuration(SPREAD_MS + EXIT_MS);
        animator.setInterpolator(new LinearInterpolator());
        animator.addUpdateListener(value -> view.setElapsed((float) value.getAnimatedValue()));
        animator.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) { finish(); }
        });
        if (sound != null) sound.start();
        animator.start();
    }

    void whenFinished(Runnable action) {
        if (destroyed) return;
        pending.add(action);
        dispatchPending();
    }

    boolean isRunning() { return running; }

    void onResume() { resumed = true; dispatchPending(); }

    void onPause() {
        resumed = false;
        finish();
    }

    void destroy() {
        destroyed = true;
        pending.clear();
        finish();
    }

    void finish() {
        if (running) {
            running = false;
            if (animator != null) {
                animator.removeAllListeners();
                animator.removeAllUpdateListeners();
                animator.cancel();
                animator = null;
            }
            host.removeView(view);
            view.release();
            if (sound != null) sound.release();
            Log.d("StartupIntro", "finished");
        }
        dispatchPending();
    }

    private void dispatchPending() {
        if (running || !resumed || destroyed || pending.isEmpty()) return;
        List<Runnable> actions = new ArrayList<>(pending);
        pending.clear();
        for (Runnable action : actions) action.run();
    }

    @TargetApi(31)
    private static final class SystemSplash {
        static void connect(Activity activity) {
            activity.getSplashScreen().setOnExitAnimationListener(splash -> splash.remove());
        }
    }
}
