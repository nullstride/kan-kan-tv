package com.kankan.iptv.ui;

import android.os.Looper;
import android.view.View;
import android.widget.TextView;
import androidx.test.core.app.ApplicationProvider;
import com.kankan.iptv.IptvApplication;
import com.kankan.iptv.R;
import com.kankan.iptv.config.IptvSettings;
import com.kankan.iptv.model.IptvChannel;
import com.kankan.iptv.player.IjkVideoView;
import java.time.Duration;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;
import tv.danmaku.ijk.media.player.IMediaPlayer;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, application = IptvApplication.class)
public class RapidChannelSwitchTest {
    @Before public void configuredSource() {
        IptvSettings settings = new IptvSettings(ApplicationProvider.getApplicationContext());
        settings.setIspProvider(IptvSettings.ISP_BEIJING_UNICOM);
        settings.setPlayerType(IptvSettings.PLAYER_ANDROID_MEDIA);
    }

    private static IptvChannel channel(int index) {
        IptvChannel channel = new IptvChannel();
        channel.setRawUrl("http://example.test/channel-" + index + ".ts");
        channel.setDisplayName("测试频道 " + index);
        return channel;
    }

    @Test public void threeRapidSelectionsOpenOnlyTheLastAndIgnorePreviousPlaybackEvents() {
        try (ActivityController<MainActivity> life = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity = life.get();
            IjkVideoView video = activity.findViewById(R.id.ijk_video_view);
            long before = ReflectionHelpers.getField(video, "mRequestSequence");
            IMediaPlayer.OnInfoListener info = ReflectionHelpers.getField(video, "mOnInfoListener");
            IMediaPlayer.OnErrorListener error = ReflectionHelpers.getField(video, "mOnErrorListener");
            for (int i = 1; i <= 3; i++) {
                activity.playChannel(channel(i), true);
                info.onInfo(null, IMediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START, 0);
                error.onError(null, 1, -110);
                assertFalse(ReflectionHelpers.<Boolean>getField(activity, "playbackFailed"));
                assertEquals(View.VISIBLE, activity.findViewById(R.id.loading_overlay).getVisibility());
            }
            assertEquals(before, (long) ReflectionHelpers.getField(video, "mRequestSequence"));
            assertTrue(((TextView) activity.findViewById(R.id.tv_loading_hint)).getText().toString().contains("测试频道 3"));
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(MainActivity.CHANNEL_SWITCH_SETTLE_MS));
            assertEquals(before + 1, (long) ReflectionHelpers.getField(video, "mRequestSequence"));
            assertEquals(channel(3).getRawUrl(), ReflectionHelpers.getField(video, "mUri").toString());
            assertEquals(channel(3).getRawUrl(), new IptvSettings(activity).getLastChannelUrl());
        }
    }

    @Test public void pauseDefersPendingSelectionUntilResumeAndReloadCancelsIt() {
        try (ActivityController<MainActivity> life = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity = life.get();
            IjkVideoView video = activity.findViewById(R.id.ijk_video_view);
            long before = ReflectionHelpers.getField(video, "mRequestSequence");
            activity.playChannel(channel(1), true);
            life.pause();
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500));
            assertEquals(before, (long) ReflectionHelpers.getField(video, "mRequestSequence"));
            life.resume();
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(MainActivity.CHANNEL_SWITCH_SETTLE_MS));
            assertEquals(channel(1).getRawUrl(), ReflectionHelpers.getField(video, "mUri").toString());
            activity.playChannel(channel(2), true);
            activity.playChannel(channel(3), false);
            long afterReload = ReflectionHelpers.getField(video, "mRequestSequence");
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500));
            assertEquals(afterReload, (long) ReflectionHelpers.getField(video, "mRequestSequence"));
            assertEquals(channel(3).getRawUrl(), ReflectionHelpers.getField(video, "mUri").toString());
        }
    }
}
