package com.kankan.iptv.ui;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.SoundPool;
import android.os.Build;
import android.util.Log;

/** An optional, preloaded opening cue. Loading never holds the animation clock. */
final class StartupSound {
    interface Player {
        void load(Runnable ready);
        int play();
        void stop(int stream);
        void release();
    }
    interface Audible { boolean allowed(); }

    private final Player player;
    private final Audible audible;
    private boolean loaded, started, released;
    private int stream;

    static StartupSound preload(Context context) {
        Context app = context.getApplicationContext();
        // A cue is optional so a build never silently redistributes unlicensed reference media.
        int resource = app.getResources().getIdentifier("startup_sting", "raw", app.getPackageName());
        if (resource == 0) return null;
        NativePlayer player = null;
        try {
            AudioManager manager = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
            player = new NativePlayer(app, resource);
            return new StartupSound(player, () -> mediaAudible(manager));
        } catch (RuntimeException error) {
            if (player != null) player.release();
            Log.w("StartupIntro", "Opening audio unavailable; continuing silently", error);
            return null;
        }
    }

    static boolean mediaAudible(AudioManager manager) {
        return manager != null && manager.getStreamVolume(AudioManager.STREAM_MUSIC) > 0
                && (Build.VERSION.SDK_INT < 23 || !manager.isStreamMute(AudioManager.STREAM_MUSIC));
    }

    StartupSound(Player player, Audible audible) {
        this.player = player;
        this.audible = audible;
        player.load(() -> { if (!released) loaded = true; });
    }

    void start() {
        if (released || started) return;
        started = true;
        // A late load must not start a second, unsynchronized opening after the picture.
        if (!loaded || !audible.allowed()) return;
        try {
            stream = player.play();
        } catch (RuntimeException error) {
            Log.w("StartupIntro", "Opening audio could not start; continuing silently", error);
        }
    }

    void release() {
        if (released) return;
        released = true;
        if (stream != 0) player.stop(stream);
        player.release();
        stream = 0;
    }

    private static final class NativePlayer implements Player {
        private final Context context;
        private final int resource;
        private final SoundPool pool;
        private int sample;

        NativePlayer(Context context, int resource) {
            this.context = context;
            this.resource = resource;
            pool = new SoundPool.Builder().setMaxStreams(1).setAudioAttributes(
                    new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build();
        }

        @Override public void load(Runnable ready) {
            pool.setOnLoadCompleteListener((soundPool, sampleId, status) -> {
                if (status == 0 && sampleId == sample) {
                    Log.d("StartupIntro", "opening sound ready");
                    ready.run();
                }
            });
            sample = pool.load(context, resource, 1);
        }

        @Override public int play() {
            int stream = pool.play(sample, .75f, .75f, 1, 0, 1f);
            if (stream != 0) Log.d("StartupIntro", "opening sound started");
            return stream;
        }
        @Override public void stop(int stream) { pool.stop(stream); }
        @Override public void release() {
            pool.setOnLoadCompleteListener(null);
            pool.release();
        }
    }
}
