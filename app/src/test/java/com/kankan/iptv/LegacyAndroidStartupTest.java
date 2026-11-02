package com.kankan.iptv;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.os.Build;
import android.view.SurfaceView;
import android.view.TextureView;
import android.widget.CompoundButton;
import androidx.test.core.app.ApplicationProvider;
import com.kankan.iptv.config.IptvSettings;
import com.kankan.iptv.network.NetworkSnapshot;
import com.kankan.iptv.player.IjkVideoView;
import com.kankan.iptv.ui.MainActivity;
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

/** Exercise the real Application and Activity, including the API21 network observers. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {21, 23, 24, 29, 30, 33}, application = IptvApplication.class,
        qualifiers = "sw360dp-w800dp-h360dp-land-mdpi")
public class LegacyAndroidStartupTest {
    private final Context context = ApplicationProvider.getApplicationContext();

    @Test public void firstLaunchStartsBothObserversAndReleasesTheActivityObserver() {
        assertFirstLaunch();
    }

    @Test @Config(sdk = {21, 24}, qualifiers = "sw720dp-w1280dp-h720dp-land-television-mdpi")
    public void oldTelevisionsCanStartWithCompatibleVideoAndNetworkObservers() {
        assertFirstLaunch();
    }

    private void assertFirstLaunch() {
        ConnectivityManager connectivity = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
        assertEquals(1, Shadows.shadowOf(connectivity).getNetworkCallbacks().size());
        try (ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup().visible()) {
            MainActivity activity = controller.get();
            assertNotNull(activity.findViewById(R.id.root_container));
            assertNotNull("First-use source picker must open on old systems", ShadowDialog.getLatestDialog());
            assertEquals(2, Shadows.shadowOf(connectivity).getNetworkCallbacks().size());
            IjkVideoView video = activity.findViewById(R.id.ijk_video_view);
            if (Build.VERSION.SDK_INT < 24) assertTrue(video.getChildAt(0) instanceof TextureView);
            else assertTrue(video.getChildAt(0) instanceof SurfaceView);
        }
        assertEquals("The application observer survives Activity destruction", 1,
                Shadows.shadowOf(connectivity).getNetworkCallbacks().size());
    }

    @Test public void configuredPlaybackAndSettingsUseTheSameCompatibleRenderer() {
        IptvSettings settings = new IptvSettings(context);
        settings.setIspProvider(IptvSettings.ISP_BEIJING_UNICOM);
        settings.setPlayerType(IptvSettings.PLAYER_ANDROID_MEDIA);
        settings.setRenderViewType(IjkVideoView.RENDER_SURFACE_VIEW);
        try (ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup().visible()) {
            MainActivity activity = controller.get();
            IjkVideoView video = activity.findViewById(R.id.ijk_video_view);
            video.setRender(IjkVideoView.RENDER_SURFACE_VIEW);
            if (Build.VERSION.SDK_INT < 24) {
                assertTrue(video.getChildAt(0) instanceof TextureView);
                assertEquals(IjkVideoView.RENDER_TEXTURE_VIEW, settings.getRenderViewType());
            } else {
                assertTrue(video.getChildAt(0) instanceof SurfaceView);
                assertEquals(IjkVideoView.RENDER_SURFACE_VIEW, settings.getRenderViewType());
                video.setRender(IjkVideoView.RENDER_TEXTURE_VIEW);
                assertTrue(video.getChildAt(0) instanceof TextureView);
                video.setRender(IjkVideoView.RENDER_SURFACE_VIEW);
                assertTrue(video.getChildAt(0) instanceof SurfaceView);
            }
            assertEquals("Runtime compatibility must not overwrite the stored render preference", 0,
                    context.getSharedPreferences("bj_unicom_iptv_prefs", Context.MODE_PRIVATE)
                            .getInt("render_view_type", -1));
            activity.findViewById(R.id.btn_open_settings).performClick();
            android.app.Dialog dialog = ShadowDialog.getLatestDialog();
            assertNotNull(dialog);
            CompoundButton render = dialog.findViewById(R.id.cb_settings_textureview);
            assertNotNull(render);
            assertEquals(Build.VERSION.SDK_INT < 24, render.isChecked());
            assertEquals(Build.VERSION.SDK_INT >= 24, render.isEnabled());
            dialog.dismiss();
        }
    }

    @Test public void networkObservationIncludesRestrictedVpnAndNonInternetIptvNetworks() {
        NetworkRequest request = NetworkSnapshot.observedNetworks();
        NetworkCapabilities requirements = ReflectionHelpers.getField(request, "networkCapabilities");
        assertFalse(requirements.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET));
        assertFalse(requirements.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_RESTRICTED));
        assertFalse(requirements.hasCapability(NetworkCapabilities.NET_CAPABILITY_TRUSTED));
        assertFalse(requirements.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN));
    }
}
