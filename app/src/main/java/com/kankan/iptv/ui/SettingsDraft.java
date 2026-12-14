package com.kankan.iptv.ui;

import android.text.TextUtils;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.kankan.iptv.config.IptvSettings;
import com.kankan.iptv.player.IjkVideoView;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Plain-language settings copy dictionary, udpxy format validator, and unified draft diff calculator.
 * Keeps wording identical across Network / Playback / Channels panels, choice sheets, and diff card.
 */
final class SettingsDraft {
    static final int TAB_NETWORK = 0;
    static final int TAB_PLAYBACK = 1;
    static final int TAB_CHANNELS = 2;

    static final String EXAMPLE_UDPXY = "192.168.2.1:8012";
    private static final Pattern UDPXY_PATTERN = Pattern.compile("^[a-zA-Z0-9.-]+:\\d{2,5}(/.*)?$");

    static final class DiffItem {
        final int tab;
        final String label;
        final String from;
        final String to;

        DiffItem(int tab, String label, String from, String to) {
            this.tab = tab;
            this.label = label;
            this.from = from;
            this.to = to;
        }
    }

    private SettingsDraft() { }

    static String accessModeTitle(int mode) {
        if (mode == IptvSettings.STREAM_MODE_LOCAL_PROXY) return "应用内直收";
        if (mode == IptvSettings.STREAM_MODE_DIRECT_RTP) return "组播直连";
        return "路由器转发";
    }

    static String accessModeTech(int mode) {
        if (mode == IptvSettings.STREAM_MODE_LOCAL_PROXY) return "本机代理";
        if (mode == IptvSettings.STREAM_MODE_DIRECT_RTP) return "RTP / IGMP";
        return "udpxy";
    }

    static String accessModeDesc(int mode) {
        if (mode == IptvSettings.STREAM_MODE_LOCAL_PROXY) {
            return "应用直接接收局域网内的 IPTV 组播；需光猫或路由器已将组播数据送到当前网络。";
        }
        if (mode == IptvSettings.STREAM_MODE_DIRECT_RTP) {
            return "延迟最低，适合有线直连 IPTV 专线且当前网络原生支持 IGMP 协议的环境。";
        }
        return "由路由器或软路由把 IPTV 组播转为 HTTP，手机、平板及无线电视盒子观看最稳定。";
    }

    static String coreTitle(int playerType) {
        if (playerType == IptvSettings.PLAYER_UTV) return "流畅播控引擎";
        if (playerType == IptvSettings.PLAYER_ANDROID_MEDIA) return "系统原生引擎";
        return "默认兼容引擎";
    }

    static String coreTech(int playerType) {
        if (playerType == IptvSettings.PLAYER_UTV) return "UTVPlayer · Exo";
        if (playerType == IptvSettings.PLAYER_ANDROID_MEDIA) return "AndroidMediaPlayer";
        return "IjkMediaPlayer";
    }

    static String coreDesc(int playerType) {
        if (playerType == IptvSettings.PLAYER_UTV) {
            return "基于 ExoPlayer，起播速度与网络抖动恢复更平滑；支持硬件解码。";
        }
        if (playerType == IptvSettings.PLAYER_ANDROID_MEDIA) {
            return "使用设备自带系统播放器，遇到特殊画面或音画异常时可切换作为兜底方案。";
        }
        return "兼容绝大多数运营商直播流与 4K 频道，支持全部硬件解码与音频微调。";
    }

    static String decoderHint(int playerType) {
        if (playerType == IptvSettings.PLAYER_UTV) {
            return "流畅播控引擎支持高清与 4K 硬解；低延迟音频仅适用于默认引擎，你之前的设置已保留。";
        }
        if (playerType == IptvSettings.PLAYER_ANDROID_MEDIA) {
            return "系统原生引擎会自动选择最适合当前设备的解码器，以上开关已锁定并为你保留原偏好。";
        }
        return "默认兼容引擎支持完整硬件加速与低延迟音频控制。";
    }

    static String renderTitle(boolean textureView) {
        return textureView ? "画面兼容" : "性能优先";
    }

    static String renderTech(boolean textureView) {
        return textureView ? "TextureView" : "SurfaceView";
    }

    static String renderDesc(boolean textureView) {
        return textureView
                ? "与界面同层合成，若少数机型出现黑屏、绿屏或画面裁切异常时切换。"
                : "独立硬件视频图层，流畅且省电，4K 直播与电视盒子首选。";
    }

    /** Returns empty string if valid, or a plain-language error message if invalid. */
    @NonNull
    static String validateUdpxy(@Nullable String raw) {
        String trimmed = raw == null ? "" : raw.trim();
        if (trimmed.isEmpty()) {
            return "请输入路由器转发地址，例如 " + EXAMPLE_UDPXY;
        }
        String stripped = trimmed.replaceFirst("(?i)^https?://", "");
        if (!UDPXY_PATTERN.matcher(stripped).matches()) {
            return "格式应为「IP 或域名:端口」，例如 " + EXAMPLE_UDPXY;
        }
        return "";
    }

    static List<DiffItem> computeDiffs(
            IptvSettings saved,
            SourceSettingsController sourceDraft,
            int draftStreamMode,
            String draftUdpxy,
            int draftCore,
            boolean draftH264,
            boolean draftHevc,
            boolean draftOpenSlEs,
            boolean draftTextureView,
            boolean draftIncludeAll,
            boolean draftAutoStart) {
        List<DiffItem> list = new ArrayList<>();
        if (sourceDraft.hasSourceSelectionChanges()) {
            list.add(new DiffItem(TAB_CHANNELS, "节目源",
                    sourceDraft.savedSourceDisplayName(), sourceDraft.draftSourceDisplayName()));
        }
        if (draftStreamMode != saved.getStreamMode()) {
            list.add(new DiffItem(TAB_NETWORK, "接入方式",
                    accessModeTitle(saved.getStreamMode()), accessModeTitle(draftStreamMode)));
        }
        String savedAddr = saved.getUdpxyAddress() == null ? "" : saved.getUdpxyAddress().trim();
        String newAddr = draftUdpxy == null ? "" : draftUdpxy.trim();
        if (!TextUtils.equals(savedAddr, newAddr)) {
            list.add(new DiffItem(TAB_NETWORK, "转发地址",
                    savedAddr.isEmpty() ? "空" : savedAddr, newAddr.isEmpty() ? "空" : newAddr));
        }
        if (draftCore != saved.getPlayerType()) {
            list.add(new DiffItem(TAB_PLAYBACK, "播放引擎",
                    coreTitle(saved.getPlayerType()), coreTitle(draftCore)));
        }
        if (draftH264 != saved.isMediaCodecEnabled()) {
            list.add(new DiffItem(TAB_PLAYBACK, "高清硬件解码",
                    saved.isMediaCodecEnabled() ? "开" : "关", draftH264 ? "开" : "关"));
        }
        if (draftHevc != saved.isMediaCodecHevcEnabled()) {
            list.add(new DiffItem(TAB_PLAYBACK, "4K 超清硬件解码",
                    saved.isMediaCodecHevcEnabled() ? "开" : "关", draftHevc ? "开" : "关"));
        }
        if (draftOpenSlEs != saved.isOpenSlEsEnabled()) {
            list.add(new DiffItem(TAB_PLAYBACK, "低延迟音频",
                    saved.isOpenSlEsEnabled() ? "开" : "关", draftOpenSlEs ? "开" : "关"));
        }
        boolean savedTexture = saved.getRenderViewType() == IjkVideoView.RENDER_TEXTURE_VIEW;
        if (draftTextureView != savedTexture) {
            list.add(new DiffItem(TAB_PLAYBACK, "画面渲染方式",
                    renderTitle(savedTexture), renderTitle(draftTextureView)));
        }
        if (draftIncludeAll != saved.isIncludeAllRepoChannels()) {
            list.add(new DiffItem(TAB_CHANNELS, "标清及历史频道",
                    saved.isIncludeAllRepoChannels() ? "显示" : "仅精选", draftIncludeAll ? "显示" : "仅精选"));
        }
        if (draftAutoStart != saved.isAutoStartOnBoot()) {
            list.add(new DiffItem(TAB_PLAYBACK, "开机自动启动",
                    saved.isAutoStartOnBoot() ? "开" : "关", draftAutoStart ? "开" : "关"));
        }
        return list;
    }
}
