package com.kankan.iptv.ui;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.media.SoundPool;
import android.os.Build;
import android.util.Log;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

/** An optional, preloaded opening cue. Loading never holds the animation clock. */
public final class StartupSound {
    interface Player {
        void load(Runnable ready);
        int play();
        void stop(int stream);
        void release();
    }
    interface Audible { boolean allowed(); }

    private static StartupSound warmed;

    private final Player player;
    private final Audible audible;
    private volatile boolean loaded;
    private boolean started, released;
    private int stream;

    public static synchronized void warmUp(Context context) {
        discardWarmUp();
        warmed = create(context);
    }

    static synchronized void discardWarmUp() {
        if (warmed != null) {
            warmed.release();
            warmed = null;
        }
    }

    static synchronized StartupSound preload(Context context) {
        if (warmed != null) {
            StartupSound ready = warmed;
            warmed = null;
            return ready;
        }
        return create(context);
    }

    private static StartupSound create(Context context) {
        Context app = context.getApplicationContext();
        // A cue is optional so a build never silently redistributes unlicensed reference media.
        int resource = app.getResources().getIdentifier("startup_sting", "raw", app.getPackageName());
        if (resource == 0) return null;
        Player player = null;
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

    static final class WavData {
        final int sampleRate, channels;
        final byte[] pcm;
        WavData(int sampleRate, int channels, byte[] pcm) {
            this.sampleRate = sampleRate;
            this.channels = channels;
            this.pcm = pcm;
        }
    }

    static WavData parsePcm16Wav(byte[] raw) {
        if (raw == null || raw.length < 44) return null;
        if (raw[0] != 'R' || raw[1] != 'I' || raw[2] != 'F' || raw[3] != 'F'
                || raw[8] != 'W' || raw[9] != 'A' || raw[10] != 'V' || raw[11] != 'E') return null;
        int format = -1, channels = 0, sampleRate = 0, bitsPerSample = 0;
        int dataOffset = -1, dataLength = 0;
        int pos = 12;
        while (pos + 8 <= raw.length) {
            int size = le32(raw, pos + 4);
            if (size < 0 || pos + 8L + size > raw.length) break;
            if (raw[pos] == 'f' && raw[pos + 1] == 'm' && raw[pos + 2] == 't' && raw[pos + 3] == ' ' && size >= 16) {
                format = le16(raw, pos + 8);
                channels = le16(raw, pos + 10);
                sampleRate = le32(raw, pos + 12);
                bitsPerSample = le16(raw, pos + 22);
            } else if (raw[pos] == 'd' && raw[pos + 1] == 'a' && raw[pos + 2] == 't' && raw[pos + 3] == 'a') {
                dataOffset = pos + 8;
                dataLength = size;
            }
            pos += 8 + size + (size & 1);
        }
        if (format != 1 || bitsPerSample != 16 || (channels != 1 && channels != 2)
                || sampleRate < 8000 || sampleRate > 192000
                || dataOffset < 0 || dataLength <= 0 || dataLength > 4 * 1024 * 1024) {
            return null;
        }
        byte[] pcm = new byte[dataLength];
        System.arraycopy(raw, dataOffset, pcm, 0, dataLength);
        return new WavData(sampleRate, channels, pcm);
    }

    private static int le16(byte[] b, int o) {
        return (b[o] & 0xff) | ((b[o + 1] & 0xff) << 8);
    }

    private static int le32(byte[] b, int o) {
        return (b[o] & 0xff) | ((b[o + 1] & 0xff) << 8) | ((b[o + 2] & 0xff) << 16) | ((b[o + 3] & 0xff) << 24);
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
        private volatile AudioTrack track;
        private volatile SoundPool pool;
        private int sample;
        private volatile boolean released;

        NativePlayer(Context context, int resource) {
            this.context = context;
            this.resource = resource;
        }

        @Override public void load(Runnable ready) {
            Thread loader = new Thread(() -> {
                if (released) return;
                if (tryLoadStaticWav(ready)) return;
                if (!released) loadWithSoundPool(ready);
            }, "Startup sound");
            loader.setDaemon(true);
            loader.start();
        }

        private boolean tryLoadStaticWav(Runnable ready) {
            try (InputStream in = context.getResources().openRawResource(resource)) {
                ByteArrayOutputStream out = new ByteArrayOutputStream(65536);
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) {
                    if (out.size() + n > 4 * 1024 * 1024 + 1024) return false;
                    out.write(buf, 0, n);
                }
                WavData wav = parsePcm16Wav(out.toByteArray());
                if (wav == null || released) return false;
                int channelMask = wav.channels == 1 ? AudioFormat.CHANNEL_OUT_MONO : AudioFormat.CHANNEL_OUT_STEREO;
                AudioAttributes attrs = new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build();
                AudioFormat format = new AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(wav.sampleRate)
                        .setChannelMask(channelMask)
                        .build();
                AudioTrack created = new AudioTrack(attrs, format, wav.pcm.length, AudioTrack.MODE_STATIC,
                        AudioManager.AUDIO_SESSION_ID_GENERATE);
                if (created.getState() == AudioTrack.STATE_UNINITIALIZED) {
                    created.release();
                    return false;
                }
                int written = created.write(wav.pcm, 0, wav.pcm.length);
                if (written <= 0 || created.getState() != AudioTrack.STATE_INITIALIZED || released) {
                    created.release();
                    return written > 0 && released;
                }
                created.setVolume(.75f);
                synchronized (this) {
                    if (released) {
                        created.release();
                        return true;
                    }
                    track = created;
                }
                Log.d("StartupIntro", "opening sound ready");
                ready.run();
                return true;
            } catch (IOException | RuntimeException ignored) {
                return false;
            }
        }

        private void loadWithSoundPool(Runnable ready) {
            SoundPool created = new SoundPool.Builder().setMaxStreams(1).setAudioAttributes(
                    new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build();
            synchronized (this) {
                if (released) {
                    created.release();
                    return;
                }
                pool = created;
            }
            created.setOnLoadCompleteListener((soundPool, sampleId, status) -> {
                if (status == 0 && sampleId == sample && !released) {
                    Log.d("StartupIntro", "opening sound ready");
                    ready.run();
                }
            });
            sample = created.load(context, resource, 1);
        }

        @Override public synchronized int play() {
            if (released) return 0;
            if (track != null) {
                track.play();
                Log.d("StartupIntro", "opening sound started");
                return 1;
            }
            if (pool != null && sample != 0) {
                int stream = pool.play(sample, .75f, .75f, 1, 0, 1f);
                if (stream != 0) Log.d("StartupIntro", "opening sound started");
                return stream;
            }
            return 0;
        }

        @Override public synchronized void stop(int stream) {
            if (track != null) {
                try {
                    if (track.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) track.stop();
                } catch (IllegalStateException ignored) { }
            }
            if (pool != null && stream != 0) pool.stop(stream);
        }

        @Override public synchronized void release() {
            released = true;
            if (track != null) {
                try { track.release(); } catch (RuntimeException ignored) { }
                track = null;
            }
            if (pool != null) {
                pool.setOnLoadCompleteListener(null);
                pool.release();
                pool = null;
            }
        }
    }
}
