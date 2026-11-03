package com.kankan.iptv.ui;

import com.kankan.iptv.model.IptvChannel;
import java.util.List;
import java.util.Locale;

/** Advice follows observed media and protocol, never assumes a router switch is off. */
final class NetworkGuidance {
    private NetworkGuidance() { }

    static boolean multicastOnly(List<IptvChannel> channels) {
        if (channels.isEmpty()) return false;
        for (IptvChannel channel : channels) if (!channel.isMulticastStream()) return false;
        return true;
    }

    static String noMedia(List<IptvChannel> channels, String reason, boolean networkConnected) {
        if (!networkConnected) return "尚未发现已连接的网络。请先连接家庭 Wi-Fi 或有线网络，再重新检测。";
        String detail = reason == null ? "" : reason.toLowerCase(Locale.ROOT);
        if (detail.contains("401") || detail.contains("403") || detail.contains("授权"))
            return "频道访问受限。请确认使用所选地区、运营商的 IPTV 网络；需要账号的频道可导入自己的 M3U。";
        if (detail.contains("dns") || detail.contains("域名") || detail.contains("resolve"))
            return "频道域名暂时无法解析，请检查网络连接后重试。";
        if (multicastOnly(channels)) return "本次组播抽查暂未收到节目数据。\n\n"
                + "1. 确认所选省份与家庭宽带运营商，并已开通 IPTV。\n"
                + "2. 若光猫自带 Wi-Fi，可尝试直连后检测；部分光猫的 Wi-Fi 不提供 IPTV。\n"
                + "3. 若经过自己的路由器，可在路由器开启 IPTV／组播转发后重试。\n\n"
                + "暂未收包也可能与频道地址或接入方式有关，应用无法据此确认路由器开关状态。";
        return "本次抽查暂未确认可读取的节目。可重试、选择其他频道，或导入当地可用的 M3U。";
    }
}
