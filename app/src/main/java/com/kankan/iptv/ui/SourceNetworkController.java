package com.kankan.iptv.ui;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import com.kankan.iptv.R;
import com.kankan.iptv.config.IptvSettings;
import com.kankan.iptv.model.IptvChannel;
import com.kankan.iptv.network.NetworkSnapshot;
import com.kankan.iptv.scanner.MulticastScannerEngine;
import com.kankan.iptv.repository.ChannelRepository;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/** First-use guidance and explicit, cancellable source checks. Never switches an ISP automatically. */
class SourceNetworkController {
    private static final int SAMPLE_LIMIT = 4;
    private static final int CHANNEL_TIMEOUT_MS = 4000;
    private static final int CHECK_TIMEOUT_SECONDS = 40;
    private final MainActivity activity;
    private final IptvSettings settings;
    private final ChannelRepository repository;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<MulticastScannerEngine> engines = new CopyOnWriteArrayList<>();
    private final ConnectivityManager connectivity;
    private ExecutorService workers;
    private ExecutorService coordinator;
    private AlertDialog dialog;
    private int generation;
    private boolean observing;
    private boolean resumed;
    private boolean closed;
    private long lastFailureNotice;
    private boolean automaticCheck;
    private boolean pendingOpeningFailure;
    private String lastAutomaticKey = "";
    private View inlineHeroCard;
    private android.widget.Button inlineProbeBtn;
    private View inlineResultSection;
    private TextView inlineHeadline;
    private TextView inlineSummary;
    private View inlineCancelBtn;
    private TextView inlineDetailsBtn;
    private TextView inlineTrace;
    private CheckConfig lastInlineConfig;
    private String lastInlineTarget = "";
    private boolean lastInlineOk;
    private String lastInlineHeadline = "";
    private String lastInlineSummary = "";
    private boolean inlineBusy;
    private final Runnable networkChanged = this::checkNetworkChange;
    private final ConnectivityManager.NetworkCallback callback = new ConnectivityManager.NetworkCallback() {
        @Override public void onAvailable(Network network) { scheduleNetworkCheck(); }
        @Override public void onLost(Network network) { scheduleNetworkCheck(); }
        @Override public void onLinkPropertiesChanged(Network network, LinkProperties link) { scheduleNetworkCheck(); }
    };

    SourceNetworkController(MainActivity activity, IptvSettings settings, ChannelRepository repository) {
        this.activity = activity; this.settings = settings; this.repository = repository;
        connectivity = (ConnectivityManager) activity.getSystemService(Context.CONNECTIVITY_SERVICE);
    }

    void showWelcome() {
        if (closed || dialog != null || activity.isFinishing()) return;
        dialog = WelcomeDialogUi.show(activity, new WelcomeDialogUi.Actions() {
            @Override public void useSource(String region, int choice) {
                dialog = null;
                if (choice == 3) activity.openSourceChoice(true);
                else activity.switchSource(region, choice);
            }
            @Override public void checkSources(String region, int choice) {
                dialog = null;
                CheckConfig config = new CheckConfig(region, choice, settings.getStreamMode(),
                        settings.hasConfiguredUdpxy() ? settings.getUdpxyAddress() : "",
                        repository.previewChannels(region, choice, true), true);
                checkNow(config, false, true);
            }
        });
        dialog.setOnDismissListener(d -> { if (dialog == d) dialog = null; });
    }

    void bindSettings(View settingsView) {
        TextView source = settingsView.findViewById(R.id.tv_network_source_value);
        if (source != null) {
            source.setText(settings.hasChosenSource() ? settings.getIspDisplayName() : "尚未选择节目源");
        }
        TextView heroSource = settingsView.findViewById(R.id.tv_network_hero_source);
        if (heroSource != null) {
            heroSource.setText(settings.hasChosenSource() ? settings.getIspDisplayName() : "尚未选择节目源");
        }
        TextView status = settingsView.findViewById(R.id.tv_network_check_source);
        if (status != null) {
            String modeSummary = SettingsDraft.accessModeTitle(settings.getStreamMode())
                    + (settings.getStreamMode() == IptvSettings.STREAM_MODE_UDPXY
                    ? " · " + (settings.hasConfiguredUdpxy() ? settings.getUdpxyAddress() : "未填地址") : "");
            status.setText(modeSummary + " · 抽查不会修改已保存配置");
        }
        inlineHeroCard = settingsView.findViewById(R.id.network_probe_hero);
        inlineProbeBtn = settingsView.findViewById(R.id.btn_check_network_sources);
        inlineResultSection = settingsView.findViewById(R.id.network_probe_result_section);
        inlineHeadline = settingsView.findViewById(R.id.tv_probe_headline);
        inlineSummary = settingsView.findViewById(R.id.tv_probe_summary);
        inlineCancelBtn = settingsView.findViewById(R.id.btn_probe_cancel);
        inlineDetailsBtn = settingsView.findViewById(R.id.btn_probe_details);
        inlineTrace = settingsView.findViewById(R.id.tv_probe_trace);
        lastInlineConfig = null;
        inlineBusy = false;

        if (inlineProbeBtn != null) {
            inlineProbeBtn.setOnClickListener(v -> checkInlineFromSettings());
            inlineProbeBtn.setNextFocusLeftId(R.id.settings_tab_network);
        }
        if (inlineCancelBtn != null) {
            inlineCancelBtn.setOnClickListener(v -> {
                cancelCheck();
                inlineBusy = false;
                if (inlineProbeBtn != null) {
                    inlineProbeBtn.setEnabled(true);
                    inlineProbeBtn.setText("测试连通");
                }
                if (inlineResultSection != null) inlineResultSection.setVisibility(View.GONE);
                if (inlineHeroCard != null) inlineHeroCard.setBackgroundResource(R.drawable.bg_settings_hero_card);
                if (inlineProbeBtn != null && DeviceUi.isTelevision(activity)) inlineProbeBtn.requestFocus();
            });
            inlineCancelBtn.setNextFocusLeftId(R.id.settings_tab_network);
        }
        if (inlineDetailsBtn != null && inlineTrace != null) {
            inlineDetailsBtn.setOnClickListener(v -> {
                boolean open = inlineTrace.getVisibility() == View.VISIBLE;
                inlineTrace.setVisibility(open ? View.GONE : View.VISIBLE);
                inlineDetailsBtn.setText(open ? "详情 ⌄" : "收起 ⌃");
            });
        }
        android.widget.Button toggle = settingsView.findViewById(R.id.btn_network_advanced);
        View advanced = settingsView.findViewById(R.id.network_advanced_section);
        if (toggle != null && advanced != null) {
            toggle.setNextFocusLeftId(R.id.settings_tab_network);
            advanced.setVisibility(View.GONE);
            toggle.setOnClickListener(v -> {
                boolean open = advanced.getVisibility() == View.VISIBLE;
                advanced.setVisibility(open ? View.GONE : View.VISIBLE);
                toggle.setText(open ? "IPTV 连接设置（高级）" : "收起连接设置");
            });
        }
    }

    void unbindSettings() {
        if (inlineBusy) {
            cancelCheck();
            inlineBusy = false;
        }
        inlineHeroCard = null;
        inlineProbeBtn = null;
        inlineResultSection = null;
        inlineHeadline = null;
        inlineSummary = null;
        inlineCancelBtn = null;
        inlineDetailsBtn = null;
        inlineTrace = null;
        lastInlineConfig = null;
    }

    void notifyDraftChanged(CheckConfig current) {
        if (inlineHeroCard == null || inlineResultSection == null || lastInlineConfig == null || inlineBusy) return;
        boolean stale = !lastInlineConfig.sameSelection(current);
        if (stale) {
            inlineHeroCard.setBackgroundResource(R.drawable.bg_settings_hero_stale);
            if (inlineHeadline != null) {
                inlineHeadline.setTextColor(ContextCompat.getColor(activity, R.color.settings_warning));
                inlineHeadline.setText("配置已更新，上次测试结果已过期");
            }
            if (inlineSummary != null) {
                inlineSummary.setText("上次测的是「" + lastInlineTarget + "」，建议点击“重新测试”确认当前配置。");
            }
            if (inlineProbeBtn != null) inlineProbeBtn.setText("重新测试");
        } else {
            inlineHeroCard.setBackgroundResource(lastInlineOk ? R.drawable.bg_settings_hero_ok : R.drawable.bg_settings_hero_err);
            if (inlineHeadline != null) {
                inlineHeadline.setTextColor(ContextCompat.getColor(activity,
                        lastInlineOk ? R.color.settings_positive_fg : R.color.settings_error_fg));
                inlineHeadline.setText(lastInlineHeadline);
            }
            if (inlineSummary != null) inlineSummary.setText(lastInlineSummary);
            if (inlineProbeBtn != null) inlineProbeBtn.setText(lastInlineOk ? "再次测试" : "重试测试");
        }
    }

    private void checkInlineFromSettings() {
        if (inlineHeroCard == null || inlineResultSection == null) {
            checkNow();
            return;
        }
        CheckConfig config = activity.networkCheckConfig();
        if (config.provider < 0) {
            showWelcome();
            return;
        }
        if (config.mode == IptvSettings.STREAM_MODE_UDPXY) {
            String err = SettingsDraft.validateUdpxy(config.proxy);
            if (!err.isEmpty()) {
                lastInlineConfig = config;
                lastInlineOk = false;
                lastInlineTarget = IptvSettings.getIspDisplayName(config.region, config.provider) + " · 路由器转发";
                lastInlineHeadline = "无法开始测试：转发地址格式不正确";
                lastInlineSummary = err;
                inlineHeroCard.setBackgroundResource(R.drawable.bg_settings_hero_err);
                inlineResultSection.setVisibility(View.VISIBLE);
                if (inlineCancelBtn != null) inlineCancelBtn.setVisibility(View.GONE);
                if (inlineDetailsBtn != null) inlineDetailsBtn.setVisibility(View.GONE);
                if (inlineTrace != null) inlineTrace.setVisibility(View.GONE);
                if (inlineHeadline != null) {
                    inlineHeadline.setTextColor(ContextCompat.getColor(activity, R.color.settings_error_fg));
                    inlineHeadline.setText(lastInlineHeadline);
                }
                if (inlineSummary != null) inlineSummary.setText(err);
                if (inlineProbeBtn != null) inlineProbeBtn.setText("重试测试");
                return;
            }
        }
        if (closed || activity.isFinishing()) return;
        cancelCheck();
        final int run = generation;
        inlineBusy = true;
        final NetworkSnapshot network = NetworkSnapshot.read(activity);
        final List<IptvChannel> selected = sample(config.channels);
        final String targetName = IptvSettings.getIspDisplayName(config.region, config.provider)
                + " · " + SettingsDraft.accessModeTitle(config.mode);

        inlineHeroCard.setBackgroundResource(R.drawable.bg_settings_hero_card);
        inlineResultSection.setVisibility(View.VISIBLE);
        if (inlineProbeBtn != null) {
            inlineProbeBtn.setEnabled(false);
            inlineProbeBtn.setText("抽查中…");
        }
        if (inlineHeadline != null) {
            inlineHeadline.setTextColor(0xFFCBE2FF);
            inlineHeadline.setText("正在抽查当前网络通道…");
        }
        if (inlineSummary != null) {
            inlineSummary.setText("按当前配置快照抽查（最多 4 台，最长约 40 秒），不会修改已保存配置。");
        }
        if (inlineCancelBtn != null) {
            inlineCancelBtn.setVisibility(View.VISIBLE);
            if (DeviceUi.isTelevision(activity)) inlineCancelBtn.requestFocus();
        }
        if (inlineDetailsBtn != null) inlineDetailsBtn.setVisibility(View.GONE);
        if (inlineTrace != null) inlineTrace.setVisibility(View.GONE);

        workers = Executors.newSingleThreadExecutor();
        coordinator = Executors.newSingleThreadExecutor();
        Future<SampleResult> future = workers.submit(() -> checkSample(selected, config));
        coordinator.execute(() -> {
            SampleResult checked;
            try {
                checked = future.get(CHECK_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            } catch (Exception error) {
                checked = new SampleResult(0, 0, "检查未完成，请重试", "检查超时或已中断");
            }
            final SampleResult result = checked;
            main.post(() -> {
                if (closed || run != generation || activity.isFinishing() || inlineHeroCard == null) return;
                cancelCheck();
                inlineBusy = false;
                if (inlineProbeBtn != null) inlineProbeBtn.setEnabled(true);
                if (inlineCancelBtn != null) inlineCancelBtn.setVisibility(View.GONE);

                boolean ok = result.received > 0;
                lastInlineConfig = config;
                lastInlineTarget = targetName;
                lastInlineOk = ok;
                lastInlineHeadline = ok
                        ? (result.usedFallback ? "补测方式已连通 · 建议调整接入方式" : "已连通 · 抽查到有效视频流")
                        : "未收到直播视频流";
                lastInlineSummary = ok
                        ? (result.usedFallback
                        ? "当前接入方式未收到数据，补测方式可用，请展开详情查看建议。"
                        : "抽查 " + result.total + " 个频道，" + result.received + " 个收到有效媒体流。如需启用请点击“保存并应用”。")
                        : NetworkGuidance.noMedia(selected, result.reason, !network.fingerprint.isEmpty());
                String traceText = "网络：" + network.description + "\n配置：" + targetName
                        + (config.mode == IptvSettings.STREAM_MODE_UDPXY ? " (" + config.proxy + ")" : "")
                        + "\n结果：" + result.detail + "\n说明：仅抽查连通性，不代表全部频道可播。";

                if (inlineTrace != null) {
                    inlineTrace.setText(traceText);
                    inlineTrace.setVisibility(View.GONE);
                }
                if (inlineDetailsBtn != null) {
                    inlineDetailsBtn.setVisibility(View.VISIBLE);
                    inlineDetailsBtn.setText("详情 ⌄");
                }
                notifyDraftChanged(activity.networkCheckConfig());
                if (inlineProbeBtn != null && DeviceUi.isTelevision(activity)) inlineProbeBtn.requestFocus();
            });
        });
    }

    void start() {
        if (closed || resumed || activity.afterStartupIntro(this::start)) return;
        resumed = true;
        android.util.Log.d("StartupIntro", "network checks enabled");
        checkNetworkChange();
        if (connectivity == null || observing || closed) return;
        try {
            // Observe independent IPTV Ethernet as well as the default Internet network.
            connectivity.registerNetworkCallback(NetworkSnapshot.observedNetworks(), callback);
            observing = true;
        } catch (RuntimeException ignored) { }
    }

    private void scheduleNetworkCheck() {
        main.post(() -> {
            if (!resumed || closed) return;
            main.removeCallbacks(networkChanged);
            main.postDelayed(networkChanged, 1200);
        });
    }

    private void checkNetworkChange() {
        if (!resumed || closed) return;
        acceptNetwork(NetworkSnapshot.read(activity));
    }

    void acceptNetwork(NetworkSnapshot snapshot) {
        String previous = settings.getLastNetworkFingerprint();
        if (!previous.equals(snapshot.fingerprint)) com.kankan.iptv.network.TransportRouteCache.clear();
        if (!snapshot.fingerprint.isEmpty()) settings.setLastNetworkFingerprint(snapshot.fingerprint);
        if (!settings.hasChosenSource() || previous.isEmpty() || previous.equals(snapshot.fingerprint)) return;
        cancelCheck(); // Results from the previous network must not be shown as current.
        if (dialog != null) { dialog.dismiss(); dialog = null; }
        showNotice(snapshot.fingerprint.isEmpty() ? "网络已断开，请检查网络连接。"
                : "网络已变化，仍使用" + settings.getIspShortName() + "。可重新检测。", "检测节目源");
    }

    void playbackFailed(boolean networkFailure) {
        if (!networkFailure || dialog != null || closed || activity.isEditingSettings()) return;
        if (activity.afterStartupIntro(() -> {
            if (pendingOpeningFailure) {
                pendingOpeningFailure = false;
                playbackFailed(true);
            }
        })) {
            pendingOpeningFailure = true;
            return;
        }
        long now = android.os.SystemClock.elapsedRealtime();
        NetworkSnapshot network = NetworkSnapshot.read(activity);
        String key = network.fingerprint + ":" + settings.getSourceRegion() + ":" + settings.getIspProvider()
                + ":" + (activity.getCurrentChannel() == null ? "" : activity.getCurrentChannel().getRawUrl());
        if (lastFailureNotice != 0 && key.equals(lastAutomaticKey) && now - lastFailureNotice < 60000) return;
        lastFailureNotice = now;
        lastAutomaticKey = key;
        if (resumed && settings.hasChosenSource() && !network.fingerprint.isEmpty()) {
            checkNow(activity.networkCheckConfig(), true, false);
        } else {
            showNotice(network.fingerprint.isEmpty() ? "尚未发现已连接的网络，请先连接家庭 Wi-Fi 或有线网络。"
                    : "暂时无法播放，可检测网络和节目源。", "检测节目源");
        }
    }

    void playbackRequested() {
        pendingOpeningFailure = false;
        if (!automaticCheck) return;
        cancelCheck();
        if (dialog != null) { AlertDialog previous = dialog; dialog = null; previous.dismiss(); }
    }

    void playbackSucceeded() { playbackRequested(); }

    private void showNotice(String message, String action) {
        if (dialog != null || closed || activity.isFinishing()) return;
        dialog = new MaterialAlertDialogBuilder(activity, R.style.ThemeOverlay_BjUnicomIptv_StatusDialog)
                .setBackground(ContextCompat.getDrawable(activity, R.drawable.bg_settings_surface))
                .setTitle("网络状态提醒")
                .setMessage(message)
                .setPositiveButton(action, (d, w) -> { dialog = null; checkNow(); })
                .setNeutralButton("Wi-Fi 设置", (d, w) -> { dialog = null; openWifiSettings(); })
                .setNegativeButton("稍后", (d, w) -> dialog = null).create();
        dialog.setOnDismissListener(d -> { if (dialog == d) dialog = null; });
        NetworkDialogUi.show(activity, dialog);
        android.util.Log.d("StartupIntro", "network notice shown");
        NetworkDialogUi.fit(activity, dialog, 520);
        for (int which : new int[]{AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE}) {
            TextView button = dialog.getButton(which);
            button.setTextColor(ContextCompat.getColorStateList(activity, R.color.settings_control_text));
            button.setBackgroundResource(R.drawable.bg_settings_secondary_button);
        }
    }

    void checkNow() {
        CheckConfig config = activity.networkCheckConfig();
        if (config.provider < 0) { showWelcome(); return; }
        checkNow(config, false, false);
    }

    private void openWifiSettings() {
        try {
            activity.startActivity(new android.content.Intent(android.provider.Settings.ACTION_WIFI_SETTINGS));
        } catch (android.content.ActivityNotFoundException error) {
            try {
                activity.startActivity(new android.content.Intent(android.provider.Settings.ACTION_WIRELESS_SETTINGS));
            } catch (RuntimeException unavailable) {
                android.widget.Toast.makeText(activity, "请从设备设置中打开网络连接。", android.widget.Toast.LENGTH_LONG).show();
            }
        } catch (SecurityException restricted) {
            android.widget.Toast.makeText(activity, "请从设备设置中打开网络连接。", android.widget.Toast.LENGTH_LONG).show();
        }
    }

    private void checkNow(CheckConfig config, boolean automatic, boolean firstSelection) {
        if (closed || activity.isFinishing()) return;
        if (dialog != null) { dialog.dismiss(); dialog = null; }
        cancelCheck();
        final int run = generation;
        automaticCheck = automatic;
        final int activeProvider = config.provider;
        final boolean sourceChosen = settings.hasChosenSource();
        final Map<Integer, List<IptvChannel>> samples = new LinkedHashMap<>();
        List<IptvChannel> selected = sample(config.channels);
        if (automatic && activity.getCurrentChannel() != null) {
            IptvChannel current = activity.getCurrentChannel();
            for (int i = selected.size() - 1; i >= 0; i--)
                if (selected.get(i).getRawUrl().equals(current.getRawUrl())) selected.remove(i);
            selected.add(0, current.copy());
            while (selected.size() > SAMPLE_LIMIT) selected.remove(selected.size() - 1);
        }
        samples.put(activeProvider, selected);
        NetworkSnapshot network = NetworkSnapshot.read(activity);
        LinearLayout progressContent = content(activity);
        addText(progressContent, network.description, 18, true);
        addText(progressContent, config.description(), 14, false);
        android.widget.ProgressBar spinner = new android.widget.ProgressBar(activity);
        progressContent.addView(spinner, new LinearLayout.LayoutParams(AdaptiveViews.dp(activity, 32), AdaptiveViews.dp(activity, 32)));
        addText(progressContent, "正在抽查频道，连接失败时会补测其他方式。\n最长约 40 秒，可随时取消。", 14, false);
        dialog = new MaterialAlertDialogBuilder(activity).setTitle(automatic ? "正在自动检测节目源" : "检测节目源")
                .setView(scroll(progressContent)).setNegativeButton("取消检测", (d, w) -> cancelCheck()).create();
        AlertDialog progress = dialog;
        progress.setOnCancelListener(d -> cancelCheck());
        progress.setOnDismissListener(d -> {
            if (dialog == d) { dialog = null; cancelCheck(); }
        });
        NetworkDialogUi.show(activity, progress);
        workers = Executors.newFixedThreadPool(samples.size());
        coordinator = Executors.newSingleThreadExecutor();
        Map<Integer, Future<SampleResult>> pending = new LinkedHashMap<>();
        for (Map.Entry<Integer, List<IptvChannel>> source : samples.entrySet()) {
            pending.put(source.getKey(), workers.submit(() -> checkSample(source.getValue(), config)));
        }
        coordinator.execute(() -> {
            StringBuilder report = new StringBuilder(network.description + "\n"
                    + (config.changed ? "按当前修改临时检测，不会保存。" : sourceChosen
                    ? "当前节目源：" + IptvSettings.getIspDisplayName(config.region, activeProvider) : "尚未选择节目源")
                    + "\n优先检测：" + modeName(config.mode) + "；失败后补测其他连接方式，不改变设置。\n\n");
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(CHECK_TIMEOUT_SECONDS);
            int suggested = -1;
            boolean currentReceived = false;
            boolean currentNeedsFallback = false;
            Map<Integer, SampleResult> checkedSources = new LinkedHashMap<>();
            for (Map.Entry<Integer, Future<SampleResult>> source : pending.entrySet()) {
                SampleResult checked;
                try { checked = source.getValue().get(Math.max(1, deadline - System.nanoTime()), TimeUnit.NANOSECONDS); }
                catch (Exception error) { checked = new SampleResult(0, 0, "检查未完成，请重试", "检查超时或已中断"); }
                checkedSources.put(source.getKey(), checked);
                if (checked.received > 0) {
                    if (source.getKey() == activeProvider) {
                        currentReceived = true;
                        currentNeedsFallback = checked.usedFallback;
                    }
                    if (suggested < 0) suggested = source.getKey();
                }
                report.append(IptvSettings.getIspDisplayName(config.region, source.getKey())).append("\n").append(checked.detail).append("\n\n");
            }
            String recommendation = currentReceived ? (currentNeedsFallback
                    ? "当前连接方式未成功，补测方式收到媒体数据。请按详情确认连接设置后尝试播放。"
                    : "当前节目源已收到媒体数据，可继续尝试播放。")
                    : suggested >= 0 ? "可尝试：" + IptvSettings.getIspDisplayName(config.region, suggested) + "（抽查收到数据）"
                    : "本次抽查未确认可用节目源，不能据此判定全部频道失效。请查看连接详情。";
            final int recommended = suggested;
            final SampleResult activeResult = checkedSources.get(activeProvider);
            main.post(() -> {
                if (closed || run != generation || activity.isFinishing()) return;
                cancelCheck();
                dialog = null;
                progress.dismiss();
                if (!network.fingerprint.equals(NetworkSnapshot.read(activity).fingerprint)) {
                    showNotice("网络在检测期间发生变化，请重新检测。", "重新检测");
                    return;
                }
                if ((!firstSelection && !config.sameSelection(activity.networkCheckConfig()))
                        || (firstSelection && sourceChosen != settings.hasChosenSource())) {
                    showNotice("节目源或连接设置已变化，请按当前选择重新检测。", "重新检测");
                    return;
                }
                if (automatic && activeResult != null && activeResult.firstChannel != null
                        && activity.getCurrentChannel() != null
                        && activeResult.firstChannel.getRawUrl().equals(activity.getCurrentChannel().getRawUrl())) {
                    activity.retryCurrentChannel(activeResult.usedFallback
                            ? config.mode == IptvSettings.STREAM_MODE_UDPXY
                            ? IptvSettings.STREAM_MODE_LOCAL_PROXY : IptvSettings.STREAM_MODE_UDPXY
                            : config.mode);
                    return;
                }
                automaticCheck = automatic;
                LinearLayout resultContent = content(activity);
                boolean noMedia = activeResult == null || activeResult.received == 0;
                String guidance = noMedia ? NetworkGuidance.noMedia(selected,
                        activeResult == null ? "" : activeResult.reason, !network.fingerprint.isEmpty()) : recommendation;
                if (automatic && activeResult != null && activeResult.firstChannel != null
                        && activity.getCurrentChannel() != null)
                    guidance = "当前频道暂未确认可用；“" + activeResult.firstChannel.getDisplayName()
                            + "”已收到媒体数据。可选择播放这个频道，或继续切台。";
                if (activeResult != null && activeResult.rtspOnly && !network.fingerprint.isEmpty())
                    guidance = "RTSP 需播放确认。\n\n本次快速检测未验证 RTSP 媒体，请以实际画面为准。";
                int paragraph = guidance.indexOf("\n\n");
                int bodyStart = paragraph >= 0 ? paragraph + 2 : -1;
                if (paragraph < 0) {
                    int sentence = guidance.indexOf('。');
                    if (sentence >= 0 && sentence < guidance.length() - 1) {
                        paragraph = sentence + 1;
                        bodyStart = sentence + 1;
                    }
                }
                addText(resultContent, paragraph >= 0 ? guidance.substring(0, paragraph) : guidance, 18, true);
                addText(resultContent, IptvSettings.getIspDisplayName(config.region, activeProvider)
                        + " · " + network.description + (config.changed ? " · 待应用" : ""), 13, false);
                boolean offerWifi = noMedia && (NetworkGuidance.multicastOnly(selected) || network.fingerprint.isEmpty());
                if (bodyStart >= 0) addText(resultContent, guidance.substring(bodyStart), 14, false);
                for (Map.Entry<Integer, SampleResult> source : checkedSources.entrySet()) {
                    SampleResult checked = source.getValue();
                    addText(resultContent, checked.total == 0 ? checked.reason
                            : "抽查 " + checked.total + " 个频道，" + checked.received + " 个收到数据"
                             + (checked.received == 0 ? "\n" + checked.reason : checked.usedFallback
                             ? "\n当前方式未成功，补测方式可用。请查看详情确认连接设置。" : ""), 14, false);
                }
                addText(resultContent, "每个节目源最多抽查 4 个不同频道，收到数据后结束该源抽查。结果不代表全部频道或实际解码效果。", 12, false);
                TextView details = addText(resultContent, report.toString(), 13, false);
                details.setVisibility(View.GONE);
                android.widget.Button expand = AdaptiveViews.action(resultContent, View.generateViewId(), "查看详情");
                resultContent.addView(expand, resultContent.getChildCount() - 1);
                expand.setOnClickListener(v -> {
                    boolean showing = details.getVisibility() == View.VISIBLE;
                    details.setVisibility(showing ? View.GONE : View.VISIBLE);
                    expand.setText(showing ? "查看详情" : "收起详情");
                    NetworkDialogUi.fit(activity, dialog);
                });
                if (offerWifi) {
                    android.widget.Button retry = AdaptiveViews.action(resultContent, View.generateViewId(), "重新检测");
                    resultContent.addView(retry);
                    retry.setOnClickListener(v -> checkNow(config, false, firstSelection));
                }
                dialog = new MaterialAlertDialogBuilder(activity).setTitle("检测结果")
                        .setView(scroll(resultContent))
                        .setPositiveButton(activeResult != null && activeResult.rtspOnly
                                ? firstSelection ? "使用并尝试播放" : config.changed ? "暂存节目源" : "尝试播放"
                                : recommended >= 0 ? firstSelection ? "使用并播放"
                                : config.changed ? "暂存节目源" : "播放已检测频道" : "选择节目源", (d, w) -> {
                            dialog = null;
                            automaticCheck = false;
                            if (!network.fingerprint.equals(NetworkSnapshot.read(activity).fingerprint)
                                    || (!firstSelection && !config.sameSelection(activity.networkCheckConfig()))
                                    || (firstSelection && sourceChosen != settings.hasChosenSource())) {
                                showNotice("检测结果已过期，请按当前网络和节目源重新检测。", "重新检测");
                                return;
                            }
                            if (firstSelection && (recommended >= 0 || activeResult != null && activeResult.rtspOnly)) {
                                activity.switchSource(config.region, activeProvider, activeResult.firstChannel,
                                        activeResult.usedFallback ? config.mode == IptvSettings.STREAM_MODE_UDPXY
                                        ? IptvSettings.STREAM_MODE_LOCAL_PROXY : IptvSettings.STREAM_MODE_UDPXY : config.mode);
                            } else if (activeResult != null && activeResult.rtspOnly && !config.changed && !config.channels.isEmpty()) {
                                IptvChannel target = config.channels.get(0);
                                if (activity.getCurrentChannel() != null) {
                                    for (IptvChannel channel : config.channels)
                                        if (channel.getRawUrl().equals(activity.getCurrentChannel().getRawUrl())) target = channel;
                                }
                                activity.playDetectedChannel(target, config.mode);
                            } else if (recommended >= 0 && !config.changed && activeResult.firstChannel != null) {
                                activity.playDetectedChannel(activeResult.firstChannel,
                                        activeResult.usedFallback ? config.mode == IptvSettings.STREAM_MODE_UDPXY
                                        ? IptvSettings.STREAM_MODE_LOCAL_PROXY : IptvSettings.STREAM_MODE_UDPXY : config.mode);
                            } else if (recommended >= 0 || activeResult != null && activeResult.rtspOnly)
                                activity.stageNetworkSource(config.region, activeProvider);
                            else activity.openSourceChoice(false);
                        })
                        .setNeutralButton(offerWifi ? "打开 Wi-Fi 设置" : "重新检测", (d, w) -> {
                            dialog = null;
                            if (offerWifi) openWifiSettings(); else checkNow(config, false, firstSelection);
                        })
                        .setNegativeButton("关闭", (d, w) -> { dialog = null; }).create();
                dialog.setOnDismissListener(d -> { if (dialog == d) { dialog = null; automaticCheck = false; } });
                NetworkDialogUi.show(activity, dialog);
            });
        });
    }

    SampleResult checkSample(List<IptvChannel> channels, CheckConfig config) {
        if (channels.isEmpty()) return new SampleResult(0, 0, "没有频道，请导入频道列表", "未加载到频道");
        MulticastScannerEngine engine = new MulticastScannerEngine(activity.getApplicationContext(), config.mode, config.proxy);
        engines.add(engine);
        try {
            int received = 0;
            int attempted = 0;
            boolean usedFallback = false;
            IptvChannel firstChannel = null;
            int rtsp = 0;
            StringBuilder details = new StringBuilder();
            String reason = "未收到视频数据，请检查网络或 IPTV 接入。";
            for (IptvChannel channel : channels) {
                if (Thread.currentThread().isInterrupted()) break;
                if (channel.getRawUrl().regionMatches(true, 0, "rtsp://", 0, 7)) {
                    rtsp++;
                    details.append(channel.getDisplayName()).append("：RTSP 需实际播放确认\n");
                    continue;
                }
                MulticastScannerEngine.ChannelCheck checked = engine.checkChannel(channel, CHANNEL_TIMEOUT_MS);
                attempted++;
                if (checked.connected) { received++; usedFallback = checked.usedFallback; firstChannel = channel.copy(); }
                else reason = friendlyReason(checked.detail);
                details.append(channel.getDisplayName()).append("：").append(checked.detail).append("\n");
                if (checked.connected) break;
            }
            if (rtsp > 0 && attempted == 0) reason = "RTSP 需实际播放确认";
            return new SampleResult(attempted, received, reason, details.toString().trim(), usedFallback,
                    firstChannel, rtsp > 0 && attempted == 0);
        } finally { engine.cancel(); engines.remove(engine); }
    }

    static final class SampleResult {
        final int total, received;
        final String reason, detail;
        final boolean usedFallback;
        final IptvChannel firstChannel;
        final boolean rtspOnly;
        SampleResult(int total, int received, String reason, String detail) {
            this(total, received, reason, detail, false);
        }
        SampleResult(int total, int received, String reason, String detail, boolean usedFallback) {
            this(total, received, reason, detail, usedFallback, null, false);
        }
        SampleResult(int total, int received, String reason, String detail, boolean usedFallback,
                     IptvChannel firstChannel, boolean rtspOnly) {
            this.total = total; this.received = received; this.reason = reason; this.detail = detail;
            this.usedFallback = usedFallback;
            this.firstChannel = firstChannel; this.rtspOnly = rtspOnly;
        }
    }

    static List<IptvChannel> sample(List<IptvChannel> channels) {
        List<IptvChannel> result = new ArrayList<>();
        Map<String, IptvChannel> unique = new LinkedHashMap<>();
        for (IptvChannel channel : channels) {
            if (channel != null && channel.getRawUrl() != null && !channel.getRawUrl().trim().isEmpty()) {
                String url = channel.getRawUrl().trim();
                if (!unique.containsKey(url)) unique.put(url, channel);
            }
        }
        List<IptvChannel> candidates = new ArrayList<>(unique.values());
        int count = Math.min(SAMPLE_LIMIT, candidates.size());
        for (int i = 0; i < count; i++) {
            int index = count == 1 ? 0 : i * (candidates.size() - 1) / (count - 1);
            result.add(candidates.get(index).copy());
        }
        return result;
    }

    private static LinearLayout content(Context context) {
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = AdaptiveViews.dp(context, DeviceUi.isTelevision(context) ? 24 : 18);
        root.setPadding(pad, pad, pad, pad);
        return root;
    }

    private static ScrollView scroll(LinearLayout content) {
        ScrollView scroll = new ScrollView(content.getContext());
        scroll.setFillViewport(false);
        scroll.addView(content);
        return scroll;
    }

    private static TextView addText(LinearLayout parent, String text, float size, boolean strong) {
        TextView view = new TextView(parent.getContext());
        view.setText(text);
        view.setTextSize(DeviceUi.isTelevision(parent.getContext()) ? Math.max(size, 18) : size);
        view.setTextColor(androidx.core.content.ContextCompat.getColor(parent.getContext(),
                strong ? R.color.text_primary : R.color.text_secondary));
        if (strong) view.setTypeface(null, android.graphics.Typeface.BOLD);
        view.setPadding(0, AdaptiveViews.dp(parent.getContext(), 4), 0, AdaptiveViews.dp(parent.getContext(), 8));
        parent.addView(view, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return view;
    }

    static String friendlyReason(String detail) {
        String lower = detail.toLowerCase(java.util.Locale.ROOT);
        if (lower.contains("403") || lower.contains("401") || detail.contains("授权")) return "频道访问受限，可能需要授权或当地网络。";
        if (lower.contains("resolve") || lower.contains("dns") || detail.contains("域名")) return "无法解析频道地址，请检查网络。";
        if (detail.contains("补测")) return "所选连接方式和补测方式均未收到数据，请查看详情检查 IPTV 接入和连接设置。";
        if (lower.contains("timed out") || detail.contains("超时")) return "频道连接超时，请稍后重试。";
        if (lower.contains("connect")) return "无法连接频道服务器，请检查网络。";
        if (detail.contains("组播")) return "未收到 IPTV 数据，请检查 IPTV 接入或代理设置。";
        return "未收到视频数据，请查看详情或更换节目源。";
    }

    private static String modeName(int mode) {
        return mode == IptvSettings.STREAM_MODE_UDPXY ? "路由器代理" : mode == IptvSettings.STREAM_MODE_LOCAL_PROXY
                ? "内置代理" : "组播直连";
    }

    static final class CheckConfig {
        final int provider, mode;
        final String region;
        final String proxy;
        final List<IptvChannel> channels;
        final boolean changed;
        CheckConfig(int provider, int mode, String proxy, List<IptvChannel> channels, boolean changed) {
            this("beijing", provider, mode, proxy, channels, changed);
        }
        CheckConfig(String region, int provider, int mode, String proxy, List<IptvChannel> channels, boolean changed) {
            this.region = region;
            this.provider = provider; this.mode = mode; this.proxy = proxy;
            this.channels = channels; this.changed = changed;
        }
        String description() {
            return (provider < 0 ? "尚未选择节目源" : IptvSettings.getIspDisplayName(region, provider))
                    + "\n" + modeName(mode) + (mode == IptvSettings.STREAM_MODE_UDPXY ? " · " + (proxy.isEmpty() ? "未填写地址" : proxy) : "")
                    + (changed ? "\n按当前修改检测，不会保存。" : "\n使用已保存的配置。");
        }
        boolean sameSelection(CheckConfig other) {
            if (other == null || provider != other.provider || mode != other.mode
                    || !region.equals(other.region) || !proxy.equals(other.proxy) || channels.size() != other.channels.size()) return false;
            for (int i = 0; i < channels.size(); i++)
                if (!channels.get(i).getRawUrl().equals(other.channels.get(i).getRawUrl())) return false;
            return true;
        }
    }

    private void cancelCheck() {
        generation++;
        automaticCheck = false;
        if (workers != null) { workers.shutdownNow(); workers = null; }
        if (coordinator != null) { coordinator.shutdownNow(); coordinator = null; }
        for (MulticastScannerEngine engine : engines) engine.cancel();
        engines.clear();
    }

    void stop() {
        resumed = false;
        pendingOpeningFailure = false;
        main.removeCallbacks(networkChanged);
        if (observing) {
            try { connectivity.unregisterNetworkCallback(callback); } catch (RuntimeException ignored) { }
            observing = false;
        }
        cancelCheck();
        if (dialog != null) { dialog.dismiss(); dialog = null; }
    }

    void close() { closed = true; stop(); main.removeCallbacksAndMessages(null); }
}
