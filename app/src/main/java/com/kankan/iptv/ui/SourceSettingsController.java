package com.kankan.iptv.ui;

import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AlertDialog;
import com.kankan.iptv.R;
import com.kankan.iptv.config.IptvSettings;
import com.kankan.iptv.parser.M3uParser;
import com.kankan.iptv.repository.ChannelRepository;
import com.kankan.iptv.repository.SourceCatalog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/** Source changes belong to this settings session, never to a nested dialog. */
final class SourceSettingsController {
    private final MainActivity activity;
    private final IptvSettings settings;
    private final ChannelRepository repository;
    private final CustomM3uDialogHelper importer;
    private final Button source;
    private final TextView summary;
    private final TextView networkSource;
    private final Button importButton;
    private final CompoundButton allChannels;
    private final TextView rangeHint;
    private int provider;
    private String region;
    private String pendingContent;
    private String pendingName;
    private Runnable onChange;

    SourceSettingsController(MainActivity activity, View view, IptvSettings settings,
                             ChannelRepository repository, CustomM3uDialogHelper importer) {
        this.activity = activity;
        this.settings = settings;
        this.repository = repository;
        this.importer = importer;
        provider = settings.hasChosenSource() ? settings.getIspProvider() : -1;
        region = settings.getSourceRegion();
        source = view.findViewById(R.id.btn_settings_source);
        summary = view.findViewById(R.id.tv_settings_source_summary);
        networkSource = view.findViewById(R.id.tv_network_source_value);
        importButton = view.findViewById(R.id.btn_settings_import_m3u);
        allChannels = view.findViewById(R.id.cb_settings_all_channels);
        rangeHint = view.findViewById(R.id.tv_settings_channel_range_hint);
        source.setOnClickListener(v -> chooseSource());
        view.findViewById(R.id.btn_settings_import_m3u).setOnClickListener(v -> importM3u());
        allChannels.setOnCheckedChangeListener((button, checked) -> refresh());
        refresh();
    }

    boolean hasChanges() {
        return (provider >= 0 && (!settings.hasChosenSource() || provider != settings.getIspProvider()))
                || (provider >= 0 && provider <= 2 && !region.equals(settings.getSourceRegion()))
                || (provider == IptvSettings.ISP_CUSTOM_M3U && pendingContent != null)
                || allChannels.isChecked() != settings.isIncludeAllRepoChannels();
    }

    void setOnChangeListener(Runnable listener) {
        onChange = listener;
    }

    private void refresh() {
        source.setText(provider < 0 ? "请选择省份与运营商  ›" : IptvSettings.getIspDisplayName(region, provider) + "  ›");
        importButton.setText(pendingContent != null || repository.hasCustomUploadedM3u()
                ? "查看检测结果 / 重新导入 M3U" : "导入 M3U");
        int count = provider < 0 ? 0 : provider == IptvSettings.ISP_CUSTOM_M3U && pendingContent != null
                ? M3uParser.inspectAndParse(pendingContent, pendingName).validChannelCount
                : repository.previewChannels(region, provider, allChannels.isChecked()).size();
        String name = provider == IptvSettings.ISP_CUSTOM_M3U
                ? (pendingContent != null ? pendingName : settings.getCustomM3uName())
                : IptvSettings.getIspDisplayName(region, provider);
        summary.setText(provider < 0 ? "尚未选择节目源，保存其他设置不会开始播放。"
                : (hasChanges() ? "待应用：" : "当前：") + name + " · " + count + " 个频道");
        if (networkSource != null) {
            networkSource.setText(provider < 0 ? "尚未选择节目源" : name);
        }
        boolean rangeEnabled = provider >= 0 && repository.isBuiltInChannelRangeAvailable(region, provider);
        allChannels.setEnabled(rangeEnabled);
        allChannels.setAlpha(rangeEnabled ? 1f : 0.45f);
        rangeHint.setText(provider < 0 ? "选择节目源后可设置频道范围。" : rangeEnabled ? "保存后刷新精选或完整频道列表。"
                : provider == IptvSettings.ISP_CUSTOM_M3U ? "自定义源按导入列表加载。"
                : !SourceCatalog.BEIJING.equals(region) ? "按所选地区的离线频道列表加载，播放后确认可用性。"
                : provider == IptvSettings.ISP_BEIJING_TELECOM ? "北京电信源按完整列表加载。"
                : "当前使用已保存列表，按列表内容加载。");
        if (onChange != null) onChange.run();
    }

    int selectedProvider() { return provider; }
    String selectedRegion() { return region; }

    java.util.List<com.kankan.iptv.model.IptvChannel> preview() {
        if (provider < 0) return java.util.Collections.emptyList();
        if (provider == IptvSettings.ISP_CUSTOM_M3U && pendingContent != null)
            return M3uParser.inspectAndParse(pendingContent, pendingName).channels;
        return repository.previewChannels(region, provider, allChannels.isChecked());
    }

    void stageProvider(int selected) {
        if (selected < 0 || selected > IptvSettings.ISP_CUSTOM_M3U) return;
        provider = selected;
        refresh();
        source.requestFocus();
    }

    void stageSource(String selectedRegion, int selected) {
        if (!SourceCatalog.isRegion(selectedRegion)) return;
        region = selectedRegion;
        stageProvider(selected);
    }

    private void chooseSource() { chooseSource(region); }

    private void chooseSource(String choosingRegion) {
        int[] choices = SourceCatalog.BEIJING.equals(choosingRegion) ? new int[]{0,1,2,3,4} : new int[]{0,1,2,4};
        String[] labels = new String[choices.length];
        boolean[] enabled = new boolean[choices.length];
        for (int i = 0; i < choices.length; i++) {
            labels[i] = IptvSettings.getIspDisplayName(choosingRegion, choices[i]);
            int count = choices[i] <= 2 ? repository.getSourceCatalog().channelCount(choosingRegion, choices[i]) : 1;
            enabled[i] = count > 0;
            if (count == 0) labels[i] += " · 暂无内置源";
        }
        android.content.DialogInterface.OnClickListener select = (dialog, which) -> {
            if (!enabled[which]) return;
            int selectedProvider = choices[which];
            dialog.dismiss();
            if (selectedProvider == IptvSettings.ISP_CUSTOM_M3U
                    && pendingContent == null && !repository.hasCustomUploadedM3u()) {
                importM3u();
            } else {
                region = selectedProvider == IptvSettings.ISP_ALL_MERGED ? SourceCatalog.BEIJING : choosingRegion;
                provider = selectedProvider;
                refresh();
                source.requestFocus();
            }
        };
        Runnable chooseRegion = () -> SourceRegionPicker.show(activity, choosingRegion, this::chooseSource);
        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(activity).setTitle("选择节目源")
                .setNeutralButton("省份：" + SourceCatalog.regionName(choosingRegion), (d, w) -> chooseRegion.run());
        ArrayAdapter<String> adapter = new ArrayAdapter<String>(activity, DeviceUi.isPhone(activity)
                ? R.layout.item_phone_settings_source : android.R.layout.simple_list_item_single_choice, labels) {
            @Override public boolean areAllItemsEnabled() { return false; }
            @Override public boolean isEnabled(int position) { return enabled[position]; }
            @Override public View getView(int position, View convertView, ViewGroup parent) {
                View row = super.getView(position, convertView, parent);
                row.setAlpha(enabled[position] ? 1f : .45f);
                if (DeviceUi.isPhone(activity)) PhoneSettingsUi.roundedBackground(row);
                return row;
            }
        };
        int checked = -1;
        if (choosingRegion.equals(region))
            for (int i = 0; i < choices.length; i++) if (choices[i] == provider) checked = i;
        if (DeviceUi.isPhone(activity)) {
            AlertDialog dialog = builder.setSingleChoiceItems(adapter, checked, select).create();
            dialog.setOnDismissListener(d -> source.requestFocus());
            dialog.show();
            PhoneSettingsUi.sourcePicker(activity, dialog, choosingRegion, () -> {
                dialog.dismiss();
                chooseRegion.run();
            });
        } else {
            AlertDialog picker = builder.setSingleChoiceItems(adapter, checked, select)
                    .setNegativeButton("取消", (d, w) -> source.requestFocus()).create();
            picker.setOnDismissListener(d -> source.requestFocus());
            NetworkDialogUi.show(activity, picker);
        }
    }

    void importM3u() {
        String initial = pendingContent != null ? pendingContent : null;
        String name = pendingContent != null ? pendingName : settings.getCustomM3uName();
        String mergeBase = provider < 0 ? "#EXTM3U\n" : provider == IptvSettings.ISP_CUSTOM_M3U && pendingContent != null
                ? pendingContent : M3uParser.toM3uContent(repository.previewChannels(region, provider,
                        allChannels.isChecked()), false, null);
        importer.showStagedDialog(initial, name, mergeBase, (content, fileName, report) -> {
            pendingContent = content;
            pendingName = fileName;
            provider = IptvSettings.ISP_CUSTOM_M3U;
            refresh();
        }, () -> activity.findSettingsImportFocus());
    }

    boolean commit() {
        if (provider < 0) {
            settings.setIncludeAllRepoChannels(allChannels.isChecked());
            return true;
        }
        if (provider != IptvSettings.ISP_CUSTOM_M3U && preview().isEmpty()) {
            Toast.makeText(activity, "此地区暂未加载到频道，请选择其他节目源或导入 M3U。", Toast.LENGTH_LONG).show();
            return false;
        }
        if (!hasChanges()) {
            // Explicitly saving the default source also counts as a user's source choice.
            settings.setSource(region, provider);
            return true;
        }
        int oldProvider = settings.getIspProvider();
        String oldSubnet = settings.getScanSubnet();
        if (provider == IptvSettings.ISP_CUSTOM_M3U && pendingContent != null) {
            M3uParser.M3uInspectionReport report = repository.importCustomM3uContent(pendingContent, pendingName, true);
            if (!report.isValid()) {
                Toast.makeText(activity, report.toSummaryText(), Toast.LENGTH_LONG).show();
                return false;
            }
        } else {
            settings.setSource(region, provider);
            if (oldSubnet.equals(IptvSettings.getDefaultScanSubnetForIsp(oldProvider))) {
                String subnet = IptvSettings.getDefaultScanSubnetForIsp(provider);
                if (!SourceCatalog.BEIJING.equals(region)) {
                    subnet = "";
                    for (com.kankan.iptv.model.IptvChannel channel : preview()) {
                        String ip = channel.getMulticastIp();
                        if (ip != null && ip.contains(".")) { subnet = ip.substring(0, ip.lastIndexOf('.')); break; }
                    }
                }
                if (!subnet.isEmpty()) settings.setScanSubnet(subnet);
            }
        }
        settings.setIncludeAllRepoChannels(allChannels.isChecked());
        if (pendingContent == null || provider != IptvSettings.ISP_CUSTOM_M3U) repository.reloadChannels();
        return true;
    }
}
