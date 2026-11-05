package com.kankan.iptv.ui;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import androidx.test.core.app.ApplicationProvider;
import com.kankan.iptv.IptvApplication;
import com.kankan.iptv.R;
import com.kankan.iptv.config.IptvSettings;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

/** Launch lifecycle and first-use interaction contracts, not animation implementation snapshots. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {23, 33}, application = IptvApplication.class,
        qualifiers = "sw360dp-w800dp-h360dp-land-mdpi")
public class StartupIntroTest {
    private final Context context = ApplicationProvider.getApplicationContext();

    private Intent launcher() {
        return new Intent(context, MainActivity.class).setAction(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER);
    }

    private StartupIntro intro(MainActivity activity) {
        return ReflectionHelpers.getField(activity, "startupIntro");
    }

    @Test public void openingAudioFollowsMediaVolumeWhileTheRingerStaysInVibrate() {
        android.media.AudioManager manager = (android.media.AudioManager)
                context.getSystemService(Context.AUDIO_SERVICE);
        manager.setRingerMode(android.media.AudioManager.RINGER_MODE_VIBRATE);
        manager.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, 5, 0);
        assertTrue(StartupSound.mediaAudible(manager));
        manager.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, 0, 0);
        assertFalse(StartupSound.mediaAudible(manager));
        assertEquals(android.media.AudioManager.RINGER_MODE_VIBRATE, manager.getRingerMode());
    }

    @Test public void firstUseInitializesTheRealPageButDefersTheSourcePicker() {
        try (ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class, launcher()).setup().visible()) {
            MainActivity activity = controller.get();
            assertNotNull(activity.findViewById(R.id.root_container));
            assertNotNull(activity.findViewById(R.id.startup_intro));
            assertEquals(0f, activity.findViewById(R.id.root_container).getAlpha(), 0f);
            assertNotNull(ReflectionHelpers.getField(activity, "sourceNetworkController"));
            assertNull(ShadowDialog.getLatestDialog());
            assertEquals(0f, activity.findViewById(R.id.waiting_logo).getAlpha(), 0f);
            intro(activity).finish();
            assertNull(activity.findViewById(R.id.startup_intro));
            assertEquals(1f, activity.findViewById(R.id.root_container).getAlpha(), 0f);
            assertEquals(1f, activity.findViewById(R.id.waiting_logo).getAlpha(), 0f);
            assertEquals(1f, activity.findViewById(R.id.preview_label).getAlpha(), 0f);
            assertNotNull(ShadowDialog.getLatestDialog());
            assertTrue(ShadowDialog.getLatestDialog().isShowing());
        }
    }

    @Test public void backgroundingFinishesTheDecorationAndDefersThePickerUntilResume() {
        try (ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class, launcher()).setup().visible()) {
            controller.pause();
            assertNull(controller.get().findViewById(R.id.startup_intro));
            assertEquals(1f, controller.get().findViewById(R.id.root_container).getAlpha(), 0f);
            assertEquals(1f, controller.get().findViewById(R.id.waiting_logo).getAlpha(), 0f);
            assertEquals(1f, controller.get().findViewById(R.id.preview_label).getAlpha(), 0f);
            assertNull(ShadowDialog.getLatestDialog());
            controller.resume();
            assertNull(controller.get().findViewById(R.id.startup_intro));
            assertEquals(1f, controller.get().findViewById(R.id.waiting_logo).getAlpha(), 0f);
            assertNotNull(ShadowDialog.getLatestDialog());
        }
    }

    @Test public void configuredPlaybackStartsUnderTheDecoration() {
        new IptvSettings(context).setIspProvider(IptvSettings.ISP_BEIJING_UNICOM);
        try (ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class, launcher()).setup().visible()) {
            assertNotNull(controller.get().findViewById(R.id.startup_intro));
            assertNotNull(ReflectionHelpers.getField(controller.get(), "currentChannel"));
            assertNotNull(controller.get().findViewById(R.id.ijk_video_view));
        }
    }

    @Test public void changedNetworkIsCheckedOnlyAfterTheOpeningHasLeftTheScreen() {
        IptvSettings prefs = new IptvSettings(context);
        prefs.setIspProvider(IptvSettings.ISP_BEIJING_UNICOM);
        prefs.setLastNetworkFingerprint("previous-test-network");
        try (ActivityController<MainActivity> life = Robolectric.buildActivity(MainActivity.class, launcher()).setup().visible()) {
            MainActivity activity = life.get();
            SourceNetworkController network = ReflectionHelpers.getField(activity, "sourceNetworkController");
            assertFalse(ReflectionHelpers.getField(network, "resumed"));
            assertNull(ShadowDialog.getLatestDialog());
            intro(activity).finish();
            assertNull(activity.findViewById(R.id.startup_intro));
            assertTrue(ReflectionHelpers.getField(network, "resumed"));
            assertNotNull(ShadowDialog.getLatestDialog());
            assertTrue(ShadowDialog.getLatestDialog().isShowing());
        }
    }

    @Test public void aPlaybackFailureCannotShowNetworkUiOverTheOpening() {
        new IptvSettings(context).setIspProvider(IptvSettings.ISP_BEIJING_UNICOM);
        try (ActivityController<MainActivity> life = Robolectric.buildActivity(MainActivity.class, launcher()).setup().visible()) {
            MainActivity activity = life.get();
            SourceNetworkController network = ReflectionHelpers.getField(activity, "sourceNetworkController");
            network.playbackFailed(true);
            network.playbackFailed(true);
            assertNull(ShadowDialog.getLatestDialog());
            intro(activity).finish();
            assertNotNull(ShadowDialog.getLatestDialog());
            assertTrue(ShadowDialog.getLatestDialog().isShowing());
        }
    }

    @Test public void recoveredPlaybackDiscardsAnOpeningFailureInsteadOfShowingAStaleNotice() {
        new IptvSettings(context).setIspProvider(IptvSettings.ISP_BEIJING_UNICOM);
        try (ActivityController<MainActivity> life = Robolectric.buildActivity(MainActivity.class, launcher()).setup().visible()) {
            MainActivity activity = life.get();
            SourceNetworkController network = ReflectionHelpers.getField(activity, "sourceNetworkController");
            network.playbackFailed(true);
            network.playbackSucceeded();
            intro(activity).finish();
            assertNull(ShadowDialog.getLatestDialog());
        }
    }

    @Test public void backgroundingDiscardsAnOpeningFailureBeforeTheNextResume() {
        new IptvSettings(context).setIspProvider(IptvSettings.ISP_BEIJING_UNICOM);
        try (ActivityController<MainActivity> life = Robolectric.buildActivity(MainActivity.class, launcher()).setup().visible()) {
            SourceNetworkController network = ReflectionHelpers.getField(life.get(), "sourceNetworkController");
            network.playbackFailed(true);
            life.pause();
            assertNull(ShadowDialog.getLatestDialog());
            life.resume();
            assertNull(ShadowDialog.getLatestDialog());
        }
    }

    @Test public void thePageIsPreparedDuringTheSettledHoldBeforeTheExitRevealsIt() {
        try (ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class, launcher()).setup().visible()) {
            MainActivity activity = controller.get();
            assertEquals(android.view.View.VISIBLE, activity.findViewById(R.id.root_container).getVisibility());
            assertEquals(0f, activity.findViewById(R.id.root_container).getAlpha(), 0f);
            StartupIntroView decoration = activity.findViewById(R.id.startup_intro);
            decoration.setElapsed(StartupIntro.SETTLED_MS);
            assertEquals(1f, activity.findViewById(R.id.root_container).getAlpha(), 0f);
            assertNotNull(activity.findViewById(R.id.startup_intro));
            assertNull(ShadowDialog.getLatestDialog());
            intro(activity).finish();
            assertEquals(1f, activity.findViewById(R.id.root_container).getAlpha(), 0f);
        }
    }

    @Test public void reopeningTheActivityInTheSameProcessDoesNotReplay() {
        new IptvSettings(context).setIspProvider(IptvSettings.ISP_BEIJING_UNICOM);
        try (ActivityController<MainActivity> first = Robolectric.buildActivity(MainActivity.class, launcher()).setup().visible()) {
            assertNotNull(first.get().findViewById(R.id.startup_intro));
        }
        try (ActivityController<MainActivity> next = Robolectric.buildActivity(MainActivity.class, launcher()).setup().visible()) {
            assertNull(next.get().findViewById(R.id.startup_intro));
        }
    }

    @Test public void disablingAnimationsOpensTheSourcePickerImmediately() {
        Settings.Global.putFloat(context.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 0f);
        try (ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class, launcher()).setup().visible()) {
            assertNull(controller.get().findViewById(R.id.startup_intro));
            assertNotNull(ShadowDialog.getLatestDialog());
        } finally {
            Settings.Global.putFloat(context.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
        }
    }

    @Test public void importEntryDoesNotWaitForBranding() {
        new IptvSettings(context).setIspProvider(IptvSettings.ISP_BEIJING_UNICOM);
        Intent external = new Intent(context, MainActivity.class).setAction(Intent.ACTION_VIEW);
        try (ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class, external).setup().visible()) {
            assertNull(controller.get().findViewById(R.id.startup_intro));
        }
    }

    @Test public void restoredActivityDoesNotReplay() {
        new IptvSettings(context).setIspProvider(IptvSettings.ISP_BEIJING_UNICOM);
        try (ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class, launcher())
                .create(new Bundle()).start().resume().visible()) {
            assertNull(controller.get().findViewById(R.id.startup_intro));
        }
    }
}
