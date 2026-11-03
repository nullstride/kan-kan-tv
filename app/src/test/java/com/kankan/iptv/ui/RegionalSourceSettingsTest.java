package com.kankan.iptv.ui;

import android.widget.TextView;
import androidx.appcompat.app.AlertDialog;
import androidx.test.core.app.ApplicationProvider;
import com.kankan.iptv.IptvApplication;
import com.kankan.iptv.R;
import com.kankan.iptv.config.IptvSettings;
import com.kankan.iptv.model.IptvChannel;
import com.kankan.iptv.player.IjkVideoView;
import com.kankan.iptv.player.PlaybackFailure;
import java.util.Arrays;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.util.ReflectionHelpers;
import tv.danmaku.ijk.media.player.IMediaPlayer;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=33, application=IptvApplication.class)
public class RegionalSourceSettingsTest {
    @Before public void configured() {
        IptvSettings settings=new IptvSettings(ApplicationProvider.getApplicationContext());
        settings.setIspProvider(0);settings.setPlayerType(IptvSettings.PLAYER_ANDROID_MEDIA);
    }
    private AlertDialog latest() { return (AlertDialog)ShadowDialog.getLatestDialog(); }
    private AlertDialog stageHebei(MainActivity activity) {
        activity.findViewById(R.id.btn_open_settings).performClick();
        AlertDialog settings=latest();settings.findViewById(R.id.settings_tab_channels).performClick();
        settings.findViewById(R.id.btn_settings_source).performClick();
        AlertDialog source=latest();
        android.view.View region=source.findViewById(R.id.btn_settings_source_region);
        if (region!=null) region.performClick();else source.getButton(AlertDialog.BUTTON_NEUTRAL).performClick();
        latest().getListView().performItemClick(null,2,2);
        latest().getListView().performItemClick(null,0,0);
        assertTrue(((TextView)settings.findViewById(R.id.tv_settings_source_summary)).getText().toString().contains("河北联通"));
        return settings;
    }
    @Test public void changingOnlyProvinceIsADraftAndDiscardKeepsBeijing() {
        try(ActivityController<MainActivity> life=Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity=life.get();IptvSettings prefs=new IptvSettings(activity);
            IptvChannel original=activity.getCurrentChannel();AlertDialog settings=stageHebei(activity);
            assertEquals("beijing",prefs.getSourceRegion());assertSame(original,activity.getCurrentChannel());
            assertTrue(activity.networkCheckConfig().description().contains("河北联通"));
            settings.findViewById(R.id.btn_settings_cancel).performClick();
            latest().getButton(AlertDialog.BUTTON_NEUTRAL).performClick();
            assertEquals("beijing",prefs.getSourceRegion());assertSame(original,activity.getCurrentChannel());
        }
    }
    @Test public void savingCommitsProvinceAndIspAndRetainsPlaybackAndFavoritePreferences() {
        IptvSettings prefs=new IptvSettings(ApplicationProvider.getApplicationContext());
        prefs.toggleFavorite("rtp://239.3.1.129:8008");
        try(ActivityController<MainActivity> life=Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity=life.get();AlertDialog settings=stageHebei(activity);
            settings.findViewById(R.id.btn_settings_save).performClick();
            assertEquals("hebei",prefs.getSourceRegion());assertEquals(0,prefs.getIspProvider());
            assertEquals(IptvSettings.PLAYER_ANDROID_MEDIA,prefs.getPlayerType());
            assertFalse(prefs.getFavoriteUrls().contains("rtp://239.3.1.129:8008"));
            assertTrue(activity.getCurrentChannel().getIspName().contains("河北"));
            prefs.setSource("beijing",0);
            assertTrue(prefs.getFavoriteUrls().contains("rtp://239.3.1.129:8008"));
        }
    }
    @Test public void networkFailureTriesBoundedSameChannelRoutesAndNeverChangesTheSelectedSource() {
        try(ActivityController<MainActivity> life=Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity=life.get();IjkVideoView video=activity.findViewById(R.id.ijk_video_view);
            IptvChannel channel=new IptvChannel();channel.setRawUrl("http://example.test/primary.ts");channel.setDisplayName("测试台");
            channel.setAlternativeUrls(Arrays.asList("http://example.test/backup.ts","http://example.test/second.ts","http://example.test/excess.ts"));
            activity.playChannel(channel,false);
            IMediaPlayer.OnErrorListener error=ReflectionHelpers.getField(video,"mOnErrorListener");
            ReflectionHelpers.setField(video,"mLastFailure",PlaybackFailure.NETWORK);error.onError(null,1,-110);
            assertEquals("http://example.test/backup.ts",ReflectionHelpers.getField(video,"mUri").toString());
            ReflectionHelpers.setField(video,"mLastFailure",PlaybackFailure.NETWORK);error.onError(null,1,-110);
            assertEquals("http://example.test/second.ts",ReflectionHelpers.getField(video,"mUri").toString());
            ReflectionHelpers.setField(video,"mLastFailure",PlaybackFailure.NETWORK);error.onError(null,1,-110);
            assertEquals(2,(int)ReflectionHelpers.getField(activity,"alternativeAttempt"));
            assertEquals("http://example.test/primary.ts",new IptvSettings(activity).getLastChannelUrl());
            assertSame(channel,activity.getCurrentChannel());
        }
    }
    @Test public void decodeAndTimeshiftFailuresDoNotSilentlySwitchToAnotherLiveUrl() {
        try(ActivityController<MainActivity> life=Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity=life.get();IjkVideoView video=activity.findViewById(R.id.ijk_video_view);
            IptvChannel channel=new IptvChannel();channel.setRawUrl("http://example.test/primary.ts");
            channel.setAlternativeUrls(Arrays.asList("http://example.test/backup.ts"));activity.playChannel(channel,false);
            IMediaPlayer.OnErrorListener error=ReflectionHelpers.getField(video,"mOnErrorListener");
            ReflectionHelpers.setField(video,"mLastFailure",PlaybackFailure.VIDEO_DECODER);error.onError(null,1,0);
            assertEquals(0,(int)ReflectionHelpers.getField(activity,"alternativeAttempt"));
            activity.playChannel(channel,false);ReflectionHelpers.setField(activity,"isInTimeshiftPlayback",true);
            ReflectionHelpers.setField(video,"mLastFailure",PlaybackFailure.NETWORK);error.onError(null,1,-110);
            assertEquals(0,(int)ReflectionHelpers.getField(activity,"alternativeAttempt"));
        }
    }
}
