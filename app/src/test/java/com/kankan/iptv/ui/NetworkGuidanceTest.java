package com.kankan.iptv.ui;

import com.kankan.iptv.model.IptvChannel;
import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;
import static org.junit.Assert.*;

public class NetworkGuidanceTest {
    private IptvChannel channel(String url) {
        IptvChannel channel = new IptvChannel(); channel.setRawUrl(url); return channel;
    }

    @Test public void noMulticastDataOffersConditionalOpticalWifiAndRouterSteps() {
        String text = NetworkGuidance.noMedia(Collections.singletonList(channel("rtp://239.1.2.3:8000")), "超时", true);
        assertTrue(text.contains("若光猫"));
        assertTrue(text.contains("IPTV／组播转发"));
        assertTrue(text.contains("无法据此确认"));
    }

    @Test public void httpRestrictionsDnsAndOfflineNeverBlameTheRouter() {
        java.util.List<IptvChannel> http = Collections.singletonList(channel("http://example.test/live.m3u8"));
        assertTrue(NetworkGuidance.noMedia(http,"HTTP 403",true).contains("访问受限"));
        assertFalse(NetworkGuidance.noMedia(http,"HTTP 403",true).contains("路由器"));
        assertFalse(NetworkGuidance.noMedia(http,"DNS",true).contains("路由器"));
        assertFalse(NetworkGuidance.noMedia(http,"超时",false).contains("路由器"));
        assertFalse(NetworkGuidance.multicastOnly(Collections.emptyList()));
        assertFalse(NetworkGuidance.multicastOnly(Arrays.asList(channel("rtp://239.1.2.3:8000"),http.get(0))));
    }

    @Test public void draftIdentityIncludesProvinceAndAddresses() {
        java.util.List<IptvChannel> channels=Collections.singletonList(channel("rtp://239.1.2.3:8000"));
        SourceNetworkController.CheckConfig a=new SourceNetworkController.CheckConfig("hebei",0,1,"",channels,true);
        assertFalse(a.sameSelection(new SourceNetworkController.CheckConfig("henan",0,1,"",channels,true)));
        assertFalse(a.sameSelection(new SourceNetworkController.CheckConfig("hebei",0,1,"",
                Collections.singletonList(channel("rtp://239.1.2.4:8000")),true)));
        assertTrue(a.sameSelection(new SourceNetworkController.CheckConfig("hebei",0,1,"",channels,false)));
        assertTrue(a.description().contains("河北联通"));
    }
}
