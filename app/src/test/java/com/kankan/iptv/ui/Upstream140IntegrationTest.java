package com.kankan.iptv.ui;

import android.content.Context;
import android.content.Intent;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import android.widget.CompoundButton;
import androidx.appcompat.app.AlertDialog;
import androidx.test.core.app.ApplicationProvider;
import com.kankan.iptv.IptvApplication;
import com.kankan.iptv.R;
import com.kankan.iptv.config.IptvSettings;
import com.kankan.iptv.model.IptvChannel;
import com.kankan.iptv.player.IjkVideoView;
import com.kankan.iptv.receiver.BootCompletedReceiver;
import com.kankan.iptv.report.ChannelListShareManager;
import com.kankan.iptv.report.ChannelListShareManager.SharedChannelListItem;
import com.kankan.iptv.repository.ChannelRepository;
import java.time.Duration;
import java.util.Collections;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {23, 33}, application = IptvApplication.class)
public class Upstream140IntegrationTest {
    private Context context;
    private IptvSettings prefs;

    @Before public void configure() {
        context = ApplicationProvider.getApplicationContext();
        prefs = new IptvSettings(context);
        prefs.setSource("beijing", 0);
        prefs.setPlayerType(IptvSettings.PLAYER_ANDROID_MEDIA);
    }

    private void tick(long ms) { Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms)); }
    private AlertDialog latest() { return (AlertDialog) ShadowDialog.getLatestDialog(); }
    private void ok(MainActivity activity) {
        long now = android.os.SystemClock.uptimeMillis();
        activity.dispatchKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, 0));
        activity.dispatchKeyEvent(new KeyEvent(now, now + 20, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER, 0));
    }
    private void fullScreen(MainActivity activity) {
        ReflectionHelpers.callInstanceMethod(activity, "closeChannelDrawer");
        activity.findViewById(R.id.player_hud_overlay).setVisibility(View.GONE);
    }
    private SharedChannelListItem shared(long id, String name) {
        return new SharedChannelListItem(id, name + ".m3u", "河北", "石家庄", "联通", "直连", "",
                1, 0, "#EXTM3U\n#EXTINF:-1,共享测试台\nhttp://example.test/" + id + ".ts\n", "");
    }

    @Test public void doubleOkPausesAndResumesWithoutTriggeringTheSingleClickAction() {
        try (ActivityController<MainActivity> life = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity = life.get(); fullScreen(activity);
            ok(activity); tick(100); ok(activity);
            assertTrue(activity.isPlaybackPaused());
            assertTrue(activity.isPauseIconVisible());
            IjkVideoView player = activity.findViewById(R.id.ijk_video_view);
            assertTrue(player.isDecoderPaused());
            assertEquals(3600, player.getFrameBufferSlotCapacity());
            tick(450);
            assertEquals(View.GONE, activity.findViewById(R.id.channel_drawer_panel).getVisibility());
            ok(activity); tick(100); ok(activity);
            assertFalse(activity.isPlaybackPaused());
            assertFalse(activity.isPauseIconVisible());
        }
    }

    @Test public void singleOkKeepsTheExistingChannelDrawerAction() {
        try (ActivityController<MainActivity> life = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity = life.get(); fullScreen(activity);
            ok(activity); tick(MainActivity.DOUBLE_CLICK_OK_PAUSE_MS + 1);
            assertFalse(activity.isPlaybackPaused());
            assertEquals(View.VISIBLE, activity.findViewById(R.id.channel_drawer_panel).getVisibility());
        }
    }

    @Test public void pauseAutomaticallyEndsAtOneMinuteAndChannelChangeClearsItsState() {
        try (ActivityController<MainActivity> life = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity = life.get();
            activity.pausePlaybackByUser(); assertTrue(activity.isPlaybackPaused());
            tick(60_001); assertFalse(activity.isPlaybackPaused());
            activity.pausePlaybackByUser();
            IptvChannel next = new IptvChannel(); next.setRawUrl("http://example.test/next.ts");
            next.setDisplayName("下一台"); activity.playChannel(next, false);
            assertFalse(activity.isPlaybackPaused()); assertFalse(activity.isCatchupSpeedBadgeVisible());
        }
    }

    @Test public void resumeFromBackgroundRespectsAnExplicitPause() {
        try (ActivityController<MainActivity> life = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity = life.get(); activity.pausePlaybackByUser();
            life.pause().resume();
            assertTrue(activity.isPlaybackPaused());
            assertTrue(((IjkVideoView) activity.findViewById(R.id.ijk_video_view)).isDecoderPaused());
        }
    }

    @Test public void aPendingSingleOkDoesNotFireBehindSettings() {
        try (ActivityController<MainActivity> life = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity = life.get(); fullScreen(activity); ok(activity);
            activity.findViewById(R.id.btn_open_settings).performClick(); tick(450);
            assertTrue(latest().isShowing());
            assertEquals(View.GONE, activity.findViewById(R.id.channel_drawer_panel).getVisibility());
        }
    }

    @Test public void bootSettingIsADraftAndSavingItDoesNotRestartPlayback() {
        try (ActivityController<MainActivity> life = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity = life.get();
            IjkVideoView player = activity.findViewById(R.id.ijk_video_view);
            long request = ReflectionHelpers.getField(player, "mRequestSequence");
            activity.findViewById(R.id.btn_open_settings).performClick();
            AlertDialog settings = latest();
            ((CompoundButton) settings.findViewById(R.id.cb_settings_auto_start)).setChecked(true);
            assertFalse(prefs.isAutoStartOnBoot());
            settings.findViewById(R.id.btn_settings_save).performClick();
            assertTrue(prefs.isAutoStartOnBoot());
            assertEquals(request, (long) ReflectionHelpers.getField(player, "mRequestSequence"));
        }
    }

    @Test public void discardingBootChangesKeepsAutoStartDisabled() {
        try (ActivityController<MainActivity> life = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity = life.get(); activity.findViewById(R.id.btn_open_settings).performClick();
            AlertDialog settings = latest();
            ((CompoundButton) settings.findViewById(R.id.cb_settings_auto_start)).setChecked(true);
            settings.findViewById(R.id.btn_settings_cancel).performClick();
            latest().getButton(AlertDialog.BUTTON_NEUTRAL).performClick();
            assertFalse(prefs.isAutoStartOnBoot());
        }
    }

    @Test public void bootReceiverOnlyLaunchesAfterOptInAndIgnoresUnrelatedBroadcasts() {
        BootCompletedReceiver receiver = new BootCompletedReceiver();
        Shadows.shadowOf((android.app.Application) context).clearNextStartedActivities();
        receiver.onReceive(context, new Intent(Intent.ACTION_BOOT_COMPLETED));
        assertNull(Shadows.shadowOf((android.app.Application) context).getNextStartedActivity());
        prefs.setAutoStartOnBoot(true);
        receiver.onReceive(context, new Intent("example.test.UNRELATED"));
        assertNull(Shadows.shadowOf((android.app.Application) context).getNextStartedActivity());
        receiver.onReceive(context, new Intent(Intent.ACTION_BOOT_COMPLETED));
        Intent launch = Shadows.shadowOf((android.app.Application) context).getNextStartedActivity();
        assertNotNull(launch); assertEquals(MainActivity.class.getName(), launch.getComponent().getClassName());
        assertTrue((launch.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK) != 0);
    }

    @Test public void sharedSourceIsStagedUntilSaveAndDoesNotReplaceBeijingAggregation() {
        ChannelRepository repository = ChannelRepository.getInstance(context);
        int oldCount = repository.previewChannels("beijing", IptvSettings.ISP_ALL_MERGED, false).size();
        SharedChannelListItem item = shared(42, "测试列表");
        repository.setUploadedChannelSources(Collections.singletonList(item));
        assertEquals(oldCount, repository.previewChannels("beijing", IptvSettings.ISP_ALL_MERGED, false).size());
        try (ActivityController<MainActivity> life = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity = life.get(); IptvChannel original = activity.getCurrentChannel();
            activity.findViewById(R.id.btn_open_settings).performClick(); AlertDialog settings = latest();
            SourceSettingsController draft = ReflectionHelpers.getField(activity, "sourceSettingsController");
            draft.stageShared(item);
            assertEquals(0, prefs.getIspProvider()); assertSame(original, activity.getCurrentChannel());
            assertEquals(1, draft.preview().size());
            settings.findViewById(R.id.btn_settings_save).performClick();
            assertEquals(IptvSettings.ISP_USER_UPLOADED_LIST, prefs.getIspProvider());
            assertEquals(item.getSourceKey(), prefs.getSelectedUploadedSourceKey());
            assertEquals("http://example.test/42.ts", activity.getCurrentChannel().getRawUrl());
        }
    }

    @Test public void rejectedSharedContentKeepsTheCurrentSource() {
        ChannelRepository repository = ChannelRepository.getInstance(context);
        SharedChannelListItem invalid = new SharedChannelListItem(1, "bad.m3u", "河北", "", "联通", "直连", "",
                1, 1, "not a playlist", "");
        assertFalse(repository.selectUploadedChannelSource(invalid));
        assertEquals(0, prefs.getIspProvider());
    }

    @Test public void startupDoesNotFetchPublicListsAndOpeningUploadDoesNotSendThem() {
        ChannelListShareManager manager = ChannelListShareManager.getInstance(context);
        try (ActivityController<MainActivity> life = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity = life.get(); activity.findViewById(R.id.btn_open_settings).performClick();
            latest().findViewById(R.id.btn_settings_share).performClick();
            assertTrue(latest().isShowing());
            assertNull(manager.getLastListResponse());
            assertNull(manager.getLastCheckResponse());
            assertNull(manager.getLastUploadResponse());
            assertFalse(IptvSettings.ENABLE_DEVICE_REPORTING);
            assertFalse(IptvSettings.ENABLE_UPSTREAM_UPDATES);
        }
    }
    @Test public void sharedListsKeepSeparateFavoritesAndRememberTheLastChannel() {
        ChannelRepository repository = ChannelRepository.getInstance(context);
        SharedChannelListItem first = shared(42, "第一列表");
        SharedChannelListItem second = shared(43, "第二列表").withM3uContent(first.m3uContent, 1);
        assertTrue(repository.selectUploadedChannelSource(first));
        prefs.toggleFavorite("http://example.test/42.ts");
        prefs.setLastChannelUrl("http://example.test/remembered.ts");
        assertTrue(repository.selectUploadedChannelSource(second));
        assertTrue(prefs.getFavoriteUrls().isEmpty());
        assertTrue(repository.selectUploadedChannelSource(first));
        assertTrue(prefs.getFavoriteUrls().contains("http://example.test/42.ts"));
        assertEquals("http://example.test/remembered.ts", prefs.getLastChannelUrl());
    }
    @Test public void aSecondOkHeldDownKeepsTheLongPressActionInsteadOfOpeningTheDrawer() {
        try (ActivityController<MainActivity> life = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity = life.get(); fullScreen(activity); ok(activity); tick(100);
            long now = android.os.SystemClock.uptimeMillis();
            activity.dispatchKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, 0));
            tick(MainActivity.LONG_PRESS_OK_TIMESHIFT_MS + 1);
            assertEquals(View.GONE, activity.findViewById(R.id.channel_drawer_panel).getVisibility());
            assertTrue(ReflectionHelpers.<Boolean>getField(activity, "longPressTimeshiftTriggered"));
        }
    }
}
