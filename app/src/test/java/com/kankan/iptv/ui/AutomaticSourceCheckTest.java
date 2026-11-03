package com.kankan.iptv.ui;

import android.os.Looper;
import androidx.appcompat.app.AlertDialog;
import androidx.test.core.app.ApplicationProvider;
import com.kankan.iptv.IptvApplication;
import com.kankan.iptv.R;
import com.kankan.iptv.config.IptvSettings;
import com.kankan.iptv.model.IptvChannel;
import com.kankan.iptv.network.NetworkSnapshot;
import com.kankan.iptv.player.IjkVideoView;
import com.kankan.iptv.repository.ChannelRepository;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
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
@Config(sdk=33, application=IptvApplication.class)
public class AutomaticSourceCheckTest {
    private static final String PLAYLIST="#EXTM3U\n#EXTINF:-1,First\nhttp://example.test/first.ts\n#EXTINF:-1,Second\nhttp://example.test/second.ts\n";
    @Before public void source() {
        IptvSettings settings=new IptvSettings(ApplicationProvider.getApplicationContext());
        settings.setPlayerType(IptvSettings.PLAYER_ANDROID_MEDIA);
        ChannelRepository.getInstance(ApplicationProvider.getApplicationContext()).importCustomM3uContent(PLAYLIST,"test.m3u",true);
    }
    private static class Probe extends SourceNetworkController {
        final CountDownLatch started=new CountDownLatch(1), release=new CountDownLatch(1), returned=new CountDownLatch(1);
        final IptvChannel detected; final boolean fallback;
        Probe(MainActivity activity,IptvChannel detected,boolean fallback) {
            super(activity,new IptvSettings(activity),ChannelRepository.getInstance(activity));
            this.detected=detected;this.fallback=fallback;
        }
        @Override SampleResult checkSample(List<IptvChannel> channels,CheckConfig config) {
            started.countDown();
            try { release.await(3,TimeUnit.SECONDS); }
            catch(InterruptedException ignored) { Thread.currentThread().interrupt(); }
            finally { returned.countDown(); }
            return new SampleResult(1,detected == null ? 0 : 1,"","received",fallback,detected,false);
        }
    }
    private Probe replace(MainActivity activity,IptvChannel detected,boolean fallback) {
        SourceNetworkController existing=ReflectionHelpers.getField(activity,"sourceNetworkController");existing.close();
        Probe probe=new Probe(activity,detected,fallback);ReflectionHelpers.setField(activity,"sourceNetworkController",probe);
        return probe;
    }
    private void begin(MainActivity activity,Probe probe) throws Exception {
        java.lang.reflect.Method method=SourceNetworkController.class.getDeclaredMethod("checkNow",SourceNetworkController.CheckConfig.class,boolean.class,boolean.class);
        method.setAccessible(true);method.invoke(probe,activity.networkCheckConfig(),true,false);
        assertTrue(probe.started.await(2,TimeUnit.SECONDS));
    }
    private void complete(Probe probe) throws Exception {
        probe.release.countDown();assertTrue(probe.returned.await(2,TimeUnit.SECONDS));
        for(int i=0;i<30;i++) { Thread.sleep(10);Shadows.shadowOf(Looper.getMainLooper()).idle(); }
    }
    @Test public void receivedOtherChannelWaitsForAnExplicitPlayAction() throws Exception {
        try(ActivityController<MainActivity> life=Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity=life.get();List<IptvChannel> channels=ChannelRepository.getInstance(activity).getAllChannels();
            activity.playChannel(channels.get(0),false);Probe probe=replace(activity,channels.get(1),false);
            begin(activity,probe);complete(probe);
            assertEquals(channels.get(0).getRawUrl(),activity.getCurrentChannel().getRawUrl());
            AlertDialog result=(AlertDialog)ShadowDialog.getLatestDialog();
            assertEquals("播放已检测频道",result.getButton(AlertDialog.BUTTON_POSITIVE).getText().toString());
            result.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals(channels.get(1).getRawUrl(),activity.getCurrentChannel().getRawUrl());
            assertEquals(IptvSettings.ISP_CUSTOM_M3U,new IptvSettings(activity).getIspProvider());
        }
    }
    @Test public void changingChannelDiscardsAnOldAutomaticProbeResult() throws Exception {
        try(ActivityController<MainActivity> life=Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity=life.get();List<IptvChannel> channels=ChannelRepository.getInstance(activity).getAllChannels();
            activity.playChannel(channels.get(0),false);Probe probe=replace(activity,channels.get(0),false);
            begin(activity,probe);activity.playChannel(channels.get(1),false);complete(probe);
            assertEquals(channels.get(1).getRawUrl(),activity.getCurrentChannel().getRawUrl());
            assertEquals(channels.get(1).getRawUrl(),ReflectionHelpers.getField(activity.findViewById(R.id.ijk_video_view),"mUri").toString());
            assertFalse(((AlertDialog)ShadowDialog.getLatestDialog()).isShowing());
        }
    }
    @Test public void backgroundCancelsProbeAndCannotAutoResumeTheOldChannel() throws Exception {
        try(ActivityController<MainActivity> life=Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity=life.get();IptvChannel channel=activity.getCurrentChannel();Probe probe=replace(activity,channel,false);
            begin(activity,probe);long sequence=ReflectionHelpers.getField(activity.findViewById(R.id.ijk_video_view),"mRequestSequence");
            life.pause();complete(probe);
            assertEquals(sequence,(long)ReflectionHelpers.getField(activity.findViewById(R.id.ijk_video_view),"mRequestSequence"));
            assertFalse(((AlertDialog)ShadowDialog.getLatestDialog()).isShowing());
        }
    }
    @Test public void networkChangeInvalidatesTheProbeWithoutChangingSource() throws Exception {
        try(ActivityController<MainActivity> life=Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity=life.get();Probe probe=replace(activity,activity.getCurrentChannel(),false);
            IptvSettings prefs=new IptvSettings(activity);prefs.setLastNetworkFingerprint("previous-test-network");
            begin(activity,probe);probe.acceptNetwork(new NetworkSnapshot("next-test-network","Wi-Fi"));complete(probe);
            assertEquals(IptvSettings.ISP_CUSTOM_M3U,prefs.getIspProvider());
            assertEquals(-1,(int)ReflectionHelpers.getField(activity,"sessionTransportMode"));
        }
    }
    @Test public void rtspProbeIsUnconfirmedAndNeverReportsReceivedMedia() {
        try(ActivityController<MainActivity> life=Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity=life.get();SourceNetworkController guide=new SourceNetworkController(activity,new IptvSettings(activity),ChannelRepository.getInstance(activity));
            IptvChannel channel=new IptvChannel();channel.setRawUrl("rtsp://example.test/live");
            SourceNetworkController.SampleResult result=guide.checkSample(java.util.Collections.singletonList(channel),activity.networkCheckConfig());
            assertEquals(0,result.received);assertTrue(result.rtspOnly);assertNull(result.firstChannel);guide.close();
        }
    }

    @Test @Config(qualifiers="sw320dp-w640dp-h320dp-land-mdpi")
    public void wifiActionIsVisibleBeforeLongGuidanceInAShortWindow() throws Exception {
        ChannelRepository.getInstance(ApplicationProvider.getApplicationContext()).importCustomM3uContent(
                "#EXTM3U\n#EXTINF:-1,Empty\nrtp://239.255.77.77:19000\n","test.m3u",true);
        try(ActivityController<MainActivity> life=Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity=life.get();Probe probe=replace(activity,null,false);
            begin(activity,probe);complete(probe);
            AlertDialog result=(AlertDialog)ShadowDialog.getLatestDialog();
            android.view.View surface=result.getWindow().getDecorView();
            int width=result.getWindow().getAttributes().width,height=result.getWindow().getAttributes().height;
            surface.measure(android.view.View.MeasureSpec.makeMeasureSpec(width,android.view.View.MeasureSpec.EXACTLY),
                    android.view.View.MeasureSpec.makeMeasureSpec(height,android.view.View.MeasureSpec.EXACTLY));
            surface.layout(0,0,width,height);
            java.util.ArrayList<android.view.View> matches=new java.util.ArrayList<>();
            surface.findViewsWithText(matches,"打开 Wi-Fi 设置",android.view.View.FIND_VIEWS_WITH_TEXT);
            assertFalse(matches.isEmpty());
            android.graphics.Rect visible=new android.graphics.Rect();android.view.View wifi=matches.get(0);
            assertTrue(wifi.getLocalVisibleRect(visible));assertEquals(wifi.getHeight(),visible.height());
            wifi.performClick();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals(android.provider.Settings.ACTION_WIFI_SETTINGS,
                    Shadows.shadowOf(activity).getNextStartedActivity().getAction());
        }
    }

    private AlertDialog awaitAction(String label) throws Exception {
        for (int i = 0; i < 150; i++) {
            Thread.sleep(10); Shadows.shadowOf(Looper.getMainLooper()).idle();
            AlertDialog dialog = (AlertDialog) ShadowDialog.getLatestDialog();
            if (dialog != null && dialog.getButton(AlertDialog.BUTTON_POSITIVE) != null
                    && label.contentEquals(dialog.getButton(AlertDialog.BUTTON_POSITIVE).getText())) return dialog;
        }
        throw new AssertionError("Expected action: " + label);
    }

    @Test public void rtspFirstSelectionAndLaterRetryReallyPlayWithoutChangingThePreferredCore() throws Exception {
        android.content.Context context = ApplicationProvider.getApplicationContext();
        context.getSharedPreferences("bj_unicom_iptv_prefs", 0).edit().clear().commit();
        IptvSettings prefs = new IptvSettings(context);
        try (ActivityController<MainActivity> life = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity = life.get();
            AlertDialog welcome = (AlertDialog) ShadowDialog.getLatestDialog();
            welcome.findViewById(R.id.btn_welcome_region).performClick();
            ((AlertDialog) ShadowDialog.getLatestDialog()).getListView().performItemClick(null, 13, 13);
            welcome.findViewById(R.id.welcome_source_unicom).performClick();
            welcome.findViewById(R.id.btn_welcome_check).performClick();
            AlertDialog result = awaitAction("使用并尝试播放");
            assertFalse(prefs.hasChosenSource());
            result.getButton(AlertDialog.BUTTON_NEUTRAL).performClick();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            result = awaitAction("使用并尝试播放");
            assertFalse(prefs.hasChosenSource());
            result.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals("jiangxi", prefs.getSourceRegion());
            assertEquals(0, prefs.getIspProvider());
            assertTrue(activity.getCurrentChannel().getRawUrl().startsWith("rtsp://"));
            IjkVideoView video = activity.findViewById(R.id.ijk_video_view);
            assertTrue(video.getDecoderName().contains("AndroidMediaPlayer"));
            assertEquals(IptvSettings.PLAYER_UTV, prefs.getPlayerType());
            video.stopPlayback();
            long before = ReflectionHelpers.getField(video, "mRequestSequence");
            SourceNetworkController guide = ReflectionHelpers.getField(activity, "sourceNetworkController");
            guide.checkNow();
            awaitAction("尝试播放").getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertTrue((long) ReflectionHelpers.getField(video, "mRequestSequence") > before);
            assertEquals(IptvSettings.PLAYER_UTV, prefs.getPlayerType());
        }
    }
}
