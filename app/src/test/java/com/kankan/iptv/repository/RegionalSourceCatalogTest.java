package com.kankan.iptv.repository;

import androidx.test.core.app.ApplicationProvider;
import com.kankan.iptv.IptvApplication;
import com.kankan.iptv.config.IptvSettings;
import com.kankan.iptv.model.IptvChannel;
import java.net.URI;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, application = IptvApplication.class)
public class RegionalSourceCatalogTest {
    @Test public void everyAdvertisedProfileLoadsTheAdvertisedChannelsAndSafeRoutes() throws Exception {
        SourceCatalog catalog = new SourceCatalog(ApplicationProvider.getApplicationContext());
        int profiles = 0;
        for (String region : SourceCatalog.REGION_IDS) {
            for (int provider = 0; provider < 3; provider++) {
                int count = catalog.channelCount(region, provider);
                if (count > 0) profiles++;
                if (SourceCatalog.BEIJING.equals(region)) continue;
                List<IptvChannel> channels = catalog.load(region, provider);
                assertEquals(region + ":" + provider, count, channels.size());
                for (IptvChannel channel : channels) {
                    assertNull(channel.getConnected());
                    assertFalse(channel.supportsTimeshift());
                    java.util.ArrayList<String> urls = new java.util.ArrayList<>(channel.getAlternativeUrls());
                    urls.add(channel.getRawUrl());
                    for (String url : urls) {
                        URI uri = URI.create(url);
                        assertNull(url, uri.getQuery());
                        assertNull(url, uri.getUserInfo());
                        assertNull(url, uri.getFragment());
                        assertTrue(url, Arrays.asList("http", "https", "rtsp", "rtp", "udp").contains(uri.getScheme()));
                    }
                }
            }
        }
        assertEquals(83, profiles);
    }

    @Test public void cachedAlternativesAreCopiedAndUnavailableRegionsNeverLoadBeijing() {
        SourceCatalog catalog = new SourceCatalog(ApplicationProvider.getApplicationContext());
        List<IptvChannel> channels = catalog.load("hebei", 0);
        assertFalse(channels.isEmpty());
        assertTrue("Regional number keys must reach channels after the first", channels.get(1).getChannelNumber() > 1);
        String first = channels.get(0).getRawUrl();
        channels.get(0).setRawUrl("http://example.test/changed.ts");
        channels.get(0).setAlternativeUrls(Arrays.asList("http://example.test/changed.ts"));
        assertEquals(first, catalog.load("hebei", 0).get(0).getRawUrl());
        String exported = com.kankan.iptv.parser.M3uParser.toM3uContent(catalog.load("hebei", 0), false, null);
        for (IptvChannel channel : com.kankan.iptv.parser.M3uParser.parseString(exported))
            assertFalse("Exported regional sources must not regain inferred Beijing catchup", channel.supportsTimeshift());
        assertTrue(catalog.load("jilin", 1).isEmpty());
        assertTrue(catalog.load("not-a-region", 0).isEmpty());
        ChannelRepository repository = ChannelRepository.getInstance(ApplicationProvider.getApplicationContext());
        assertTrue(repository.previewChannels("jilin", 1, true).isEmpty());
        assertTrue(repository.previewChannels("not-a-region", 0, true).isEmpty());
    }

    @Test public void oldChoicesRemainBeijingAndSourcePairCommitsTogether() {
        IptvSettings settings = new IptvSettings(ApplicationProvider.getApplicationContext());
        assertFalse(settings.hasChosenSource());
        assertEquals("beijing", settings.getSourceRegion());
        settings.setIspProvider(IptvSettings.ISP_BEIJING_TELECOM);
        assertEquals("北京电信 IPTV", settings.getIspDisplayName());
        settings.setSource("hebei", 0);
        assertEquals("hebei", settings.getSourceRegion());
        assertEquals(0, settings.getIspProvider());
        assertEquals("河北联通 IPTV", settings.getIspDisplayName());
        assertEquals(IptvSettings.STREAM_MODE_LOCAL_PROXY, settings.getStreamMode());
        assertFalse(settings.hasConfiguredUdpxy());
        settings.setStreamMode(IptvSettings.STREAM_MODE_UDPXY);
        settings.setUdpxyAddress("127.0.0.1:4022");
        settings.setSource("sichuan", 2);
        assertEquals(IptvSettings.STREAM_MODE_UDPXY, settings.getStreamMode());
        assertEquals("127.0.0.1:4022", settings.getUdpxyAddress());
    }

    @Test public void regionalScanOverridesAreSeparatedFromBeijingAndOtherProvinces() {
        IptvSettings settings = new IptvSettings(ApplicationProvider.getApplicationContext());
        ChannelRepository repository = ChannelRepository.getInstance(ApplicationProvider.getApplicationContext());
        settings.setSource("beijing", 0);
        java.io.File beijing = repository.getAppliedDefaultM3uFile();
        settings.setSource("hebei", 0);
        java.io.File hebei = repository.getAppliedDefaultM3uFile();
        settings.setSource("henan", 0);
        assertNotEquals(beijing, hebei);
        assertNotEquals(hebei, repository.getAppliedDefaultM3uFile());
        assertEquals("modified_iptv.m3u", beijing.getName());
        assertTrue(hebei.getName().contains("hebei"));
    }

    @Test public void reusedGroupAddressesDoNotLeakFavoritesOrLastChannelAcrossRegions() {
        IptvSettings settings = new IptvSettings(ApplicationProvider.getApplicationContext());
        String sameAddress = "rtp://239.1.2.3:8000";
        settings.setSource("beijing", 0); settings.toggleFavorite(sameAddress); settings.setLastChannelUrl(sameAddress);
        settings.setSource("hebei", 0);
        assertFalse(settings.getFavoriteUrls().contains(sameAddress)); assertEquals("", settings.getLastChannelUrl());
        settings.toggleFavorite(sameAddress); settings.setLastChannelUrl(sameAddress);
        settings.setSource("henan", 0);
        assertFalse(settings.getFavoriteUrls().contains(sameAddress)); assertEquals("", settings.getLastChannelUrl());
        settings.setSource("beijing", 0);
        assertTrue(settings.getFavoriteUrls().contains(sameAddress)); assertEquals(sameAddress, settings.getLastChannelUrl());
        settings.setSource("hebei", 0);
        assertTrue(settings.getFavoriteUrls().contains(sameAddress)); assertEquals(sameAddress, settings.getLastChannelUrl());
    }

    @Test public void exportUsesTheRenderedBackupWhileKeepingFavoriteIdentityAndCatchupPolicy() {
        IptvChannel channel = com.kankan.iptv.parser.M3uParser.buildChannel(1,
                "#EXTINF:-1 catchup=\"none\",Test", "rtp://239.1.2.3:8000");
        channel.setConnected(true); channel.setLastSuccessfulUrl("http://example.test/working.ts");
        String exported = com.kankan.iptv.parser.M3uParser.toM3uContent(java.util.Collections.singletonList(channel), true, "192.0.2.1:4022");
        assertTrue(exported.contains("http://example.test/working.ts"));
        assertFalse(exported.contains("/rtp/239.1.2.3"));
        assertEquals("rtp://239.1.2.3:8000", channel.getRawUrl());
        assertFalse(com.kankan.iptv.parser.M3uParser.parseString(exported).get(0).supportsTimeshift());
    }
}
