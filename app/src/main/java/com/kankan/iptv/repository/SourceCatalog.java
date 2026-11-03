package com.kankan.iptv.repository;

import android.content.Context;
import com.kankan.iptv.model.IptvChannel;
import com.kankan.iptv.parser.M3uParser;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Offline source facts. Beijing remains owned by the existing five M3U assets. */
public final class SourceCatalog {
    public static final String BEIJING = "beijing";
    public static final String[] REGION_IDS = {"beijing","tianjin","hebei","shanxi","neimenggu",
            "liaoning","jilin","heilongjiang","shanghai","jiangsu","zhejiang","anhui","fujian",
            "jiangxi","shandong","henan","hubei","hunan","guangdong","guangxi","hainan",
            "chongqing","sichuan","guizhou","yunnan","xizang","shaanxi","gansu","qinghai","ningxia","xinjiang"};
    public static final String[] REGION_NAMES = {"北京","天津","河北","山西","内蒙古","辽宁","吉林","黑龙江",
            "上海","江苏","浙江","安徽","福建","江西","山东","河南","湖北","湖南","广东","广西","海南",
            "重庆","四川","贵州","云南","西藏","陕西","甘肃","青海","宁夏","新疆"};
    private final Context context;
    private final Map<String, JSONObject> profiles = new HashMap<>();
    private final Map<String, List<IptvChannel>> loaded = new HashMap<>();

    public SourceCatalog(Context context) {
        this.context = context.getApplicationContext();
        try {
            JSONObject catalog = new JSONObject(read("regional/catalog.json"));
            if (catalog.optInt("schema") != 1) return;
            JSONArray regions = catalog.getJSONArray("regions");
            for (int i = 0; i < regions.length(); i++) {
                JSONObject region = regions.getJSONObject(i);
                if (!isRegion(region.optString("id"))) continue;
                JSONArray operators = region.getJSONArray("operators");
                for (int j = 0; j < operators.length(); j++) {
                    JSONObject profile = operators.getJSONObject(j);
                    profiles.put(region.getString("id") + ":" + profile.getInt("provider"), profile);
                }
            }
        } catch (Exception ignored) { /* A damaged catalog offers import, never a different region. */ }
    }

    public static boolean isRegion(String id) {
        for (String region : REGION_IDS) if (region.equals(id)) return true;
        return false;
    }

    public static String regionName(String id) {
        for (int i = 0; i < REGION_IDS.length; i++) if (REGION_IDS[i].equals(id)) return REGION_NAMES[i];
        return "未支持地区";
    }

    public int channelCount(String region, int provider) {
        JSONObject profile = profiles.get(region + ":" + provider);
        return profile != null ? profile.optInt("channels", 0) : 0;
    }

    public synchronized List<IptvChannel> load(String region, int provider) {
        if (BEIJING.equals(region) || !isRegion(region) || provider < 0 || provider > 2)
            return Collections.emptyList();
        String key = region + ":" + provider;
        if (!loaded.containsKey(key)) loaded.put(key, readChannels(region, provider));
        List<IptvChannel> copies = new ArrayList<>();
        for (IptvChannel channel : loaded.get(key)) copies.add(channel.copy());
        return copies;
    }

    private List<IptvChannel> readChannels(String region, int provider) {
        List<IptvChannel> channels = new ArrayList<>();
        JSONObject profile = profiles.get(region + ":" + provider);
        if (profile == null || profile.optInt("channels") <= 0) return channels;
        String[] operators = {"unicom", "mobile", "telecom"};
        String asset = "regional/" + region + "/" + operators[provider] + ".json";
        if (!asset.equals(profile.optString("asset"))) return channels;
        try {
            JSONArray records = new JSONObject(read(asset)).getJSONArray("channels");
            for (int i = 0; i < records.length(); i++) {
                JSONObject item = records.getJSONObject(i);
                JSONArray urls = item.getJSONArray("urls");
                if (urls.length() == 0) continue;
                String name = item.getString("name").replace('\n', ' ').replace('\r', ' ');
                String group = item.optString("group", "其他频道").replace('"', '\'');
                IptvChannel channel = M3uParser.buildChannel(channels.size() + 1,
                        "#EXTINF:-1 catchup=\"none\" group-title=\"" + group + "\"," + name, urls.getString(0));
                if (channel == null) continue;
                if (!name.contains("高清") && !name.contains("标清") && !name.toUpperCase(java.util.Locale.ROOT).contains("4K"))
                    channel.setResolutionTag("其它");
                List<String> alternatives = new ArrayList<>();
                for (int j = 1; j < urls.length(); j++) alternatives.add(urls.getString(j));
                channel.setAlternativeUrls(alternatives);
                channels.add(channel);
            }
        } catch (Exception ignored) { channels.clear(); }
        return channels;
    }

    private String read(String asset) throws Exception {
        try (InputStream input = context.getAssets().open(asset);
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = input.read(buffer)) != -1) {
                if (output.size() + count > 2 * 1024 * 1024) throw new java.io.IOException("Catalog too large");
                output.write(buffer, 0, count);
            }
            return new String(output.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}
