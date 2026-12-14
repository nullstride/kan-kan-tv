package com.kankan.iptv.ui;

import android.content.res.ColorStateList;
import android.os.Build;
import android.text.Editable;
import android.text.TextWatcher;
import android.transition.TransitionManager;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.SwitchCompat;
import androidx.core.content.ContextCompat;
import androidx.core.widget.ImageViewCompat;
import com.kankan.iptv.R;
import com.kankan.iptv.config.IptvSettings;
import com.kankan.iptv.player.IjkVideoView;
import java.util.Arrays;
import java.util.List;

/**
 * High-fidelity Apple Liquid Glass settings UI binder covering TV, Pad wide, Pad split, and Phone landscape.
 * Mirrors docs/settings-acceptance/baseline/settings-liquid-glass-20261214.html without adding per-row PixelCopy.
 */
final class SettingsDialogBinder {
    interface Callbacks {
        void onDraftMutated();
        void onRequestSave();
        void onRequestClose();
        void onOpenSourcePicker();
        void onDiscardAll();
    }

    private final MainActivity activity;
    private final View root;
    private final IptvSettings settings;
    private final SourceSettingsController sourceDraft;
    private final boolean isTv;
    private final boolean isPhone;
    private final boolean isSplitCompact;
    private final Callbacks callbacks;

    private final View[] tabViews;
    private final ImageView[] tabIcons;
    private final View[] tabDots;
    private final View[] panels;
    private final View navPill;
    private final View dockBar;
    private final View diffCard;
    private final LinearLayout diffList;
    private final TextView diffTitle;
    private final TextView headerStatus;
    private final TextView legendLeft;
    private final TextView legendRight;
    private final Button saveButton;

    private int activeTab = 0;
    private int prevTab = 0;
    private boolean splitInDetail = false;
    private boolean advOpen = false;
    private boolean diffOpen = false;
    private boolean udpxyEditing = false;
    private String focusZone = "main";

    SettingsDialogBinder(
            MainActivity activity,
            View root,
            IptvSettings settings,
            SourceSettingsController sourceDraft,
            Callbacks callbacks) {
        this.activity = activity;
        this.root = root;
        this.settings = settings;
        this.sourceDraft = sourceDraft;
        this.isTv = DeviceUi.isTelevision(activity);
        this.isPhone = DeviceUi.isPhone(activity);
        this.isSplitCompact = DeviceUi.isSplitCompact(activity);
        this.callbacks = callbacks;

        tabViews = new View[]{
                root.findViewById(R.id.settings_tab_network),
                root.findViewById(R.id.settings_tab_playback),
                root.findViewById(R.id.settings_tab_channels)
        };
        tabIcons = new ImageView[]{
                root.findViewById(R.id.ic_tab_network),
                root.findViewById(R.id.ic_tab_playback),
                root.findViewById(R.id.ic_tab_channels)
        };
        tabDots = new View[]{
                root.findViewById(R.id.dot_tab_network),
                root.findViewById(R.id.dot_tab_playback),
                root.findViewById(R.id.dot_tab_channels)
        };
        panels = new View[]{
                root.findViewById(R.id.settings_panel_network),
                root.findViewById(R.id.settings_panel_playback),
                root.findViewById(R.id.settings_panel_channels)
        };
        navPill = root.findViewById(R.id.settings_nav_pill);
        dockBar = root.findViewById(R.id.settings_dock_bar);
        diffCard = root.findViewById(R.id.settings_diff_card);
        diffList = root.findViewById(R.id.settings_diff_list);
        diffTitle = root.findViewById(R.id.tv_diff_title);
        headerStatus = root.findViewById(R.id.tv_phone_settings_status);
        legendLeft = root.findViewById(R.id.tv_legend_left);
        legendRight = root.findViewById(R.id.tv_legend_right);
        saveButton = root.findViewById(R.id.btn_settings_save);
    }

    void bind(
            RadioGroup rgStreamMode,
            EditText etUdpxy,
            RadioGroup rgPlayerCore,
            SwitchCompat cbMediaCodec,
            SwitchCompat cbHevc,
            SwitchCompat cbOpenSlEs,
            SwitchCompat cbTextureView,
            SwitchCompat cbAllChannels,
            SwitchCompat cbAutoStart) {
        // 1. Install Liquid Glass luminous silver switches everywhere (zero neon green switches)
        for (SwitchCompat sw : new SwitchCompat[]{cbMediaCodec, cbHevc, cbOpenSlEs, cbTextureView, cbAllChannels, cbAutoStart}) {
            if (sw != null) LiquidGlassSwitchDrawables.install(sw, isTv);
        }

        // 2. Platform-specific visibility & copy
        View tvAutoStartGroup = root.findViewById(R.id.group_tv_autostart);
        if (tvAutoStartGroup != null) {
            tvAutoStartGroup.setVisibility(isTv ? View.VISIBLE : View.GONE);
        }
        View tvLegend = root.findViewById(R.id.settings_tv_legend);
        if (tvLegend != null) {
            tvLegend.setVisibility(isTv ? View.VISIBLE : View.GONE);
        }
        View cancelBtn = root.findViewById(R.id.btn_settings_cancel);
        if (cancelBtn != null && isTv) {
            cancelBtn.setVisibility(View.GONE);
        }
        TextView m3uDesc = root.findViewById(R.id.tv_m3u_desc);
        if (m3uDesc != null) {
            m3uDesc.setText(isTv
                    ? "优先扫描 U 盘与本机 M3U 文件，免去遥控器输入"
                    : "选择本地文件或粘贴文本，格式校验通过后暂存");
        }

        // 3. Configure dock bar margins for TV (above legend), Pad wide (aligned to content), or Pad split (full width)
        configureDockBarLayout();
        configureReadingColumnMaxWidth();
        if (isSplitCompact) setupPadSplitMode();

        // 4. Whole-row switch toggles + TV Liquid Glass focus & adjacent hairline hiding
        bindSwitchRow(R.id.row_h264, cbMediaCodec, R.id.hairline_pb_1, R.id.hairline_pb_2, R.id.settings_tab_playback);
        bindSwitchRow(R.id.row_hevc, cbHevc, R.id.hairline_pb_2, 0, R.id.settings_tab_playback);
        bindSwitchRow(R.id.row_opensles, cbOpenSlEs, R.id.hairline_pb_adv_2, 0, R.id.settings_tab_playback);
        bindSwitchRow(R.id.row_auto_start, cbAutoStart, 0, 0, R.id.settings_tab_playback);
        bindSwitchRow(R.id.row_all_channels, cbAllChannels, R.id.hairline_ch_1, 0, R.id.settings_tab_channels);

        // Network rows
        bindActionRow(R.id.row_network_source, 0, R.id.hairline_net_1, R.id.settings_tab_network,
                v -> callbacks.onOpenSourcePicker());
        bindActionRow(R.id.btn_settings_stream_mode, R.id.hairline_net_1, R.id.hairline_net_2, R.id.settings_tab_network,
                v -> showAccessModeSheet(rgStreamMode));

        // Playback rows
        bindActionRow(R.id.btn_settings_player_core, 0, R.id.hairline_pb_1, R.id.settings_tab_playback,
                v -> showPlayerCoreSheet(rgPlayerCore));
        bindActionRow(R.id.row_playback_advanced, 0, R.id.hairline_pb_adv_1, R.id.settings_tab_playback,
                v -> togglePlaybackAdvanced(cbOpenSlEs));
        bindActionRow(R.id.row_render_view, R.id.hairline_pb_adv_1, R.id.hairline_pb_adv_2, R.id.settings_tab_playback,
                v -> showRenderSheet(cbTextureView));

        // Channels rows (click listeners already wired by MainActivity/SourceSettingsController; only wire focus & left nav)
        bindFocusOnlyRow(R.id.btn_settings_source, 0, R.id.hairline_ch_1, R.id.settings_tab_channels);
        bindFocusOnlyRow(R.id.btn_settings_import_m3u, 0, R.id.hairline_ch_2, R.id.settings_tab_channels);
        bindFocusOnlyRow(R.id.btn_settings_shared_sources, R.id.hairline_ch_2, R.id.hairline_ch_3, R.id.settings_tab_channels);
        bindFocusOnlyRow(R.id.btn_settings_share, R.id.hairline_ch_3, R.id.hairline_ch_4, R.id.settings_tab_channels);
        bindFocusOnlyRow(R.id.btn_settings_export, R.id.hairline_ch_4, R.id.hairline_ch_5, R.id.settings_tab_channels);
        bindFocusOnlyRow(R.id.btn_settings_scan, R.id.hairline_ch_5, 0, R.id.settings_tab_channels);

        // Buttons TV focus lift
        bindButtonFocus(root.findViewById(R.id.btn_check_network_sources), R.id.settings_tab_network);
        bindButtonFocus(root.findViewById(R.id.btn_dock_discard), 0);
        bindButtonFocus(saveButton, 0);

        // 5. Sidebar focus, anti-double-border pill hiding, and TV D-pad navigation
        bindSidebarNavigation();

        // 6. UDPXY inline input: cursor-safe TV D-pad handling + live validation + fill example
        bindUdpxyInput(etUdpxy, rgStreamMode);

        // 7. Diff card & Dock bar actions
        View.OnClickListener toggleDiff = v -> {
            diffOpen = !diffOpen;
            if (diffCard != null) diffCard.setVisibility(diffOpen ? View.VISIBLE : View.GONE);
        };
        if (headerStatus != null) headerStatus.setOnClickListener(toggleDiff);
        View dockDiff = root.findViewById(R.id.btn_dock_diff);
        if (dockDiff != null) dockDiff.setOnClickListener(toggleDiff);
        View diffClose = root.findViewById(R.id.btn_diff_close);
        if (diffClose != null) {
            diffClose.setOnClickListener(v -> {
                diffOpen = false;
                if (diffCard != null) diffCard.setVisibility(View.GONE);
            });
        }
        View dockDiscard = root.findViewById(R.id.btn_dock_discard);
        if (dockDiscard != null) {
            dockDiscard.setOnClickListener(v -> {
                diffOpen = false;
                if (diffCard != null) diffCard.setVisibility(View.GONE);
                callbacks.onDiscardAll();
            });
        }

        // Sync initial states
        syncNetworkUi(rgStreamMode, etUdpxy, false);
        syncPlaybackUi(rgPlayerCore, cbMediaCodec, cbHevc, cbOpenSlEs, cbTextureView);
    }

    private void configureDockBarLayout() {
        if (dockBar == null || !(dockBar.getLayoutParams() instanceof FrameLayout.LayoutParams)) return;
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) dockBar.getLayoutParams();
        if (isSplitCompact) {
            lp.setMarginStart(AdaptiveViews.dp(activity, 14));
            lp.setMarginEnd(AdaptiveViews.dp(activity, 14));
            lp.bottomMargin = AdaptiveViews.dp(activity, 14);
        } else if (isTv) {
            lp.setMarginStart(AdaptiveViews.dp(activity, 256));
            lp.setMarginEnd(AdaptiveViews.dp(activity, 28));
            lp.bottomMargin = AdaptiveViews.dp(activity, 56);
        } else {
            lp.setMarginStart(AdaptiveViews.dp(activity, 232));
            lp.setMarginEnd(AdaptiveViews.dp(activity, 24));
            lp.bottomMargin = AdaptiveViews.dp(activity, 18);
        }
        dockBar.setLayoutParams(lp);
    }

    private void configureReadingColumnMaxWidth() {
        if (isPhone || isSplitCompact) return;
        int maxW = activity.getResources().getDimensionPixelSize(R.dimen.settings_content_max_width);
        int[] cols = {R.id.col_network, R.id.col_playback, R.id.col_channels};
        for (int id : cols) {
            View col = root.findViewById(id);
            if (col == null) continue;
            col.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
                ViewGroup.LayoutParams lp = v.getLayoutParams();
                if (v.getWidth() > maxW && lp != null && lp.width != maxW) {
                    lp.width = maxW;
                    v.setLayoutParams(lp);
                }
            });
        }
    }

    private void setupPadSplitMode() {
        if (navPill != null) navPill.setVisibility(View.GONE);
        View divider = root.findViewById(R.id.settings_category_divider);
        if (divider != null) divider.setVisibility(View.GONE);
        int[] subs = {R.id.tv_tab_network_sub, R.id.tv_tab_playback_sub, R.id.tv_tab_channels_sub};
        int[] chevs = {R.id.chev_tab_network, R.id.chev_tab_playback, R.id.chev_tab_channels};
        for (int i = 0; i < tabViews.length; i++) {
            View tab = tabViews[i];
            if (tab != null) {
                tab.setBackgroundResource(R.drawable.bg_settings_split_category);
                ViewGroup.LayoutParams lp = tab.getLayoutParams();
                if (lp != null) {
                    lp.height = AdaptiveViews.dp(activity, 68);
                    tab.setLayoutParams(lp);
                }
            }
            View sub = root.findViewById(subs[i]);
            if (sub != null) sub.setVisibility(View.VISIBLE);
            View chev = root.findViewById(chevs[i]);
            if (chev != null) chev.setVisibility(View.VISIBLE);
        }
        View splitBack = root.findViewById(R.id.btn_split_back);
        if (splitBack != null) {
            splitBack.setOnClickListener(v -> applySplitView(false));
        }
        applySplitView(false);
    }

    private void applySplitView(boolean detail) {
        if (!isSplitCompact) return;
        splitInDetail = detail;
        View sidebar = root.findViewById(R.id.settings_sidebar_container);
        View content = root.findViewById(R.id.settings_content);
        View splitBack = root.findViewById(R.id.btn_split_back);
        View brand = root.findViewById(R.id.tv_settings_brand);
        TextView title = root.findViewById(R.id.tv_settings_title);
        if (sidebar != null) {
            sidebar.setVisibility(detail ? View.GONE : View.VISIBLE);
            ViewGroup.LayoutParams lp = sidebar.getLayoutParams();
            if (lp != null) {
                lp.width = ViewGroup.LayoutParams.MATCH_PARENT;
                sidebar.setLayoutParams(lp);
            }
        }
        if (content != null) content.setVisibility(detail ? View.VISIBLE : View.GONE);
        if (splitBack != null) splitBack.setVisibility(detail ? View.VISIBLE : View.GONE);
        if (brand != null) brand.setVisibility(detail ? View.GONE : View.VISIBLE);
        if (title != null) {
            String[] names = {"网络连接", "画面与播放", "频道管理"};
            title.setText(detail ? names[activeTab] : "设置");
        }
    }

    boolean handleSplitBackIfNeeded() {
        if (isSplitCompact && splitInDetail) {
            applySplitView(false);
            return true;
        }
        return false;
    }

    private void bindSidebarNavigation() {
        View licenses = root.findViewById(R.id.btn_settings_licenses);
        int[] firstControls = {R.id.btn_check_network_sources, R.id.btn_settings_player_core, R.id.btn_settings_source};
        for (int i = 0; i < tabViews.length; i++) {
            final int index = i;
            View tab = tabViews[i];
            if (tab == null) continue;
            tab.setOnClickListener(v -> {
                selectTab(index, true);
                if (isSplitCompact) applySplitView(true);
                if (!tab.isInTouchMode()) tab.requestFocus();
            });
            tab.setOnFocusChangeListener((v, hasFocus) -> {
                SettingsFocusAnimator.applyFocusLift(v, hasFocus, isTv, SettingsFocusAnimator.TV_ROW_SCALE);
                if (hasFocus) {
                    focusZone = "nav";
                    updateLegend();
                }
                updateNavVisualStates();
            });
            tab.setOnKeyListener((v, keyCode, event) -> {
                if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
                if (keyCode == KeyEvent.KEYCODE_DPAD_UP && index > 0) {
                    activity.requestFocusCompat(tabViews[index - 1]);
                    return true;
                }
                if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                    if (index + 1 < tabViews.length) {
                        activity.requestFocusCompat(tabViews[index + 1]);
                        return true;
                    } else if (licenses != null && licenses.getVisibility() == View.VISIBLE) {
                        activity.requestFocusCompat(licenses);
                        return true;
                    }
                }
                if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    selectTab(index, true);
                    View target = root.findViewById(firstControls[index]);
                    if (target != null) activity.requestFocusCompat(target);
                    return true;
                }
                return false;
            });
        }
        if (licenses != null) {
            licenses.setOnFocusChangeListener((v, hasFocus) -> {
                SettingsFocusAnimator.applyFocusLift(v, hasFocus, isTv, SettingsFocusAnimator.TV_ROW_SCALE);
                TextView lbl = root.findViewById(R.id.tv_licenses_label);
                if (lbl != null) {
                    lbl.setTextColor(ContextCompat.getColor(activity,
                            hasFocus ? R.color.settings_label : R.color.settings_tertiary_label));
                }
                if (hasFocus) {
                    focusZone = "nav";
                    updateLegend();
                }
                updateNavVisualStates();
            });
            licenses.setOnKeyListener((v, keyCode, event) -> {
                if (event.getAction() == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                    activity.requestFocusCompat(tabViews[tabViews.length - 1]);
                    return true;
                }
                return false;
            });
        }
    }

    void selectTab(int index, boolean animate) {
        if (index < 0 || index >= panels.length) return;
        boolean changed = index != activeTab;
        prevTab = activeTab;
        activeTab = index;
        diffOpen = false;
        if (diffCard != null) diffCard.setVisibility(View.GONE);

        for (int i = 0; i < panels.length; i++) {
            if (tabViews[i] != null) tabViews[i].setSelected(i == index);
            if (panels[i] != null) {
                boolean show = i == index;
                panels[i].setVisibility(show ? View.VISIBLE : View.GONE);
                if (show && changed && animate && SettingsFocusAnimator.animatorsEnabled(activity)) {
                    float dy = AdaptiveViews.dp(activity, index >= prevTab ? 8 : -8);
                    panels[i].animate().cancel();
                    panels[i].setAlpha(0f);
                    panels[i].setTranslationY(dy);
                    panels[i].animate().alpha(1f).translationY(0f).setDuration(190L)
                            .setInterpolator(SettingsFocusAnimator.fluidInterpolator()).start();
                } else if (show) {
                    panels[i].setAlpha(1f);
                    panels[i].setTranslationY(0f);
                }
            }
        }
        updateNavVisualStates();
        moveNavPill(animate && changed);
    }

    private void moveNavPill(boolean animate) {
        if (navPill == null || isSplitCompact) return;
        View target = tabViews[activeTab];
        if (target == null) return;
        Runnable apply = () -> {
            float y = target.getTop();
            int h = target.getHeight();
            if (h > 0 && navPill.getLayoutParams() != null && navPill.getLayoutParams().height != h) {
                ViewGroup.LayoutParams lp = navPill.getLayoutParams();
                lp.height = h;
                navPill.setLayoutParams(lp);
            }
            if (animate && SettingsFocusAnimator.animatorsEnabled(activity)) {
                navPill.animate().translationY(y).setDuration(240L)
                        .setInterpolator(SettingsFocusAnimator.fluidInterpolator()).start();
            } else {
                navPill.animate().cancel();
                navPill.setTranslationY(y);
            }
        };
        if (target.getHeight() > 0) apply.run();
        else target.post(apply);
    }

    /** Prevents double-border ghosting on TV when Liquid Glass focus is on the active tab, and syncs icon tints. */
    private void updateNavVisualStates() {
        boolean tvFocusedOnActiveTab = isTv && tabViews[activeTab] != null && tabViews[activeTab].hasFocus();
        if (navPill != null && !isSplitCompact) {
            navPill.animate().cancel();
            navPill.setAlpha(tvFocusedOnActiveTab ? 0f : 1f);
        }
        for (int i = 0; i < tabIcons.length; i++) {
            if (tabIcons[i] == null || tabViews[i] == null) continue;
            boolean active = i == activeTab;
            boolean focused = isTv && tabViews[i].hasFocus();
            int color = focused
                    ? (active ? 0xFF9AC7FF : 0xFFFFFFFF)
                    : (active ? ContextCompat.getColor(activity, R.color.settings_link)
                    : ContextCompat.getColor(activity, R.color.settings_secondary_label));
            ImageViewCompat.setImageTintList(tabIcons[i], ColorStateList.valueOf(color));
        }
    }

    private void bindSwitchRow(int rowId, @Nullable SwitchCompat sw, int aboveHairlineId, int belowHairlineId, int leftTabId) {
        View row = root.findViewById(rowId);
        if (row == null) return;
        if (row instanceof ViewGroup) ((ViewGroup) row).setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        row.setNextFocusLeftId(leftTabId);
        row.setOnClickListener(v -> {
            if (sw != null && sw.isEnabled()) sw.toggle();
        });
        View above = aboveHairlineId != 0 ? root.findViewById(aboveHairlineId) : null;
        View below = belowHairlineId != 0 ? root.findViewById(belowHairlineId) : null;
        row.setOnFocusChangeListener((v, hasFocus) -> {
            SettingsFocusAnimator.applyFocusLift(v, hasFocus, isTv, SettingsFocusAnimator.TV_ROW_SCALE);
            if (isTv) {
                SettingsFocusAnimator.toggleAdjacentHairlines(above, below, hasFocus);
                LiquidGlassSwitchDrawables.setRowFocused(sw, hasFocus);
                if (hasFocus) {
                    focusZone = "main";
                    updateLegend();
                }
            }
        });
    }

    private void bindActionRow(int rowId, int aboveHairlineId, int belowHairlineId, int leftTabId, View.OnClickListener click) {
        View row = root.findViewById(rowId);
        if (row == null) return;
        row.setOnClickListener(click);
        bindFocusOnlyRow(rowId, aboveHairlineId, belowHairlineId, leftTabId);
    }

    private void bindFocusOnlyRow(int rowId, int aboveHairlineId, int belowHairlineId, int leftTabId) {
        View row = root.findViewById(rowId);
        if (row == null) return;
        if (row instanceof ViewGroup) ((ViewGroup) row).setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        if (leftTabId != 0) row.setNextFocusLeftId(leftTabId);
        View above = aboveHairlineId != 0 ? root.findViewById(aboveHairlineId) : null;
        View below = belowHairlineId != 0 ? root.findViewById(belowHairlineId) : null;
        row.setOnFocusChangeListener((v, hasFocus) -> {
            SettingsFocusAnimator.applyFocusLift(v, hasFocus, isTv, SettingsFocusAnimator.TV_ROW_SCALE);
            if (isTv) {
                SettingsFocusAnimator.toggleAdjacentHairlines(above, below, hasFocus);
                if (hasFocus) {
                    focusZone = "main";
                    updateLegend();
                }
            }
        });
    }

    private void bindButtonFocus(@Nullable View button, int leftTabId) {
        if (button == null) return;
        if (leftTabId != 0) button.setNextFocusLeftId(leftTabId);
        button.setOnFocusChangeListener((v, hasFocus) -> {
            SettingsFocusAnimator.applyFocusLift(v, hasFocus, isTv, SettingsFocusAnimator.TV_BUTTON_SCALE);
            if (isTv && hasFocus) {
                focusZone = "main";
                updateLegend();
            }
        });
    }

    private void bindUdpxyInput(EditText etUdpxy, RadioGroup rgStreamMode) {
        View fillBtn = root.findViewById(R.id.btn_fill_udpxy_example);
        if (fillBtn != null) {
            fillBtn.setOnClickListener(v -> {
                etUdpxy.setText(SettingsDraft.EXAMPLE_UDPXY);
                etUdpxy.setSelection(etUdpxy.getText().length());
                Toast.makeText(activity, "已填入示例转发地址", Toast.LENGTH_SHORT).show();
            });
        }
        // Cursor-safe TV D-pad handling: NEVER steal Left/Right while editing inside et_settings_udpxy!
        etUdpxy.setNextFocusLeftId(View.NO_ID);
        etUdpxy.setOnFocusChangeListener((v, hasFocus) -> {
            if (!hasFocus) {
                udpxyEditing = false;
            } else if (!isTv) {
                udpxyEditing = true;
            }
            updateLegend();
        });
        etUdpxy.setOnClickListener(v -> {
            udpxyEditing = true;
            updateLegend();
        });
        etUdpxy.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                udpxyEditing = false;
                updateLegend();
            }
            return false;
        });
        etUdpxy.setOnKeyListener((v, keyCode, event) -> {
            if (!isTv || event.getAction() != KeyEvent.ACTION_DOWN) return false;
            if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) {
                udpxyEditing = !udpxyEditing;
                if (udpxyEditing && etUdpxy.getText() != null) {
                    etUdpxy.setSelection(etUdpxy.getText().length());
                }
                updateLegend();
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_BACK && udpxyEditing) {
                udpxyEditing = false;
                updateLegend();
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                if (udpxyEditing) {
                    // Let EditText move cursor freely inside the address!
                    return false;
                }
                activity.requestFocusCompat(root.findViewById(R.id.settings_tab_network));
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT && udpxyEditing) {
                return false;
            }
            return false;
        });
        etUdpxy.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                syncUdpxyValidation(rgStreamMode, etUdpxy);
                syncHeroSummary(rgStreamMode, etUdpxy);
                callbacks.onDraftMutated();
            }
            @Override public void afterTextChanged(Editable s) { }
        });
    }

    private void showAccessModeSheet(RadioGroup rgStreamMode) {
        int currentMode = currentStreamMode(rgStreamMode);
        int[] modes = {IptvSettings.STREAM_MODE_UDPXY, IptvSettings.STREAM_MODE_LOCAL_PROXY, IptvSettings.STREAM_MODE_DIRECT_RTP};
        int[] radioIds = {R.id.rb_stream_udpxy, R.id.rb_stream_local_proxy, R.id.rb_stream_direct_rtp};
        List<SettingsSheetUi.Option> options = Arrays.asList(
                new SettingsSheetUi.Option(SettingsDraft.accessModeTitle(modes[0]), "推荐",
                        SettingsDraft.accessModeTech(modes[0]), SettingsDraft.accessModeDesc(modes[0]),
                        currentMode == modes[0], true),
                new SettingsSheetUi.Option(SettingsDraft.accessModeTitle(modes[1]), null,
                        SettingsDraft.accessModeTech(modes[1]), SettingsDraft.accessModeDesc(modes[1]),
                        currentMode == modes[1], true),
                new SettingsSheetUi.Option(SettingsDraft.accessModeTitle(modes[2]), null,
                        SettingsDraft.accessModeTech(modes[2]), SettingsDraft.accessModeDesc(modes[2]),
                        currentMode == modes[2], true)
        );
        View trigger = root.findViewById(R.id.btn_settings_stream_mode);
        SettingsSheetUi.showChoiceSheet(
                activity,
                "选择组播接入方式",
                "大多数家庭无线网络推荐使用「路由器转发」。",
                options,
                index -> rgStreamMode.check(radioIds[index]),
                trigger != null ? trigger::requestFocus : null);
    }

    private void showPlayerCoreSheet(RadioGroup rgPlayerCore) {
        int currentCore = currentPlayerCore(rgPlayerCore);
        int[] cores = {IptvSettings.PLAYER_IJK, IptvSettings.PLAYER_UTV, IptvSettings.PLAYER_ANDROID_MEDIA};
        int[] radioIds = {R.id.rb_core_ijk, R.id.rb_core_exo, R.id.rb_core_android};
        List<SettingsSheetUi.Option> options = Arrays.asList(
                new SettingsSheetUi.Option(SettingsDraft.coreTitle(cores[0]), "推荐",
                        SettingsDraft.coreTech(cores[0]), SettingsDraft.coreDesc(cores[0]),
                        currentCore == cores[0], true),
                new SettingsSheetUi.Option(SettingsDraft.coreTitle(cores[1]), null,
                        SettingsDraft.coreTech(cores[1]), SettingsDraft.coreDesc(cores[1]),
                        currentCore == cores[1], true),
                new SettingsSheetUi.Option(SettingsDraft.coreTitle(cores[2]), null,
                        SettingsDraft.coreTech(cores[2]), SettingsDraft.coreDesc(cores[2]),
                        currentCore == cores[2], true)
        );
        View trigger = root.findViewById(R.id.btn_settings_player_core);
        SettingsSheetUi.showChoiceSheet(
                activity,
                "选择播放引擎",
                "切换引擎不会清除你之前保存的硬件解码偏好。",
                options,
                index -> rgPlayerCore.check(radioIds[index]),
                trigger != null ? trigger::requestFocus : null);
    }

    private void showRenderSheet(SwitchCompat cbTextureView) {
        if (Build.VERSION.SDK_INT < 24) {
            Toast.makeText(activity, "旧系统已自动启用画面兼容（TextureView）", Toast.LENGTH_SHORT).show();
            return;
        }
        boolean isTexture = cbTextureView.isChecked();
        List<SettingsSheetUi.Option> options = Arrays.asList(
                new SettingsSheetUi.Option(SettingsDraft.renderTitle(false), "默认",
                        SettingsDraft.renderTech(false), SettingsDraft.renderDesc(false), !isTexture, true),
                new SettingsSheetUi.Option(SettingsDraft.renderTitle(true), null,
                        SettingsDraft.renderTech(true), SettingsDraft.renderDesc(true), isTexture, true)
        );
        View trigger = root.findViewById(R.id.row_render_view);
        SettingsSheetUi.showChoiceSheet(
                activity,
                "选择画面渲染方式",
                "如直播画面正常，保持默认的「性能优先」即可。",
                options,
                index -> cbTextureView.setChecked(index == 1),
                trigger != null ? trigger::requestFocus : null);
    }

    private void togglePlaybackAdvanced(SwitchCompat cbOpenSlEs) {
        View section = root.findViewById(R.id.playback_advanced_section);
        View card = root.findViewById(R.id.card_playback_adv);
        TextView action = root.findViewById(R.id.tv_playback_adv_action);
        View chev = root.findViewById(R.id.ic_playback_adv_chevron);
        View trigger = root.findViewById(R.id.row_playback_advanced);
        if (section == null) return;

        advOpen = !advOpen;
        // If collapsing while focus is inside the section, return focus safely to the toggle row first
        if (!advOpen && section.hasFocus() && trigger != null) {
            trigger.requestFocus();
        }
        if (card instanceof ViewGroup && SettingsFocusAnimator.animatorsEnabled(activity)) {
            TransitionManager.beginDelayedTransition((ViewGroup) card);
        }
        section.setVisibility(advOpen ? View.VISIBLE : View.GONE);
        if (action != null) action.setText(advOpen ? "收起" : "展开");
        if (chev != null) {
            if (SettingsFocusAnimator.animatorsEnabled(activity)) {
                chev.animate().rotation(advOpen ? 180f : 0f).setDuration(200L)
                        .setInterpolator(SettingsFocusAnimator.fluidInterpolator()).start();
            } else {
                chev.setRotation(advOpen ? 180f : 0f);
            }
        }
        if (advOpen && cbOpenSlEs != null) {
            View openSlRow = root.findViewById(R.id.row_opensles);
            if (openSlRow != null) openSlRow.setFocusable(cbOpenSlEs.isEnabled());
        }
    }

    void syncNetworkUi(RadioGroup rgStreamMode, EditText etUdpxy, boolean animate) {
        int mode = currentStreamMode(rgStreamMode);
        TextView chip = root.findViewById(R.id.chip_access_mode);
        TextView desc = root.findViewById(R.id.tv_stream_mode_hint);
        TextView val = root.findViewById(R.id.tv_stream_mode_value);
        View proxyGroup = root.findViewById(R.id.proxy_address_group);
        View card = root.findViewById(R.id.card_network_access);

        if (chip != null) chip.setText(SettingsDraft.accessModeTech(mode));
        if (desc != null) desc.setText(SettingsDraft.accessModeDesc(mode));
        if (val != null) {
            val.setText(SettingsDraft.accessModeTitle(mode));
            val.setTextColor(ContextCompat.getColor(activity,
                    mode != settings.getStreamMode() ? R.color.settings_link : R.color.settings_secondary_label));
        }
        if (proxyGroup != null) {
            int nextVis = mode == IptvSettings.STREAM_MODE_UDPXY ? View.VISIBLE : View.GONE;
            if (proxyGroup.getVisibility() != nextVis) {
                if (animate && card instanceof ViewGroup && SettingsFocusAnimator.animatorsEnabled(activity)) {
                    TransitionManager.beginDelayedTransition((ViewGroup) card);
                }
                proxyGroup.setVisibility(nextVis);
            }
        }
        syncUdpxyValidation(rgStreamMode, etUdpxy);
        syncHeroSummary(rgStreamMode, etUdpxy);
    }

    private void syncHeroSummary(RadioGroup rgStreamMode, EditText etUdpxy) {
        TextView status = root.findViewById(R.id.tv_network_check_source);
        if (status == null) return;
        int mode = currentStreamMode(rgStreamMode);
        String addr = etUdpxy.getText() == null ? "" : etUdpxy.getText().toString().trim();
        String summary = SettingsDraft.accessModeTitle(mode)
                + (mode == IptvSettings.STREAM_MODE_UDPXY ? " · " + (addr.isEmpty() ? "未填地址" : addr) : "")
                + " · 抽查不会修改已保存配置";
        status.setText(summary);
    }

    String syncUdpxyValidation(RadioGroup rgStreamMode, EditText etUdpxy) {
        int mode = currentStreamMode(rgStreamMode);
        View wrap = root.findViewById(R.id.udpxy_input_wrap);
        TextView hint = root.findViewById(R.id.tv_udpxy_hint);
        if (mode != IptvSettings.STREAM_MODE_UDPXY) {
            if (wrap != null) wrap.setBackgroundResource(R.drawable.bg_settings_input);
            return "";
        }
        String err = SettingsDraft.validateUdpxy(etUdpxy.getText() == null ? "" : etUdpxy.getText().toString());
        if (wrap != null) {
            wrap.setBackgroundResource(err.isEmpty() ? R.drawable.bg_settings_input : R.drawable.bg_settings_input_error);
        }
        if (hint != null) {
            hint.setText(err.isEmpty()
                    ? "仅转发组播（RTP / UDP）频道；HTTP 与 HLS 频道自动按原地址播放。"
                    : err);
            hint.setTextColor(ContextCompat.getColor(activity,
                    err.isEmpty() ? R.color.settings_secondary_label : R.color.settings_error));
        }
        return err;
    }

    void syncPlaybackUi(
            RadioGroup rgPlayerCore,
            SwitchCompat cbMediaCodec,
            SwitchCompat cbHevc,
            SwitchCompat cbOpenSlEs,
            SwitchCompat cbTextureView) {
        int core = currentPlayerCore(rgPlayerCore);
        boolean isIjk = core == IptvSettings.PLAYER_IJK;
        boolean decOk = core != IptvSettings.PLAYER_ANDROID_MEDIA;

        View badge = root.findViewById(R.id.chip_core_badge);
        if (badge != null) badge.setVisibility(isIjk ? View.VISIBLE : View.GONE);
        TextView coreDesc = root.findViewById(R.id.tv_core_desc);
        if (coreDesc != null) coreDesc.setText(SettingsDraft.coreDesc(core));
        TextView coreVal = root.findViewById(R.id.tv_player_core_value);
        if (coreVal != null) {
            coreVal.setText(SettingsDraft.coreTitle(core));
            coreVal.setTextColor(ContextCompat.getColor(activity,
                    core != settings.getPlayerType() ? R.color.settings_link : R.color.settings_secondary_label));
        }

        // Always-visible decoder hint (never GONE)
        TextView hint = root.findViewById(R.id.tv_decoder_options_hint);
        ImageView hintIcon = root.findViewById(R.id.ic_decoder_hint);
        int hintColor = ContextCompat.getColor(activity,
                decOk ? R.color.settings_secondary_label : R.color.settings_link);
        if (hint != null) {
            hint.setVisibility(View.VISIBLE);
            hint.setText(SettingsDraft.decoderHint(core));
            hint.setTextColor(hintColor);
        }
        if (hintIcon != null) {
            ImageViewCompat.setImageTintList(hintIcon, ColorStateList.valueOf(hintColor));
        }

        applyRowEnabled(R.id.row_h264, cbMediaCodec, decOk);
        applyRowEnabled(R.id.row_hevc, cbHevc, decOk);
        applyRowEnabled(R.id.row_opensles, cbOpenSlEs, isIjk);

        TextView openSlDesc = root.findViewById(R.id.tv_opensles_desc);
        if (openSlDesc != null) {
            openSlDesc.setText(isIjk
                    ? "仅在部分电视盒子出现音画不同步或爆音时尝试开启。"
                    : "仅适用于默认兼容引擎（IjkMediaPlayer）。");
        }

        boolean texture = cbTextureView.isChecked();
        boolean savedTexture = settings.getRenderViewType() == IjkVideoView.RENDER_TEXTURE_VIEW;
        TextView renderChip = root.findViewById(R.id.chip_render_tech);
        TextView renderDesc = root.findViewById(R.id.tv_render_desc);
        TextView renderVal = root.findViewById(R.id.tv_render_value);
        TextView advSummary = root.findViewById(R.id.tv_playback_adv_summary);
        if (renderChip != null) renderChip.setText(SettingsDraft.renderTech(texture));
        if (renderDesc != null) renderDesc.setText(SettingsDraft.renderDesc(texture));
        if (renderVal != null) {
            renderVal.setText(SettingsDraft.renderTitle(texture));
            renderVal.setTextColor(ContextCompat.getColor(activity,
                    texture != savedTexture ? R.color.settings_link : R.color.settings_secondary_label));
        }
        if (advSummary != null) {
            advSummary.setText("当前：" + SettingsDraft.renderTitle(texture) + "（"
                    + SettingsDraft.renderTech(texture) + "）· 低延迟音频"
                    + (cbOpenSlEs.isChecked() ? "已开" : "已关"));
        }
    }

    private void applyRowEnabled(int rowId, CompoundButton sw, boolean enabled) {
        sw.setEnabled(enabled);
        sw.setAlpha(enabled ? 1f : 0.44f);
        View row = root.findViewById(rowId);
        if (row != null) {
            row.setEnabled(enabled);
            row.setFocusable(enabled);
            row.setAlpha(enabled ? 1f : 0.44f);
        }
    }

    void updateDraftChrome(List<SettingsDraft.DiffItem> diffs) {
        boolean dirty = !diffs.isEmpty();
        int count = diffs.size();

        // Update category dirty dots
        boolean[] tabDirty = new boolean[3];
        for (SettingsDraft.DiffItem item : diffs) {
            if (item.tab >= 0 && item.tab < 3) tabDirty[item.tab] = true;
        }
        for (int i = 0; i < tabDots.length; i++) {
            if (tabDots[i] != null) {
                tabDots[i].setVisibility(tabDirty[i] ? View.VISIBLE : View.INVISIBLE);
            }
        }

        // Quiet default header status (zero redundant "全部已保存" noise when clean!)
        if (headerStatus != null) {
            if (dirty) {
                headerStatus.setVisibility(View.VISIBLE);
                headerStatus.setText(isPhone ? ("● 已改 " + count + " 项") : ("● 有 " + count + " 项待应用"));
                headerStatus.setContentDescription("有 " + count + " 项修改待应用");
                headerStatus.setTextColor(ContextCompat.getColor(activity, R.color.settings_warning));
            } else {
                headerStatus.setVisibility(View.GONE);
                headerStatus.setText("");
                headerStatus.setContentDescription("无未保存修改");
            }
        }

        // Floating Dock Bar (TV / Pad / Pad split)
        if (dockBar != null) {
            if (dirty) {
                boolean wasHidden = dockBar.getVisibility() != View.VISIBLE;
                dockBar.setVisibility(View.VISIBLE);
                TextView dockSummary = root.findViewById(R.id.tv_dock_summary);
                if (dockSummary != null) dockSummary.setText("已暂存 " + count + " 项修改");
                if (wasHidden && SettingsFocusAnimator.animatorsEnabled(activity)) {
                    dockBar.animate().cancel();
                    dockBar.setAlpha(0f);
                    dockBar.setTranslationY(AdaptiveViews.dp(activity, 20));
                    dockBar.setScaleX(0.96f);
                    dockBar.setScaleY(0.96f);
                    dockBar.animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f)
                            .setDuration(240L).setInterpolator(SettingsFocusAnimator.fluidInterpolator()).start();
                } else {
                    dockBar.setAlpha(1f);
                    dockBar.setTranslationY(0f);
                    dockBar.setScaleX(1f);
                    dockBar.setScaleY(1f);
                }
            } else {
                dockBar.setVisibility(View.GONE);
            }
        }

        if (saveButton != null) {
            saveButton.setEnabled(dirty);
            if (!"正在应用".contentEquals(saveButton.getText())) saveButton.setText("保存并应用");
        }

        // Refresh Diff Card items
        if (!dirty) {
            diffOpen = false;
            if (diffCard != null) diffCard.setVisibility(View.GONE);
        } else if (diffList != null) {
            if (diffTitle != null) diffTitle.setText("待应用修改（" + count + " 项）");
            diffList.removeAllViews();
            for (int i = 0; i < diffs.size(); i++) {
                SettingsDraft.DiffItem d = diffs.get(i);
                LinearLayout line = new LinearLayout(activity);
                line.setOrientation(LinearLayout.HORIZONTAL);
                line.setPadding(0, AdaptiveViews.dp(activity, 5), 0, AdaptiveViews.dp(activity, 6));
                TextView left = new TextView(activity);
                left.setText(d.label);
                left.setTextColor(ContextCompat.getColor(activity, R.color.settings_secondary_label));
                left.setTextSize(12.5f);
                TextView right = new TextView(activity);
                right.setText(d.from + "  →  " + d.to);
                right.setTextColor(ContextCompat.getColor(activity, R.color.settings_label));
                right.setTextSize(12.5f);
                right.setGravity(android.view.Gravity.END);
                line.addView(left, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                rlp.setMarginStart(AdaptiveViews.dp(activity, 12));
                line.addView(right, rlp);
                diffList.addView(line);
                if (i + 1 < diffs.size()) {
                    View sep = new View(activity);
                    sep.setBackgroundColor(ContextCompat.getColor(activity, R.color.settings_hairline));
                    diffList.addView(sep, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));
                }
            }
        }
        updateLegend(dirty);
    }

    private void updateLegend() {
        updateLegend(dockBar != null && dockBar.getVisibility() == View.VISIBLE);
    }

    private void updateLegend(boolean dirty) {
        if (!isTv || legendLeft == null || legendRight == null) return;
        if (udpxyEditing) {
            legendLeft.setText("← → 移动光标    OK 或返回 结束输入");
        } else if ("nav".equals(focusZone)) {
            legendLeft.setText("↑ ↓ 浏览分类    OK 选中    → 进入右侧设置");
        } else {
            legendLeft.setText("↑ ↓ 移动焦点    OK 切换或选择    ← 返回分类");
        }
        legendRight.setText(dirty ? "向下可移至“保存并应用”" : "按返回键回到播放画面");
    }

    static int currentStreamMode(RadioGroup rgStreamMode) {
        int id = rgStreamMode.getCheckedRadioButtonId();
        if (id == R.id.rb_stream_local_proxy) return IptvSettings.STREAM_MODE_LOCAL_PROXY;
        if (id == R.id.rb_stream_direct_rtp) return IptvSettings.STREAM_MODE_DIRECT_RTP;
        return IptvSettings.STREAM_MODE_UDPXY;
    }

    static int currentPlayerCore(RadioGroup rgPlayerCore) {
        int id = rgPlayerCore.getCheckedRadioButtonId();
        if (id == R.id.rb_core_exo) return IptvSettings.PLAYER_UTV;
        if (id == R.id.rb_core_android) return IptvSettings.PLAYER_ANDROID_MEDIA;
        return IptvSettings.PLAYER_IJK;
    }
}
