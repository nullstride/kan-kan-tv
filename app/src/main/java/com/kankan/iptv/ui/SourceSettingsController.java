package com.kankan.iptv.ui;

import android.view.View;
import android.widget.CompoundButton;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.kankan.iptv.R;
import com.kankan.iptv.config.IptvSettings;
import com.kankan.iptv.parser.M3uParser;
import com.kankan.iptv.report.ChannelListShareManager;
import com.kankan.iptv.report.ChannelListShareManager.SharedChannelListItem;
import com.kankan.iptv.repository.ChannelRepository;
import com.kankan.iptv.repository.SourceCatalog;
import java.util.ArrayList;
import java.util.List;

/** Source changes belong to this settings session, never to a nested dialog. */
final class SourceSettingsController {
    private final MainActivity activity;
    private final IptvSettings settings;
    private final ChannelRepository repository;
    private final CustomM3uDialogHelper importer;
    private final View source;
    @Nullable private final TextView sourceValue;
    private final TextView summary;
    @Nullable private final TextView networkSource;
    @Nullable private final TextView networkHeroSource;
    @Nullable private final TextView networkSourceDesc;
    private final View importButton;
    @Nullable private final TextView m3uTitle;
    @Nullable private final TextView exportDesc;
    private final CompoundButton allChannels;
    @Nullable private final View allChannelsRow;
    private final TextView rangeHint;
    private int provider;
    private String region;
    private String pendingContent;
    private String pendingName;
    private Runnable onChange;
    private SharedChannelListItem pendingShared;
    private boolean closed;
    private int shareGeneration;

    SourceSettingsController(MainActivity activity, View view, IptvSettings settings,
                             ChannelRepository repository, CustomM3uDialogHelper importer) {
        this.activity = activity;
        this.settings = settings;
        this.repository = repository;
        this.importer = importer;
        provider = settings.hasChosenSource() ? settings.getIspProvider() : -1;
        region = settings.getSourceRegion();
        pendingShared = repository.getSelectedUploadedChannelSource();
        source = view.findViewById(R.id.btn_settings_source);
        sourceValue = view.findViewById(R.id.tv_channels_source_value);
        summary = view.findViewById(R.id.tv_settings_source_summary);
        networkSource = view.findViewById(R.id.tv_network_source_value);
        networkHeroSource = view.findViewById(R.id.tv_network_hero_source);
        networkSourceDesc = view.findViewById(R.id.tv_network_source_desc);
        importButton = view.findViewById(R.id.btn_settings_import_m3u);
        m3uTitle = view.findViewById(R.id.tv_m3u_title);
        exportDesc = view.findViewById(R.id.tv_export_desc);
        allChannels = view.findViewById(R.id.cb_settings_all_channels);
        allChannelsRow = view.findViewById(R.id.row_all_channels);
        rangeHint = view.findViewById(R.id.tv_settings_channel_range_hint);
        source.setOnClickListener(v -> chooseSource());
        importButton.setOnClickListener(v -> importM3u());
        allChannels.setOnCheckedChangeListener((button, checked) -> refresh());
        refresh();
    }

    boolean hasSourceSelectionChanges() {
        return (provider >= 0 && (!settings.hasChosenSource() || provider != settings.getIspProvider()))
                || (provider >= 0 && provider <= 2 && !region.equals(settings.getSourceRegion()))
                || (provider == IptvSettings.ISP_CUSTOM_M3U && pendingContent != null)
                || (provider == IptvSettings.ISP_USER_UPLOADED_LIST && pendingShared != null
                    && !pendingShared.getSourceKey().equals(settings.getSelectedUploadedSourceKey()));
    }

    boolean hasChanges() {
        return hasSourceSelectionChanges() || allChannels.isChecked() != settings.isIncludeAllRepoChannels();
    }

    String savedSourceDisplayName() {
        if (!settings.hasChosenSource()) return "尚未选择节目源";
        int p = settings.getIspProvider();
        if (p == IptvSettings.ISP_CUSTOM_M3U) return settings.getCustomM3uName();
        if (p == IptvSettings.ISP_USER_UPLOADED_LIST) {
            SharedChannelListItem savedShared = repository.getSelectedUploadedChannelSource();
            return savedShared == null ? "共享频道列表" : savedShared.getDisplayName();
        }
        return IptvSettings.getIspDisplayName(settings.getSourceRegion(), p);
    }

    String draftSourceDisplayName() {
        if (provider < 0) return "尚未选择节目源";
        if (provider == IptvSettings.ISP_CUSTOM_M3U) {
            return pendingContent != null ? pendingName : settings.getCustomM3uName();
        }
        if (provider == IptvSettings.ISP_USER_UPLOADED_LIST) {
            return pendingShared == null ? "共享频道列表" : pendingShared.getDisplayName();
        }
        return IptvSettings.getIspDisplayName(region, provider);
    }

    void discardPending() {
        provider = settings.hasChosenSource() ? settings.getIspProvider() : -1;
        region = settings.getSourceRegion();
        pendingContent = null;
        pendingName = null;
        pendingShared = repository.getSelectedUploadedChannelSource();
        allChannels.setChecked(settings.isIncludeAllRepoChannels());
        refresh();
    }

    void setOnChangeListener(Runnable listener) {
        onChange = listener;
    }

    void refresh() {
        String name = draftSourceDisplayName();
        boolean changed = hasSourceSelectionChanges();
        int count = preview().size();
        boolean isTv = DeviceUi.isTelevision(activity);

        if (sourceValue != null) {
            sourceValue.setText(provider < 0 ? "请选择节目源" : name);
            sourceValue.setTextColor(androidx.core.content.ContextCompat.getColor(activity,
                    changed ? R.color.settings_link : R.color.settings_secondary_label));
        } else if (source instanceof TextView) {
            ((TextView) source).setText(provider < 0 ? "请选择省份与运营商  ›" : name + "  ›");
        }

        if (m3uTitle != null) {
            m3uTitle.setText(pendingContent != null || repository.hasCustomUploadedM3u()
                    ? "查看检测结果 / 重新导入 M3U" : "导入自定义 M3U 列表");
        } else if (importButton instanceof TextView) {
            ((TextView) importButton).setText(pendingContent != null || repository.hasCustomUploadedM3u()
                    ? "查看检测结果 / 重新导入 M3U" : "导入 M3U");
        }

        summary.setText(provider < 0
                ? "尚未选择节目源，保存其他设置不会开始播放。"
                : (hasChanges() ? "待应用：" : "当前：") + name + " · 约 " + count + " 个频道 · 保存并应用后刷新主频道表");

        if (networkSource != null) {
            networkSource.setText(provider < 0 ? "尚未选择节目源" : name);
            networkSource.setTextColor(androidx.core.content.ContextCompat.getColor(activity,
                    changed ? R.color.settings_link : R.color.settings_secondary_label));
        }
        if (networkHeroSource != null) {
            networkHeroSource.setText(provider < 0 ? "尚未选择节目源" : name);
        }
        if (networkSourceDesc != null) {
            String actionHint = isTv ? "按 OK 更换地区或运营商" : "点击可更换地区或运营商";
            networkSourceDesc.setText(provider < 0 ? actionHint : "约 " + count + " 个频道 · " + actionHint);
        }
        if (exportDesc != null) {
            exportDesc.setText("导出正在使用的「" + savedSourceDisplayName() + "」（不含未保存修改）");
        }

        boolean rangeEnabled = provider >= 0 && repository.isBuiltInChannelRangeAvailable(region, provider);
        allChannels.setEnabled(rangeEnabled);
        allChannels.setAlpha(rangeEnabled ? 1f : 0.44f);
        if (allChannelsRow != null) {
            allChannelsRow.setEnabled(rangeEnabled);
            allChannelsRow.setFocusable(rangeEnabled);
            allChannelsRow.setAlpha(rangeEnabled ? 1f : 0.44f);
        }
        rangeHint.setVisibility(View.VISIBLE);
        rangeHint.setText(provider < 0
                ? "选择节目源后可设置频道范围。"
                : rangeEnabled
                ? "关闭时仅显示高清精选台；开启后补充标清及历史备用频道。"
                : provider == IptvSettings.ISP_CUSTOM_M3U
                ? "自定义列表直接按你导入的文件内容加载，无需切换范围。"
                : provider == IptvSettings.ISP_USER_UPLOADED_LIST
                ? "共享列表按原清单加载，不区分精选与标清。"
                : !SourceCatalog.BEIJING.equals(region)
                ? SourceCatalog.regionName(region) + "离线清单为单一标准列表，暂不区分标清范围。"
                : provider == IptvSettings.ISP_BEIJING_TELECOM
                ? "北京电信内置源默认提供完整频道列表，无需额外开启。"
                : "当前使用已保存列表，按列表内容加载。");
        if (onChange != null) onChange.run();
    }

    int selectedProvider() { return provider; }
    String selectedRegion() { return region; }

    java.util.List<com.kankan.iptv.model.IptvChannel> preview() {
        if (provider < 0) return java.util.Collections.emptyList();
        if (provider == IptvSettings.ISP_USER_UPLOADED_LIST) {
            return pendingShared == null ? java.util.Collections.emptyList()
                    : M3uParser.inspectAndParse(pendingShared.m3uContent, pendingShared.fileName).channels;
        }
        if (provider == IptvSettings.ISP_CUSTOM_M3U && pendingContent != null) {
            return M3uParser.inspectAndParse(pendingContent, pendingName).channels;
        }
        return repository.previewChannels(region, provider, allChannels.isChecked());
    }

    void stageProvider(int selected) {
        shareGeneration++;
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

    void chooseSource() { chooseSource(region); }

    private int[] choicesForRegion(String choosingRegion) {
        return SourceCatalog.BEIJING.equals(choosingRegion) ? new int[]{0, 1, 2, 3, 4} : new int[]{0, 1, 2, 4};
    }

    private List<SettingsSheetUi.Option> buildSourceOptions(String choosingRegion) {
        int[] choices = choicesForRegion(choosingRegion);
        List<SettingsSheetUi.Option> list = new ArrayList<>(choices.length);
        for (int choice : choices) {
            String title = IptvSettings.getIspDisplayName(choosingRegion, choice);
            int count = choice <= 2 ? repository.getSourceCatalog().channelCount(choosingRegion, choice) : 1;
            boolean enabled = count > 0;
            String desc;
            if (!enabled) {
                desc = "该省此运营商暂未收录内置源，可导入自定义 M3U";
            } else if (choice == IptvSettings.ISP_ALL_MERGED) {
                desc = "同时汇总北京联通、移动与电信内置清单";
            } else if (choice == IptvSettings.ISP_CUSTOM_M3U) {
                String custom = pendingContent != null ? pendingName : settings.getCustomM3uName();
                desc = (pendingContent != null || repository.hasCustomUploadedM3u())
                        ? "已载入：" + custom : "导入本地 M3U 文件或粘贴列表文本";
            } else {
                desc = "内置约 " + count + " 个频道";
            }
            boolean selected = choice == IptvSettings.ISP_CUSTOM_M3U
                    ? provider == IptvSettings.ISP_CUSTOM_M3U
                    : (choosingRegion.equals(region) && provider == choice);
            list.add(new SettingsSheetUi.Option(title, null, null, desc, selected, enabled));
        }
        return list;
    }

    void chooseSource(String choosingRegion) {
        SettingsSheetUi.showSourceSheet(
                activity,
                choosingRegion,
                this::buildSourceOptions,
                (pickedRegion, index) -> {
                    int[] choices = choicesForRegion(pickedRegion);
                    if (index < 0 || index >= choices.length) return;
                    int selectedProvider = choices[index];
                    if (selectedProvider == IptvSettings.ISP_CUSTOM_M3U
                            && pendingContent == null && !repository.hasCustomUploadedM3u()) {
                        importM3u();
                    } else {
                        region = selectedProvider == IptvSettings.ISP_ALL_MERGED ? SourceCatalog.BEIJING : pickedRegion;
                        provider = selectedProvider;
                        refresh();
                        source.requestFocus();
                    }
                },
                () -> SourceRegionPicker.show(activity, choosingRegion, this::chooseSource),
                source::requestFocus);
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

    void close() { closed = true; shareGeneration++; }

    void stageShared(SharedChannelListItem item) {
        if (closed || item == null || !item.hasM3uContent()) return;
        pendingShared = item;
        provider = IptvSettings.ISP_USER_UPLOADED_LIST;
        refresh();
        source.requestFocus();
    }

    void browseSharedSources() {
        if (closed) return;
        final int generation = ++shareGeneration;
        ChannelListShareManager manager = ChannelListShareManager.getInstance(activity);
        AlertDialog loading = new MaterialAlertDialogBuilder(activity)
                .setTitle("共享频道列表").setMessage("正在从上游公共服务器获取列表…")
                .setNegativeButton("取消", (d, w) -> shareGeneration++).create();
        loading.setOnCancelListener(d -> shareGeneration++);
        NetworkDialogUi.show(activity, loading);
        manager.fetchUploadedChannelListsAsync(new ChannelListShareManager.FetchListCallback() {
            @Override public void onChannelListsFetched(java.util.List<SharedChannelListItem> items) {
                if (closed || generation != shareGeneration) return;
                loading.dismiss();
                showSharedSources(manager, items, generation);
            }
            @Override public void onFailure(int status, String error) {
                if (closed || generation != shareGeneration) return;
                loading.dismiss();
                java.util.List<SharedChannelListItem> cached = repository.getUploadedChannelSources();
                if (!cached.isEmpty()) showSharedSources(manager, cached, generation);
                else NetworkDialogUi.show(activity, new MaterialAlertDialogBuilder(activity)
                        .setTitle("暂时无法获取共享列表").setMessage("请检查网络后重试。当前节目源保持原样。")
                        .setPositiveButton("返回", null).create());
            }
        });
    }

    private void showSharedSources(ChannelListShareManager manager, java.util.List<SharedChannelListItem> items,
                                   int generation) {
        if (items.isEmpty()) {
            Toast.makeText(activity, "暂无共享频道列表", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] labels = new String[items.size()];
        for (int i = 0; i < labels.length; i++) labels[i] = items.get(i).getDisplayName();
        AlertDialog picker = new MaterialAlertDialogBuilder(activity).setTitle("选择共享频道列表")
                .setItems(labels, (d, which) -> {
                    SharedChannelListItem selected = items.get(which);
                    if (selected.hasM3uContent()) stageShared(selected);
                    else manager.fetchUploadedChannelListDetailAsync(selected.id, new ChannelListShareManager.FetchDetailCallback() {
                        @Override public void onChannelListDetailFetched(SharedChannelListItem item) {
                            if (!closed && generation == shareGeneration) stageShared(item);
                        }
                        @Override public void onFailure(int status, String error) {
                            if (!closed && generation == shareGeneration)
                                Toast.makeText(activity, "列表加载失败，当前节目源保持原样", Toast.LENGTH_LONG).show();
                        }
                    });
                }).setNegativeButton("取消", null).create();
        NetworkDialogUi.show(activity, picker);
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
        if (provider == IptvSettings.ISP_USER_UPLOADED_LIST) {
            if (pendingShared == null || !repository.selectUploadedChannelSource(pendingShared)) return false;
            settings.setIncludeAllRepoChannels(allChannels.isChecked());
            return true;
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
