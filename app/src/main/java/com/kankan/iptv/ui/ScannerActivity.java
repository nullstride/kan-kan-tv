package com.kankan.iptv.ui;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.kankan.iptv.R;
import com.kankan.iptv.config.IptvSettings;
import com.kankan.iptv.model.IptvChannel;
import com.kankan.iptv.repository.ChannelRepository;
import com.kankan.iptv.scanner.MulticastScannerEngine;
import com.kankan.iptv.scanner.ScanStatistics;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import com.kankan.iptv.parser.M3uParser;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 组播地址动态扫描与 check_iptv_m3u.sh 脚本巡检界面
 * 扫描完成后提供两个选项：
 * 1. 保存到本地：存储为本地的 .m3u 文件；
 * 2. 立即应用：将扫描后的结果替换掉默认使用的 M3U 内容，并刷新频道列表。
 */
public class ScannerActivity extends AppCompatActivity {

    private RadioGroup rgScanMode;
    private EditText etScanSubnet;
    private EditText etScanStart;
    private EditText etScanEnd;
    private EditText etScanUdpxy;
    private EditText etScanTimeout;
    private CheckBox cbFullPortScan;
    private Button btnStartScan;
    private Button btnStopScan;
    private TextView tvProgressLabel;
    private ProgressBar pbProgress;
    private TextView tvStatsSummary;
    private ScrollView svLog;
    private TextView tvConsoleLog;

    private IptvSettings settings;
    private ChannelRepository repository;
    private MulticastScannerEngine scannerEngine;
    private CustomM3uDialogHelper customM3uDialogHelper;
    private ChannelListUploadDialogHelper uploadDialogHelper;
    private ScanStatistics lastStats;
    private List<IptvChannel> lastScannedChannels;
    private AlertDialog lastCompletionDialog;
    private boolean logScrollBarEnabled = false;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final StringBuilder logBuffer = new StringBuilder();
    private Runnable showPhoneResults;
    private Button phoneResultActions;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (DeviceUi.isPhone(this)) PhoneWindow.configure(getWindow());
        setContentView(R.layout.activity_scanner);

        settings = new IptvSettings(this);
        repository = ChannelRepository.getInstance(this);
        scannerEngine = new MulticastScannerEngine(this);
        uploadDialogHelper = new ChannelListUploadDialogHelper(this, (uploadSettings, response) -> {
            String logMsg = String.format(Locale.US,
                    "[UPLOAD] 已将频道列表上传至服务器: %s (%s-%s-%s-%s, 共 %d 个频道)",
                    response.fileName, uploadSettings.province, uploadSettings.city,
                    uploadSettings.ispType, uploadSettings.channelType, response.channelCount);
            appendConsoleLog(logMsg);
            tvProgressLabel.setText("已上传至服务器: " + response.fileName);
        });
        customM3uDialogHelper = new CustomM3uDialogHelper(this, (report, switchedToCustomIsp) -> {
            etScanSubnet.setText(settings.getScanSubnet());
            rgScanMode.check(R.id.rb_mode_check_playlist);
            appendConsoleLog("----------------------------------------");
            appendConsoleLog(report.toSummaryText());
            appendConsoleLog("[IMPORT] 已导入自定义 M3U (" + report.sourceName + ")，可点击「开始动态扫描」对全部频道执行 check_iptv_m3u.sh 巡检。");
            tvProgressLabel.setText(String.format(Locale.US,
                    "已导入 %s (%d 频道)，按[OK]或[绿键]启动频道流巡检",
                    report.sourceName, report.validChannelCount));
        });

        bindViews();
        applyDeviceLayout();
        if (DeviceUi.isPhone(this)) PhoneWindow.page(findViewById(R.id.scanner_root));

        // 默认将遥控器焦点放在「开始动态扫描」按钮上，按 OK 键即可直接开扫
        btnStartScan.post(() -> btnStartScan.requestFocus());
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && DeviceUi.isPhone(this)) PhoneWindow.configure(getWindow());
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (customM3uDialogHelper != null) {
            customM3uDialogHelper.handleActivityResult(requestCode, resultCode, data);
        }
    }

    private void bindViews() {
        rgScanMode = findViewById(R.id.rg_scan_mode);
        etScanSubnet = findViewById(R.id.et_scan_subnet);
        etScanStart = findViewById(R.id.et_scan_start);
        etScanEnd = findViewById(R.id.et_scan_end);
        etScanUdpxy = findViewById(R.id.et_scan_udpxy);
        etScanTimeout = findViewById(R.id.et_scan_timeout);
        cbFullPortScan = findViewById(R.id.cb_full_port_scan);
        btnStartScan = findViewById(R.id.btn_start_scan);
        btnStopScan = findViewById(R.id.btn_stop_scan);
        tvProgressLabel = findViewById(R.id.tv_scan_progress_label);
        pbProgress = findViewById(R.id.pb_scan_progress);
        tvStatsSummary = findViewById(R.id.tv_scan_stats_summary);
        svLog = findViewById(R.id.sv_scan_log);
        tvConsoleLog = findViewById(R.id.tv_scan_console_log);

        etScanSubnet.setText(settings.getScanSubnet());
        etScanStart.setText(String.valueOf(settings.getScanStartHost()));
        etScanEnd.setText(String.valueOf(settings.getScanEndHost()));
        etScanUdpxy.setText(settings.getUdpxyAddress());
        etScanTimeout.setText(String.valueOf(settings.getScanTimeoutMs()));

        findViewById(R.id.btn_scanner_back).setOnClickListener(v -> finish());
        findViewById(R.id.btn_export_m3u).setOnClickListener(v -> showExportSummaryDialog());
        findViewById(R.id.btn_export_m3u).setOnLongClickListener(v -> {
            showScanCompletedOptionsDialog(getTargetChannelsForAction(), lastStats);
            return true;
        });
        findViewById(R.id.btn_upload_server_m3u).setOnClickListener(v ->
                showUploadScanResultsDialog(getTargetChannelsForAction()));

        btnStartScan.setOnClickListener(v -> startScanning());
        btnStopScan.setOnClickListener(v -> stopScanningByUser());

        View.OnFocusChangeListener focusScale = (v, hasFocus) -> {
            v.animate().scaleX(hasFocus ? 1.06f : 1.0f).scaleY(hasFocus ? 1.06f : 1.0f).setDuration(120).start();
            v.setSelected(hasFocus);
        };
        int[] scannerFocusableIds = {
                R.id.btn_scanner_back,
                R.id.btn_export_m3u,
                R.id.btn_upload_server_m3u,
                R.id.btn_start_scan,
                R.id.btn_stop_scan,
                R.id.rb_mode_dynamic_subnet,
                R.id.rb_mode_check_playlist,
                R.id.rb_mode_shell_script,
                R.id.cb_full_port_scan
        };
        for (int id : scannerFocusableIds) {
            View v = findViewById(id);
            if (v != null) {
                v.setOnFocusChangeListener(focusScale);
            }
        }
        LiquidGlassSwitchDrawables.installOnCheckBox(cbFullPortScan, DeviceUi.isTelevision(this));
    }

    private void applyDeviceLayout() {
        if (!DeviceUi.isPhone(this)) return;
        LinearLayout root = findViewById(R.id.scanner_root);
        root.setPadding(0, 0, 0, 0);
        ViewGroup topBar = findViewById(R.id.scanner_top_bar);
        topBar.setBackgroundColor(getResources().getColor(R.color.settings_bar));
        topBar.setPadding(dp(18), 0, dp(18), 0);
        AdaptiveViews.height(topBar, 54);
        Button backBtn = findViewById(R.id.btn_scanner_back);
        backBtn.setText("返回");
        PhoneSettingsUi.back(backBtn, "返回播放");
        backBtn.setTextSize(13);
        backBtn.setTextColor(getResources().getColor(R.color.settings_label));
        AdaptiveViews.height(backBtn, 36);
        Button exportBtn = findViewById(R.id.btn_export_m3u);
        AdaptiveViews.compactButton(exportBtn, "导出");
        AdaptiveViews.height(exportBtn, 36);
        exportBtn.setMinHeight(0);
        exportBtn.setMinimumHeight(0);
        exportBtn.setBackgroundResource(R.drawable.bg_settings_secondary_button);
        exportBtn.setTextColor(getResources().getColor(R.color.settings_label));
        Button uploadBtn = findViewById(R.id.btn_upload_server_m3u);
        AdaptiveViews.compactButton(uploadBtn, "分享");
        AdaptiveViews.height(uploadBtn, 36);
        uploadBtn.setMinHeight(0);
        uploadBtn.setMinimumHeight(0);
        uploadBtn.setBackgroundResource(R.drawable.bg_settings_secondary_button);
        uploadBtn.setTextColor(getResources().getColor(R.color.settings_label));
        AdaptiveViews.textSize(topBar.getChildAt(1), 16);

        // Segmented pill switcher nestled cleanly inside top bar (matching Settings & M3U)
        LinearLayout tabs = new LinearLayout(this);
        tabs.setBackgroundResource(R.drawable.bg_scanner_tab_track);
        tabs.setGravity(android.view.Gravity.CENTER_VERTICAL);
        tabs.setPadding(dp(3), dp(3), dp(3), dp(3));
        Button parametersTab = AdaptiveViews.action(tabs, R.id.btn_scan_parameters, getString(R.string.scan_parameters));
        Button resultsTab = AdaptiveViews.action(tabs, R.id.btn_scan_results, getString(R.string.scan_results));
        for (Button tab : new Button[]{parametersTab, resultsTab}) {
            tab.setMinWidth(0);
            tab.setMinimumWidth(0);
            tab.setMinHeight(0);
            tab.setMinimumHeight(0);
            tab.setTextSize(12);
            AdaptiveViews.padding(tab, 12, 0);
            tab.setBackgroundResource(R.drawable.bg_segmented_tab_item);
            tab.setTextColor(androidx.appcompat.content.res.AppCompatResources.getColorStateList(
                    this, R.color.settings_category_text));
        }
        tabs.addView(parametersTab, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(30)));
        LinearLayout.LayoutParams resTabLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(30));
        resTabLp.setMarginStart(dp(2));
        tabs.addView(resultsTab, resTabLp);
        LinearLayout.LayoutParams tabsLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36));
        tabsLp.setMarginEnd(dp(10));
        topBar.addView(tabs, 2, tabsLp);

        View topDivider = new View(this);
        topDivider.setBackgroundColor(getResources().getColor(R.color.settings_hairline));
        root.addView(topDivider, 1, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));

        LinearLayout body = findViewById(R.id.scanner_body);
        body.setOrientation(LinearLayout.VERTICAL);
        AdaptiveViews.margin(body, 0, 0, 0, 0);
        body.setPadding(dp(18), dp(10), dp(18), dp(8));
        View params = findViewById(R.id.scanner_params_panel);
        View results = findViewById(R.id.scanner_results_panel);
        params.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        results.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        AdaptiveViews.padding(params, 14, 12);
        AdaptiveViews.padding(results, 14, 12);
        Runnable showParameters = () -> {
            params.setVisibility(View.VISIBLE);
            results.setVisibility(View.GONE);
            parametersTab.setSelected(true);
            resultsTab.setSelected(false);
        };
        showPhoneResults = () -> {
            params.setVisibility(View.GONE);
            results.setVisibility(View.VISIBLE);
            parametersTab.setSelected(false);
            resultsTab.setSelected(true);
        };
        parametersTab.setOnClickListener(v -> showParameters.run());
        resultsTab.setOnClickListener(v -> showPhoneResults.run());

        // Full-bleed Settings-matched bottom action footer
        LinearLayout scanActions = (LinearLayout) btnStartScan.getParent();
        scanActions.setId(R.id.scanner_phone_footer);
        scanActions.setBackgroundColor(getResources().getColor(R.color.settings_bar));
        scanActions.setGravity(android.view.Gravity.CENTER_VERTICAL);
        scanActions.setPadding(dp(18), 0, dp(18), 0);
        AdaptiveViews.move(scanActions, root, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));
        AdaptiveViews.margin(scanActions, 0, 0, 0, 0);

        phoneResultActions = AdaptiveViews.action(scanActions, R.id.btn_scan_result_actions,
                getString(R.string.scan_result_actions));
        phoneResultActions.setText("应用结果");
        phoneResultActions.setEnabled(false);
        phoneResultActions.setMinHeight(0);
        phoneResultActions.setMinimumHeight(0);
        phoneResultActions.setBackgroundResource(R.drawable.bg_settings_secondary_button);
        phoneResultActions.setTextColor(androidx.appcompat.content.res.AppCompatResources.getColorStateList(
                this, R.color.settings_control_text));
        phoneResultActions.setTextSize(12);
        AdaptiveViews.padding(phoneResultActions, 12, 0);
        phoneResultActions.setOnClickListener(v -> showScanCompletedOptionsDialog(lastScannedChannels, lastStats));
        LinearLayout.LayoutParams applyLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36));
        applyLp.setMarginEnd(dp(8));
        scanActions.addView(phoneResultActions, 0, applyLp);

        AdaptiveViews.move(tvProgressLabel, scanActions, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        scanActions.removeView(tvProgressLabel);
        scanActions.addView(tvProgressLabel, 0);
        tvProgressLabel.setText("未开始");
        tvProgressLabel.setTextColor(getResources().getColor(R.color.settings_secondary_label));

        AdaptiveViews.move(pbProgress, root, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(3)));
        root.removeView(pbProgress);
        root.addView(pbProgress, root.indexOfChild(scanActions));
        View footerDivider = new View(this);
        footerDivider.setBackgroundColor(getResources().getColor(R.color.settings_hairline));
        root.addView(footerDivider, root.indexOfChild(scanActions),
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));

        AdaptiveScannerFields.install((ScrollView) params, rgScanMode, cbFullPortScan,
                etScanSubnet, etScanUdpxy, etScanStart, etScanEnd, etScanTimeout);

        AdaptiveViews.compactButton(btnStartScan, "开始扫描");
        AdaptiveViews.height(btnStartScan, 36);
        btnStartScan.setMinHeight(0);
        btnStartScan.setMinimumHeight(0);
        btnStartScan.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)));
        btnStartScan.setBackgroundResource(R.drawable.bg_settings_save);
        btnStartScan.setTextColor(androidx.appcompat.content.res.AppCompatResources.getColorStateList(
                this, R.color.settings_save_text));
        AdaptiveViews.padding(btnStartScan, 16, 0);

        AdaptiveViews.compactButton(btnStopScan, "停止");
        AdaptiveViews.height(btnStopScan, 36);
        btnStopScan.setMinHeight(0);
        btnStopScan.setMinimumHeight(0);
        btnStopScan.setBackgroundResource(R.drawable.bg_settings_secondary_button);
        btnStopScan.setTextColor(androidx.appcompat.content.res.AppCompatResources.getColorStateList(
                this, R.color.settings_control_text));
        AdaptiveViews.padding(btnStopScan, 12, 0);

        tvProgressLabel.setTextSize(12);
        tvProgressLabel.setMaxLines(2);
        tvProgressLabel.setEllipsize(android.text.TextUtils.TruncateAt.END);
        tvStatsSummary.setTextSize(11.5f);
        AdaptiveViews.padding(tvStatsSummary, 10, 8);
        AdaptiveViews.margin(tvStatsSummary, 0, 2, 0, 0);
        AdaptiveViews.margin(svLog, 0, 8, 0, 0);
        tvConsoleLog.setTextSize(10.5f);
        showParameters.run();
    }

    private int dp(int value) { return AdaptiveViews.dp(this, value); }

    public boolean isLogPreviewScrollBarEnabled() {
        return logScrollBarEnabled && svLog != null && svLog.isVerticalScrollBarEnabled();
    }

    private void setLogPreviewScrollBarEnabled(boolean enabled) {
        logScrollBarEnabled = enabled;
        if (svLog == null) {
            return;
        }
        svLog.setVerticalScrollBarEnabled(enabled);
        svLog.setHorizontalScrollBarEnabled(false);
        svLog.setScrollbarFadingEnabled(!enabled);
        svLog.invalidate();
    }

    private void setupLogPreviewScrollBarBehavior() {
        if (svLog == null) {
            return;
        }
        setLogPreviewScrollBarEnabled(false);
        svLog.setOnFocusChangeListener((v, hasFocus) -> {
            v.setSelected(hasFocus);
            // 选中成为焦点或失去焦点时默认不启用 scrollbar，只有成为焦点后再次按 OK 键才启用 scrollbar
            setLogPreviewScrollBarEnabled(false);
        });
        svLog.setOnKeyListener((v, keyCode, event) -> {
            if (!svLog.hasFocus()) {
                return false;
            }
            boolean isOkKey = (keyCode == KeyEvent.KEYCODE_DPAD_CENTER
                    || keyCode == KeyEvent.KEYCODE_ENTER
                    || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER);
            if (isOkKey) {
                if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                    if (!logScrollBarEnabled) {
                        setLogPreviewScrollBarEnabled(true);
                    }
                }
                return true;
            }
            if (!logScrollBarEnabled) {
                if (keyCode == KeyEvent.KEYCODE_DPAD_UP
                        || keyCode == KeyEvent.KEYCODE_DPAD_DOWN
                        || keyCode == KeyEvent.KEYCODE_DPAD_LEFT
                        || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    if (event.getAction() == KeyEvent.ACTION_DOWN) {
                        int dir = keyCode == KeyEvent.KEYCODE_DPAD_UP ? View.FOCUS_UP
                                : (keyCode == KeyEvent.KEYCODE_DPAD_DOWN ? View.FOCUS_DOWN
                                : (keyCode == KeyEvent.KEYCODE_DPAD_LEFT ? View.FOCUS_LEFT : View.FOCUS_RIGHT));
                        View next = v.focusSearch(dir);
                        if (next != null && next != v) {
                            next.requestFocus();
                        }
                    }
                    return true;
                }
                return false;
            }
            if (keyCode == KeyEvent.KEYCODE_BACK) {
                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    setLogPreviewScrollBarEnabled(false);
                }
                return true;
            }
            return false;
        });
    }

    private List<IptvChannel> getTargetChannelsForAction() {
        if (lastScannedChannels != null && !lastScannedChannels.isEmpty()) {
            return lastScannedChannels;
        }
        return repository.getAllChannels();
    }

    private void stopScanningByUser() {
        scannerEngine.cancel();
        btnStartScan.setEnabled(true);
        btnStopScan.setEnabled(false);
        btnStartScan.requestFocus();
        appendConsoleLog("[USER] 已停止当前扫描任务。");
    }

    private void startScanning() {
        String subnet = etScanSubnet.getText().toString().trim();
        int startHost = parseIntSafe(etScanStart.getText().toString(), 1);
        int endHost = parseIntSafe(etScanEnd.getText().toString(), 254);
        String udpxy = etScanUdpxy.getText().toString().trim();
        int timeoutMs = parseIntSafe(etScanTimeout.getText().toString(), 1500);
        boolean fullPort = cbFullPortScan.isChecked();

        settings.setScanSubnet(subnet);
        settings.setScanStartHost(startHost);
        settings.setScanEndHost(endHost);
        settings.setUdpxyAddress(udpxy);
        settings.setScanTimeoutMs(timeoutMs);

        int checkedId = rgScanMode.getCheckedRadioButtonId();
        int mode;
        if (checkedId == R.id.rb_mode_check_playlist) {
            mode = MulticastScannerEngine.MODE_CHECK_PLAYLIST;
        } else if (checkedId == R.id.rb_mode_shell_script) {
            mode = MulticastScannerEngine.MODE_SHELL_SCRIPT;
        } else {
            mode = MulticastScannerEngine.MODE_DYNAMIC_SUBNET_SCAN;
        }

        logBuffer.setLength(0);
        tvConsoleLog.setText("");
        pbProgress.setProgress(0);
        btnStartScan.setEnabled(false);
        btnStopScan.setEnabled(true);
        btnStopScan.requestFocus();

        if (showPhoneResults != null) showPhoneResults.run();

        scannerEngine.startScan(mode, subnet, startHost, endHost, fullPort, timeoutMs,
                new MulticastScannerEngine.ScanCallback() {
                    @Override
                    public void onLogLine(String line) {
                        mainHandler.post(() -> appendConsoleLog(line));
                    }

                    @Override
                    public void onProgress(int current, int total, String currentTarget, ScanStatistics stats) {
                        mainHandler.post(() -> {
                            int pct = total > 0 ? (current * 100 / total) : 0;
                            pbProgress.setProgress(pct);
                            tvProgressLabel.setText(String.format(Locale.US,
                                    "进度: %d / %d (%d%%)  —  %s", current, total, pct, currentTarget));
                            tvStatsSummary.setText(stats.toSummaryText());
                        });
                    }

                    @Override
                    public void onChannelProbed(IptvChannel channel) {
                    }

                    @Override
                    public void onCompleted(List<IptvChannel> resultChannels, ScanStatistics stats) {
                        mainHandler.post(() -> handleScanCompleted(resultChannels, stats));
                    }

                    @Override
                    public void onError(String message) {
                        mainHandler.post(() -> {
                            btnStartScan.setEnabled(true);
                            btnStopScan.setEnabled(false);
                            btnStartScan.requestFocus();
                            appendConsoleLog("[ERROR] " + message);
                            Toast.makeText(ScannerActivity.this, message, Toast.LENGTH_LONG).show();
                        });
                    }
                });
    }

    /**
     * 扫描完成后的处理入口：弹出对话框给用户提供「保存到本地」与「立即应用」两个选项
     */
    public void handleScanCompleted(List<IptvChannel> resultChannels, @Nullable ScanStatistics stats) {
        this.lastStats = stats;
        this.lastScannedChannels = resultChannels != null ? new ArrayList<>(resultChannels) : new ArrayList<>();
        if (phoneResultActions != null) phoneResultActions.setEnabled(true);
        if (showPhoneResults != null) showPhoneResults.run();
        btnStartScan.setEnabled(true);
        btnStopScan.setEnabled(false);
        btnStartScan.requestFocus();
        pbProgress.setProgress(100);
        tvProgressLabel.setText("扫描完成，可应用为当前节目源或仅导出结果。原内置节目源仍可在设置中选择。");
        if (stats != null) {
            tvStatsSummary.setText(stats.toSummaryText());
        }
        showScanCompletedOptionsDialog(this.lastScannedChannels, stats);
    }

    /**
     * 弹出扫描完成后的双选项对话框：
     * 1. 「立即应用」：将扫描后的结果替换掉默认使用的 M3U 内容，应用完后刷新频道列表；
     * 2. 「保存到本地」：存储成本地的 .m3u 文件。
     */
    public void showScanCompletedOptionsDialog(final List<IptvChannel> scannedChannels,
                                               @Nullable ScanStatistics stats) {
        if (isFinishing()) {
            return;
        }
        if (lastCompletionDialog != null && lastCompletionDialog.isShowing()) {
            lastCompletionDialog.dismiss();
        }
        List<IptvChannel> effective = repository.extractEffectiveScannedChannels(scannedChannels);
        StringBuilder msg = new StringBuilder();
        if (stats != null) {
            msg.append(stats.toSummaryText()).append("\n\n");
        }
        msg.append("本次扫描共整理出 ").append(effective.size()).append(" 个有效频道，请选择后续操作：\n\n");
        msg.append("• 应用为节目源：保存本次扫描结果，切换当前列表。可在设置 → 频道管理切回内置源。\n");
        msg.append("• 仅导出：保存结果文件，继续使用原节目源。");

        lastCompletionDialog = new MaterialAlertDialogBuilder(this)
                .setTitle("频道扫描完成")
                .setMessage(msg.toString())
                .setPositiveButton("应用为节目源", null)
                .setNeutralButton("仅导出", null)
                .setNegativeButton("返回结果", null)
                .create();

        lastCompletionDialog.show();
        Button apply = lastCompletionDialog.getButton(AlertDialog.BUTTON_POSITIVE);
        apply.setEnabled(!effective.isEmpty());
        apply.setOnClickListener(v -> {
            try {
                if (applyScanResultsImmediately(scannedChannels) > 0) lastCompletionDialog.dismiss();
            } catch (RuntimeException error) {
                Toast.makeText(this, "保存或应用失败，原节目源保持不变", Toast.LENGTH_LONG).show();
            }
        });

        // 绑定「保存到本地」按钮：点击后立即保存为本地 .m3u 文件，同时保留弹窗以便用户还可继续点击「立即应用」或「上传至服务器」
        Button btnSaveLocal = lastCompletionDialog.getButton(AlertDialog.BUTTON_NEUTRAL);
        if (btnSaveLocal != null) {
            btnSaveLocal.setOnClickListener(v -> saveScanResultsToLocalM3u(scannedChannels));
        }

    }

    /**
     * 弹出扫描结果上传至服务器的设置界面
     */
    public void showUploadScanResultsDialog(List<IptvChannel> scannedChannels) {
        if (uploadDialogHelper == null) {
            uploadDialogHelper = new ChannelListUploadDialogHelper(this, null);
        }
        File lastFile = repository.getLastSavedLocalM3uFile();
        String defaultName = (lastFile != null && !lastFile.getName().isEmpty())
                ? lastFile.getName()
                : "iptv_scanned.m3u";
        uploadDialogHelper.showUploadSettingsDialogForChannels(scannedChannels, defaultName);
    }

    public ChannelListUploadDialogHelper getUploadDialogHelper() {
        return uploadDialogHelper;
    }

    /**
     * 选项一：「保存到本地」—— 将扫描结果存储成本地的 .m3u 文件
     */
    public File saveScanResultsToLocalM3u(List<IptvChannel> scannedChannels) {
        try {
            File savedFile = repository.saveScannedM3uToLocalFile(scannedChannels, null);
            List<IptvChannel> effective = repository.extractEffectiveScannedChannels(scannedChannels);
            String logMsg = String.format(Locale.US,
                    "[SAVE] 已将扫描结果 (%d 个频道) 保存到本地 M3U 文件: %s",
                    effective.size(), savedFile.getAbsolutePath());
            appendConsoleLog(logMsg);
            tvProgressLabel.setText("已保存到本地 M3U: " + savedFile.getAbsolutePath());
            Toast.makeText(this,
                    "已保存到本地 M3U 文件:\n" + savedFile.getAbsolutePath(),
                    Toast.LENGTH_LONG).show();
            return savedFile;
        } catch (Exception e) {
            Toast.makeText(this, "保存到本地失败: " + e.getMessage(), Toast.LENGTH_SHORT).show();
            return null;
        }
    }

    /**
     * 选项二：「立即应用」——
     * 1. 先保存到本地 .m3u 文件；
     * 2. 执行导入本地 .m3u 文件的操作更新频道列表；
     * 3. 跳转到第一个频道播放。
     */
    public int applyScanResultsImmediately(List<IptvChannel> scannedChannels) {
        int appliedCount = repository.applyScannedResultAsDefaultM3u(scannedChannels);
        if (appliedCount <= 0) {
            Toast.makeText(this, "扫描结果中没有可应用的有效频道", Toast.LENGTH_SHORT).show();
            return 0;
        }
        File savedFile = repository.getLastSavedLocalM3uFile();
        String savedPath = savedFile != null ? savedFile.getAbsolutePath() : "";
        String logMsg = String.format(Locale.US,
                "[APPLY] 已先保存到本地 M3U (%s)，并导入该本地文件更新频道列表 (共 %d 个频道)，已跳转到第 1 个频道。",
                savedPath, appliedCount);
        appendConsoleLog(logMsg);
        tvProgressLabel.setText(String.format(Locale.US,
                "已保存并导入本地 M3U (%d 个频道)，已刷新频道列表并跳转到第一个频道",
                appliedCount));
        setResult(RESULT_OK);
        Toast.makeText(this,
                String.format(Locale.US, "已保存并导入本地 M3U (%d 个频道)，正在播放第 1 个频道", appliedCount),
                Toast.LENGTH_LONG).show();
        finish();
        return appliedCount;
    }

    public AlertDialog getLastCompletionDialog() {
        return lastCompletionDialog;
    }

    /**
     * 适配电视遥控器快捷键：
     * - 绿键 (PROG_GREEN) / 播放暂停键：启动或停止组播扫描
     * - 菜单键 (MENU) / 黄键：弹出扫描完成操作选项（立即应用 / 保存到本地）
     * - 蓝键 (PROG_BLUE)：直接保存到本地 M3U 文件
     */
    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            int keyCode = event.getKeyCode();
            if (keyCode == KeyEvent.KEYCODE_PROG_GREEN || keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) {
                if (!btnStartScan.isEnabled()) {
                    stopScanningByUser();
                } else {
                    startScanning();
                }
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_MENU
                    || keyCode == KeyEvent.KEYCODE_PROG_YELLOW
                    || keyCode == KeyEvent.KEYCODE_PROG_BLUE) {
                showExportSummaryDialog();
                return true;
            }
        }
        return super.dispatchKeyEvent(event);
    }

    private void showExportSummaryDialog() {
        PlaylistExporter.show(this, getTargetChannelsForAction(), settings.getUdpxyAddress());
    }

    private void appendConsoleLog(String line) {
        if (logBuffer.length() > 24000) {
            logBuffer.delete(0, 6000);
        }
        logBuffer.append(line).append("\n");
        tvConsoleLog.setText(logBuffer.toString());
        if (!svLog.hasFocus()) {
            svLog.post(() -> svLog.fullScroll(View.FOCUS_DOWN));
        }
    }

    private int parseIntSafe(String val, int fallback) {
        try {
            return Integer.parseInt(val.trim());
        } catch (Exception e) {
            return fallback;
        }
    }

    @Override
    protected void onDestroy() {
        if (scannerEngine != null) {
            scannerEngine.cancel();
        }
        super.onDestroy();
    }
}
