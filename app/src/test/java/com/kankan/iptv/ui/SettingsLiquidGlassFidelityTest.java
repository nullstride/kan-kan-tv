package com.kankan.iptv.ui;

import android.content.res.ColorStateList;
import android.graphics.Rect;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.RadioGroup;
import android.widget.TextView;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.SwitchCompat;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.DisplayCutoutCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.test.core.app.ApplicationProvider;
import com.kankan.iptv.IptvApplication;
import com.kankan.iptv.R;
import com.kankan.iptv.config.IptvSettings;
import java.util.Collections;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;

import static org.junit.Assert.*;

/**
 * Automated fidelity contracts AUTO-01 through AUTO-14 from
 * docs/settings-redesign-test-plan-20261214.md.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, application = IptvApplication.class)
public class SettingsLiquidGlassFidelityTest {
    @Before public void configured() {
        new IptvSettings(ApplicationProvider.getApplicationContext())
                .setIspProvider(IptvSettings.ISP_BEIJING_UNICOM);
    }

    private static AlertDialog openSettings(MainActivity activity) {
        activity.findViewById(R.id.btn_open_settings).performClick();
        return (AlertDialog) ShadowDialog.getLatestDialog();
    }

    // AUTO-01 & AUTO-02: Non-green Liquid Glass switches & non-inverted white focused text
    @Test @Config(qualifiers = "sw360dp-w640dp-h360dp-land-television-mdpi")
    public void liquidGlassFocusKeepsWhiteTextAndSwitchesNeverUseGreenTrack() {
        ColorStateList catText = ContextCompat.getColorStateList(
                ApplicationProvider.getApplicationContext(), R.color.settings_category_text);
        ColorStateList ctrlText = ContextCompat.getColorStateList(
                ApplicationProvider.getApplicationContext(), R.color.settings_control_text);
        int[] focusedState = {android.R.attr.state_enabled, android.R.attr.state_focused};
        assertEquals(0xFFFFFFFF, catText.getColorForState(focusedState, 0));
        assertEquals(0xFFFFFFFF, ctrlText.getColorForState(focusedState, 0));

        try (ActivityController<MainActivity> life = Robolectric.buildActivity(MainActivity.class).setup()) {
            AlertDialog settings = openSettings(life.get());
            int[] switches = {
                    R.id.cb_settings_mediacodec, R.id.cb_settings_hevc,
                    R.id.cb_settings_opensles, R.id.cb_settings_all_channels, R.id.cb_settings_auto_start
            };
            for (int id : switches) {
                SwitchCompat sw = settings.findViewById(id);
                assertNull(sw.getTrackTintList());
                assertTrue(LiquidGlassSwitchDrawables.isLiquidGlassTrack(sw.getTrackDrawable()));
            }
        }
    }

    // AUTO-03 & AUTO-04: TV sidebar anti-double-border pill hiding & clipChildren=false on cards
    @Test @Config(qualifiers = "sw360dp-w640dp-h360dp-land-television-mdpi")
    public void tvSidebarHidesUnderlyingSelectedPillWhenFocusedAndCardsDoNotClipFocus() {
        try (ActivityController<MainActivity> life = Robolectric.buildActivity(MainActivity.class).setup()) {
            AlertDialog settings = openSettings(life.get());
            View navNet = settings.findViewById(R.id.settings_tab_network);
            View navPlay = settings.findViewById(R.id.settings_tab_playback);
            View navPill = settings.findViewById(R.id.settings_nav_pill);

            navNet.requestFocus();
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
                    .idleFor(java.time.Duration.ofMillis(250));
            assertEquals(0f, navPill.getAlpha(), 0.05f);

            navPlay.requestFocus();
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
                    .idleFor(java.time.Duration.ofMillis(250));
            assertEquals(1f, navPill.getAlpha(), 0.05f);

            int[] cards = {
                    R.id.card_network_access, R.id.ijk_decode_options,
                    R.id.card_playback_adv, R.id.card_channels_source, R.id.card_channels_custom
            };
            for (int id : cards) {
                ViewGroup card = settings.findViewById(id);
                assertFalse("TV card must not clip scaled focus: " + id, card.getClipChildren());
                assertFalse("TV card must not clip padding: " + id, card.getClipToPadding());
            }
        }
    }

    // AUTO-05: Phone single-line sidebar labels and visible back button
    @Test @Config(qualifiers = "sw320dp-w640dp-h320dp-land-mdpi")
    public void phoneSidebarPreventsWrappingAndShowsVisibleBackButton() {
        try (ActivityController<MainActivity> life = Robolectric.buildActivity(MainActivity.class).setup()) {
            AlertDialog settings = openSettings(life.get());
            TextView playbackTitle = settings.findViewById(R.id.tv_tab_playback_title);
            TextView licensesLabel = settings.findViewById(R.id.tv_licenses_label);
            assertEquals("画面与播放", playbackTitle.getText().toString());
            assertEquals(1, playbackTitle.getMaxLines());
            assertEquals("关于与开源许可", licensesLabel.getText().toString());
            assertEquals(1, licensesLabel.getMaxLines());
            View back = settings.findViewById(R.id.btn_phone_settings_back);
            assertEquals(View.VISIBLE, back.getVisibility());
        }
    }

    // AUTO-06 & AUTO-07 & AUTO-08: Auto-start isolation, quiet dock bar lifecycle & discard + diff card
    @Test @Config(qualifiers = "sw600dp-w1120dp-h787dp-land-mdpi")
    public void padHidesAutoStartAndFloatingDockBarTracksAndDiscardsMultiItemDrafts() {
        try (ActivityController<MainActivity> life = Robolectric.buildActivity(MainActivity.class).setup()) {
            AlertDialog settings = openSettings(life.get());
            assertEquals(View.GONE, settings.findViewById(R.id.group_tv_autostart).getVisibility());
            View dock = settings.findViewById(R.id.settings_dock_bar);
            View status = settings.findViewById(R.id.tv_phone_settings_status);
            assertEquals(View.GONE, dock.getVisibility());
            assertEquals(View.GONE, status.getVisibility());

            ((RadioGroup) settings.findViewById(R.id.rg_stream_mode)).check(R.id.rb_stream_direct_rtp);
            ((CompoundButton) settings.findViewById(R.id.cb_settings_mediacodec)).toggle();
            ((CompoundButton) settings.findViewById(R.id.cb_settings_all_channels)).toggle();

            assertEquals(View.VISIBLE, dock.getVisibility());
            assertEquals(View.VISIBLE, status.getVisibility());
            assertTrue(((TextView) settings.findViewById(R.id.tv_dock_summary)).getText().toString().contains("3"));
            assertEquals(View.VISIBLE, settings.findViewById(R.id.dot_tab_network).getVisibility());
            assertEquals(View.VISIBLE, settings.findViewById(R.id.dot_tab_playback).getVisibility());
            assertEquals(View.VISIBLE, settings.findViewById(R.id.dot_tab_channels).getVisibility());

            settings.findViewById(R.id.btn_dock_diff).performClick();
            assertEquals(View.VISIBLE, settings.findViewById(R.id.settings_diff_card).getVisibility());
            assertEquals(5, ((ViewGroup) settings.findViewById(R.id.settings_diff_list)).getChildCount()); // 3 rows + 2 separators

            settings.findViewById(R.id.btn_dock_discard).performClick();
            assertEquals(View.GONE, dock.getVisibility());
            assertEquals(View.GONE, status.getVisibility());
            assertEquals(View.GONE, settings.findViewById(R.id.settings_diff_card).getVisibility());
            assertFalse(settings.findViewById(R.id.btn_settings_save).isEnabled());
        }
    }

    // AUTO-09: Conditional proxy address box and invalid format save guard
    @Test @Config(qualifiers = "sw600dp-w1120dp-h787dp-land-mdpi")
    public void proxyAddressExpandsConditionallyAndBlocksInvalidFormatSave() {
        try (ActivityController<MainActivity> life = Robolectric.buildActivity(MainActivity.class).setup()) {
            AlertDialog settings = openSettings(life.get());
            RadioGroup stream = settings.findViewById(R.id.rg_stream_mode);
            View proxyBox = settings.findViewById(R.id.proxy_address_group);
            EditText udpxy = settings.findViewById(R.id.et_settings_udpxy);

            // Default stream mode is LOCAL_PROXY -> proxy address box stays collapsed until UDPXY is chosen
            assertEquals(View.GONE, proxyBox.getVisibility());
            stream.check(R.id.rb_stream_udpxy);
            assertEquals(View.VISIBLE, proxyBox.getVisibility());
            stream.check(R.id.rb_stream_local_proxy);
            assertEquals(View.GONE, proxyBox.getVisibility());
            stream.check(R.id.rb_stream_udpxy);
            assertEquals(View.VISIBLE, proxyBox.getVisibility());

            udpxy.setText("bad-address");
            settings.findViewById(R.id.btn_settings_save).performClick();
            assertTrue("Invalid udpxy must block dialog dismissal", settings.isShowing());
            assertEquals("192.168.2.1:8012", new IptvSettings(life.get()).getUdpxyAddress());

            settings.findViewById(R.id.btn_fill_udpxy_example).performClick();
            assertEquals(SettingsDraft.EXAMPLE_UDPXY, udpxy.getText().toString());
        }
    }

    // AUTO-10 & AUTO-11: Visible decoder hint, preference preservation, and safe advanced collapse focus return
    @Test @Config(qualifiers = "sw360dp-w640dp-h360dp-land-television-mdpi")
    public void decoderHintStaysVisibleAndCollapsingAdvancedReturnsFocusSafely() {
        try (ActivityController<MainActivity> life = Robolectric.buildActivity(MainActivity.class).setup()) {
            AlertDialog settings = openSettings(life.get());
            settings.findViewById(R.id.settings_tab_playback).performClick();
            SwitchCompat h264 = settings.findViewById(R.id.cb_settings_mediacodec);
            boolean originalH264 = h264.isChecked();

            ((RadioGroup) settings.findViewById(R.id.rg_player_core)).check(R.id.rb_core_android);
            assertFalse(h264.isEnabled());
            assertEquals(originalH264, h264.isChecked());
            assertEquals(View.VISIBLE, settings.findViewById(R.id.tv_decoder_options_hint).getVisibility());

            ((RadioGroup) settings.findViewById(R.id.rg_player_core)).check(R.id.rb_core_ijk);
            assertTrue(h264.isEnabled());
            assertEquals(originalH264, h264.isChecked());

            View toggle = settings.findViewById(R.id.row_playback_advanced);
            View section = settings.findViewById(R.id.playback_advanced_section);
            toggle.performClick();
            assertEquals(View.VISIBLE, section.getVisibility());
            View openSlRow = settings.findViewById(R.id.row_opensles);
            assertEquals(R.id.settings_tab_playback, openSlRow.getNextFocusLeftId());
            openSlRow.requestFocus();
            assertTrue(openSlRow.hasFocus());
            toggle.performClick();
            assertEquals(View.GONE, section.getVisibility());
            assertTrue("Focus must safely return to trigger row on collapse", toggle.hasFocus());
        }
    }

    // AUTO-12 & AUTO-13: TV EditText cursor protection & single-layer Source Picker province switching
    @Test @Config(qualifiers = "sw360dp-w640dp-h360dp-land-television-mdpi")
    public void tvProtectsUdpxyCursorAndSupportsSingleLayerProvinceSwitching() {
        try (ActivityController<MainActivity> life = Robolectric.buildActivity(MainActivity.class).setup()) {
            AlertDialog settings = openSettings(life.get());
            EditText udpxy = settings.findViewById(R.id.et_settings_udpxy);
            udpxy.requestFocus();
            // Enter edit mode via OK
            udpxy.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER));
            // Left arrow while editing must NOT jump away to sidebar
            udpxy.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT));
            assertTrue("DPAD_LEFT inside editing must remain in EditText", udpxy.hasFocus());
            // Exit edit mode via OK, then Left returns to network tab
            udpxy.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER));
            udpxy.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT));
            assertTrue(settings.findViewById(R.id.settings_tab_network).hasFocus());

            // Single-layer source picker with horizontal province pills and TV right-key province switch
            settings.findViewById(R.id.row_network_source).performClick();
            AlertDialog sheet = (AlertDialog) ShadowDialog.getLatestDialog();
            assertEquals(View.VISIBLE, sheet.findViewById(R.id.settings_region_scroll).getVisibility());
            ViewGroup regionBar = sheet.findViewById(R.id.settings_region_bar);
            assertTrue(regionBar.getChildCount() > 5);
            assertTrue(regionBar.getChildAt(0).isSelected());
            sheet.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT));
            assertFalse(regionBar.getChildAt(0).isSelected());
            assertTrue(regionBar.getChildAt(1).isSelected());
        }
    }

    // AUTO-14: Reduced-motion disables focus zoom completely (zero 1.04x residual scale)
    @Test @Config(sdk = 33, qualifiers = "sw360dp-w640dp-h360dp-land-television-mdpi")
    public void reducedMotionKeepsZeroScaleZoomOnTvFocus() {
        android.content.Context ctx = ApplicationProvider.getApplicationContext();
        float previous = org.robolectric.util.ReflectionHelpers.callStaticMethod(
                android.animation.ValueAnimator.class, "getDurationScale");
        try {
            org.robolectric.util.ReflectionHelpers.callStaticMethod(
                    android.animation.ValueAnimator.class, "setDurationScale",
                    org.robolectric.util.ReflectionHelpers.ClassParameter.from(float.class, 0f));
            assertFalse(SettingsFocusAnimator.animatorsEnabled(ctx));
            View dummy = new View(ctx);
            SettingsFocusAnimator.applyFocusLift(dummy, true, true, SettingsFocusAnimator.TV_ROW_SCALE);
            assertEquals(1f, dummy.getScaleX(), 0.0001f);
            assertEquals(1f, dummy.getScaleY(), 0.0001f);

            GlassMotion.focus(dummy, true, true);
            assertEquals(1f, dummy.getScaleX(), 0.0001f);
            assertEquals(1f, dummy.getScaleY(), 0.0001f);
        } finally {
            org.robolectric.util.ReflectionHelpers.callStaticMethod(
                    android.animation.ValueAnimator.class, "setDurationScale",
                    org.robolectric.util.ReflectionHelpers.ClassParameter.from(float.class, previous));
        }
    }

    // Pad split-screen drill-down preserves draft and exposes dock bar on category list
    @Test @Config(qualifiers = "sw600dp-w448dp-h720dp-port-mdpi")
    public void padSplitScreenDrillsDownAndKeepsDockBarReachableOnList() {
        try (ActivityController<MainActivity> life = Robolectric.buildActivity(MainActivity.class).setup()) {
            assertTrue(DeviceUi.isSplitCompact(life.get()));
            AlertDialog settings = openSettings(life.get());
            assertEquals(View.VISIBLE, settings.findViewById(R.id.settings_sidebar_container).getVisibility());
            assertEquals(View.GONE, settings.findViewById(R.id.settings_content).getVisibility());

            settings.findViewById(R.id.settings_tab_playback).performClick();
            assertEquals(View.GONE, settings.findViewById(R.id.settings_sidebar_container).getVisibility());
            assertEquals(View.VISIBLE, settings.findViewById(R.id.settings_content).getVisibility());
            assertEquals(View.VISIBLE, settings.findViewById(R.id.btn_split_back).getVisibility());

            ((CompoundButton) settings.findViewById(R.id.cb_settings_mediacodec)).toggle();
            settings.findViewById(R.id.btn_split_back).performClick();
            assertEquals(View.VISIBLE, settings.findViewById(R.id.settings_sidebar_container).getVisibility());
            assertEquals(View.VISIBLE, settings.findViewById(R.id.settings_dock_bar).getVisibility());
        }
    }

    // Phone edge-to-edge camera cutout avoidance (normal landscape, reverse landscape, and IME)
    @Test @Config(qualifiers = "sw360dp-w792dp-h360dp-land-mdpi")
    public void phoneSettingsExtendsEdgeToEdgeBehindCameraCutoutAndPreservesSidebarWidth() {
        try (ActivityController<MainActivity> life = Robolectric.buildActivity(MainActivity.class).setup()) {
            AlertDialog settings = openSettings(life.get());
            View root = settings.findViewById(R.id.settings_shell_root);
            View header = settings.findViewById(R.id.settings_header);
            View sidebar = settings.findViewById(R.id.settings_sidebar_container);
            View contentArea = settings.findViewById(R.id.settings_content);
            View diffCard = settings.findViewById(R.id.settings_diff_card);

            // 1. Normal landscape: left camera cutout (40px)
            WindowInsetsCompat leftCutout = new WindowInsetsCompat.Builder()
                    .setDisplayCutout(new DisplayCutoutCompat(
                            new Rect(40, 0, 0, 0),
                            Collections.singletonList(new Rect(0, 140, 40, 220))))
                    .setInsets(WindowInsetsCompat.Type.displayCutout(), Insets.of(40, 0, 0, 0))
                    .build();
            ViewCompat.dispatchApplyWindowInsets(root, leftCutout);

            assertEquals("Root must stay flush left so header & sidebar fill behind cutout", 0, root.getPaddingLeft());
            assertEquals("Root must stay flush right", 0, root.getPaddingRight());
            assertEquals("Sidebar expands by cutout width to preserve 160dp inner width",
                    200, sidebar.getLayoutParams().width);
            assertEquals("Sidebar tabs shift past left cutout", 50, sidebar.getPaddingLeft());
            assertEquals("Header back button aligns vertically with sidebar tabs past cutout", 50, header.getPaddingLeft());
            assertEquals("Header right padding unchanged without right cutout", 16, header.getPaddingRight());
            assertEquals("Content right padding unchanged without right cutout", 0, contentArea.getPaddingRight());

            // 2. Reverse landscape: right camera cutout (40px) + IME (160px)
            WindowInsetsCompat rightCutoutAndIme = new WindowInsetsCompat.Builder()
                    .setDisplayCutout(new DisplayCutoutCompat(
                            new Rect(0, 0, 40, 0),
                            Collections.singletonList(new Rect(752, 140, 792, 220))))
                    .setInsets(WindowInsetsCompat.Type.displayCutout(), Insets.of(0, 0, 40, 0))
                    .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, 160))
                    .build();
            ViewCompat.dispatchApplyWindowInsets(root, rightCutoutAndIme);

            assertEquals(0, root.getPaddingLeft());
            assertEquals(0, root.getPaddingRight());
            assertEquals("Root shrinks above soft keyboard", 160, root.getPaddingBottom());
            assertEquals("Sidebar resets to base 160dp width when camera is on the right", 160, sidebar.getLayoutParams().width);
            assertEquals(10, sidebar.getPaddingLeft());
            assertEquals(16, header.getPaddingLeft());
            assertEquals("Header save button shifts clear of right cutout", 56, header.getPaddingRight());
            assertEquals("Content area avoids right cutout", 40, contentArea.getPaddingRight());
            ViewGroup.MarginLayoutParams diffLp = (ViewGroup.MarginLayoutParams) diffCard.getLayoutParams();
            assertEquals("Floating diff popover clears right cutout", 56, diffLp.rightMargin);
        }
    }
}
