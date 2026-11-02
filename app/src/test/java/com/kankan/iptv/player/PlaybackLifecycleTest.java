package com.kankan.iptv.player;

import android.app.Application;
import android.os.Looper;
import com.kankan.iptv.config.IptvSettings;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;
import java.lang.reflect.Proxy;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import tv.danmaku.ijk.media.player.IMediaPlayer;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, application = Application.class)
public class PlaybackLifecycleTest {
    private static class FakePlayer {
        final Map<String, Object> listeners = new HashMap<>();
        final IMediaPlayer player = (IMediaPlayer) Proxy.newProxyInstance(
                IMediaPlayer.class.getClassLoader(), new Class[]{IMediaPlayer.class}, (proxy, method, args) -> {
                    if (method.getName().startsWith("setOn")) listeners.put(method.getName(), args[0]);
                    Class<?> type = method.getReturnType();
                    if (type == boolean.class) return false;
                    if (type == int.class) return 0;
                    if (type == long.class) return 0L;
                    if (type == float.class) return 0f;
                    return null;
                });
        void prepared() { ((IMediaPlayer.OnPreparedListener) listeners.get("setOnPreparedListener")).onPrepared(player); }
        void info(int what) { ((IMediaPlayer.OnInfoListener) listeners.get("setOnInfoListener")).onInfo(player, what, 0); }
    }

    private static class TestView extends IjkVideoView {
        int opens;
        FakePlayer fake;
        long renderedFrames = -1L;
        TestView() {
            super(RuntimeEnvironment.getApplication());
            ReflectionHelpers.setField(this, "mSurfaceHolder", Proxy.newProxyInstance(
                    IRenderView.ISurfaceHolder.class.getClassLoader(),
                    new Class[]{IRenderView.ISurfaceHolder.class}, (proxy, method, args) -> null));
        }
        @Override protected IMediaPlayer createConfiguredPlayer(int type, String rawUrl) {
            opens++;
            fake = new FakePlayer();
            return fake.player;
        }
        @Override protected long getRenderedVideoFrameCount(IMediaPlayer player) { return renderedFrames; }
    }

    private TestView view() {
        new IptvSettings(RuntimeEnvironment.getApplication()).setPlayerType(IptvSettings.PLAYER_ANDROID_MEDIA);
        return new TestView();
    }

    @Test public void stuckNativePrepareTimesOutAndStartCreatesFreshConnection() {
        TestView view = view();
        AtomicInteger errors = new AtomicInteger();
        AtomicInteger prepared = new AtomicInteger();
        view.setOnErrorListener((mp, what, extra) -> { errors.incrementAndGet(); return true; });
        view.setOnPreparedListener(mp -> prepared.incrementAndGet());
        try {
            view.setVideoPath("http://router.test/rtp/239.3.1.174:8001");
            IMediaPlayer.OnPreparedListener oldPrepared = (IMediaPlayer.OnPreparedListener) view.fake.listeners.get("setOnPreparedListener");
            IMediaPlayer oldPlayer = view.fake.player;
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(PREPARE_WAIT));
            assertEquals(1, errors.get());
            oldPrepared.onPrepared(oldPlayer);
            assertEquals("Late preparation cannot revive a timed out player", 0, prepared.get());
            view.start();
            assertEquals("start after error must reopen the request", IjkVideoView.STATE_PREPARING, view.getActiveSlot().state);
            view.fake.prepared();
            assertEquals(1, prepared.get());
        } finally { view.stopPlayback(); }
    }

    private static final long PREPARE_WAIT = IjkVideoView.PREPARE_TIMEOUT_MS + 1;

    @Test public void firstFrameAndBufferingEndCancelTimeouts() {
        TestView view = view();
        AtomicInteger errors = new AtomicInteger();
        view.setOnErrorListener((mp, what, extra) -> { errors.incrementAndGet(); return true; });
        try {
            view.setVideoPath("http://router.test/live");
            view.fake.prepared();
            view.fake.info(IMediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START);
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(PREPARE_WAIT));
            assertEquals(0, errors.get());
            view.fake.info(IMediaPlayer.MEDIA_INFO_BUFFERING_START);
            view.fake.info(IMediaPlayer.MEDIA_INFO_BUFFERING_END);
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(IjkVideoView.BUFFERING_TIMEOUT_MS + 1));
            assertEquals(0, errors.get());
            view.fake.info(IMediaPlayer.MEDIA_INFO_BUFFERING_START);
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(IjkVideoView.BUFFERING_TIMEOUT_MS + 1));
            assertEquals("A stalled native stream cannot buffer forever", 1, errors.get());
        } finally { view.stopPlayback(); }
    }

    @Test public void readyWithoutFirstFrameRecreatesOnceThenReportsDecoderFailure() {
        TestView view = view();
        AtomicInteger errors = new AtomicInteger();
        view.setOnErrorListener((mp, what, extra) -> { errors.incrementAndGet(); return true; });
        try {
            view.setVideoPath("http://router.test/live");
            view.start();
            view.fake.prepared();
            IMediaPlayer.OnInfoListener stale = (IMediaPlayer.OnInfoListener) view.fake.listeners.get("setOnInfoListener");
            view.fake.info(IMediaPlayer.MEDIA_INFO_BUFFERING_END);
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(PREPARE_WAIT));
            assertEquals("READY cannot leave a frozen first frame unguarded", 2, view.opens);
            assertEquals(0, errors.get());
            stale.onInfo(view.fake.player, IMediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START, 0);
            view.fake.prepared();
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(PREPARE_WAIT));
            assertEquals(1, errors.get());
            assertEquals(PlaybackFailure.VIDEO_DECODER, view.getLastFailure());
            assertEquals("Recovery must be bounded", 2, view.opens);
        } finally { view.stopPlayback(); }
    }

    @Test public void advancingOutputIsHealthyButFrozenVideoRecreatesEvenWithoutBufferingEvents() {
        TestView view = view();
        view.renderedFrames = 10;
        try {
            view.setVideoPath("http://router.test/first");
            view.start();
            view.fake.prepared();
            view.fake.info(IMediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START);
            for (int i = 0; i < 10; i++) {
                view.renderedFrames += 25;
                Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
            }
            assertEquals(1, view.opens);
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(IjkVideoView.VIDEO_STALL_TIMEOUT_MS));
            assertEquals(2, view.opens);
            assertEquals(IjkVideoView.STATE_PREPARING, view.getActiveSlot().state);
            assertEquals("Recovery must wait for its own video frame", -1, view.getFirstFrameCostMs());
            view.setVideoPath("http://router.test/second");
            view.fake.prepared();
            view.fake.info(IMediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START);
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(IjkVideoView.VIDEO_STALL_TIMEOUT_MS + 1000));
            assertEquals("A new channel gets its own recovery budget", 3, view.opens);
        } finally { view.stopPlayback(); }
    }

    @Test public void pausedOrBufferingVideoDoesNotTriggerDecoderRecovery() {
        TestView view = view();
        view.renderedFrames = 10;
        try {
            view.setVideoPath("http://router.test/live");
            view.start();
            view.fake.prepared();
            view.fake.info(IMediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START);
            view.fake.info(IMediaPlayer.MEDIA_INFO_BUFFERING_START);
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(IjkVideoView.VIDEO_STALL_TIMEOUT_MS + 1000));
            assertEquals(1, view.opens);
            view.pause();
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(PREPARE_WAIT));
            assertEquals(1, view.opens);
        } finally { view.stopPlayback(); }
    }

    @Test public void channelSwitchRejectsOldCallbacksAndStopCancelsWatchdog() {
        TestView view = view();
        AtomicInteger errors = new AtomicInteger();
        AtomicInteger prepared = new AtomicInteger();
        view.setOnErrorListener((mp, what, extra) -> { errors.incrementAndGet(); return true; });
        view.setOnPreparedListener(mp -> prepared.incrementAndGet());
        view.setVideoPath("http://router.test/first");
        IMediaPlayer.OnPreparedListener firstPrepared = (IMediaPlayer.OnPreparedListener) view.fake.listeners.get("setOnPreparedListener");
        IMediaPlayer firstPlayer = view.fake.player;
        view.setVideoPath("http://router.test/second");
        firstPrepared.onPrepared(firstPlayer);
        assertEquals(0, prepared.get());
        view.stopPlayback();
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(PREPARE_WAIT));
        assertEquals(0, errors.get());
    }
}
