package com.kankan.iptv.ui;

import android.content.Context;
import androidx.test.core.app.ApplicationProvider;
import com.kankan.iptv.IptvApplication;
import com.kankan.iptv.config.IptvSettings;
import com.kankan.iptv.report.ChannelListShareManager;
import com.kankan.iptv.report.ChannelListShareManager.UploadSettings;
import com.kankan.iptv.repository.ChannelRepository;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/** Real HTTP requests against a loopback fixture, with no public-server uploads. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, application = IptvApplication.class)
public class ChannelListShareIntegrationTest {
    private java.net.ServerSocket server;
    private ExecutorService executor;
    private String base;
    private Context context;
    private ChannelListShareManager manager;
    private final AtomicInteger uploads = new AtomicInteger();
    private final AtomicReference<String> uploadBody = new AtomicReference<>();
    private boolean duplicate;
    private static final String PLAYLIST = "#EXTM3U\n#EXTINF:-1,测试台\nhttp://example.test/live.ts\n";

    @Before public void setup() throws Exception {
        context = ApplicationProvider.getApplicationContext();
        new IptvSettings(context).setSource("hebei", 0);
        server = new java.net.ServerSocket();
        server.bind(new InetSocketAddress("127.0.0.1", 0));
        executor = Executors.newCachedThreadPool();
        executor.execute(() -> {
            while (!server.isClosed()) {
                try {
                    java.net.Socket socket = server.accept();
                    executor.execute(() -> respond(socket));
                } catch (java.io.IOException | java.util.concurrent.RejectedExecutionException ignored) { break; }
            }
        });
        base = "http://127.0.0.1:" + server.getLocalPort();
        manager = ChannelListShareManager.getInstance(context);
        manager.setCheckEndpointUrl(base + "/check");
        manager.setUploadEndpointUrl(base + "/upload");
        manager.setListEndpointUrl(base + "/lists");
    }

    @After public void stop() throws Exception { server.close(); executor.shutdownNow(); }

    private static String line(java.io.InputStream in) throws java.io.IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        int c;
        while ((c = in.read()) >= 0 && c != '\n') if (c != '\r') out.write(c);
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    private void respond(java.net.Socket client) {
        try (java.net.Socket socket = client) {
            socket.setSoTimeout(3000);
            java.io.InputStream in = socket.getInputStream();
            String request = line(in), header;
            int length = 0;
            while (!(header = line(in)).isEmpty()) {
                if (header.toLowerCase(java.util.Locale.ROOT).startsWith("content-length:"))
                    length = Integer.parseInt(header.substring(header.indexOf(':') + 1).trim());
            }
            byte[] body = new byte[length];
            int count = 0;
            while (count < length) { int n = in.read(body, count, length - count); if (n < 0) break; count += n; }
            int status = 200;
            String text;
            if (request.contains("/check")) text = "{\"code\":0,\"data\":{\"exists\":" + duplicate + "}}";
            else if (request.contains("/upload")) {
                uploads.incrementAndGet(); uploadBody.set(new String(body, StandardCharsets.UTF_8)); status = 201;
                text = "{\"code\":0,\"data\":{\"id\":42,\"file_name\":\"test.m3u\",\"channel_count\":1}}";
            } else if (request.contains("/lists/42")) {
                JSONObject item = new JSONObject().put("id", 42).put("file_name", "test.m3u")
                        .put("province", "河北").put("city", "石家庄").put("isp_type", "联通")
                        .put("channel_type", "直连").put("channel_count", 1).put("m3u_content", PLAYLIST);
                text = new JSONObject().put("code", 0).put("data", item).toString();
            } else text = "{\"code\":0,\"data\":{\"total\":1,\"items\":[{\"id\":42,\"file_name\":\"test.m3u\",\"channel_count\":1}]}}";
            byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
            java.io.OutputStream out = socket.getOutputStream();
            out.write(("HTTP/1.1 " + status + " Fixture\r\nConnection: close\r\nContent-Length: " + bytes.length
                    + "\r\nContent-Type: application/json\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            out.write(bytes); out.flush();
        } catch (Exception ignored) { }
    }
    private UploadSettings settings() { return new UploadSettings("河北", "石家庄", "联通", "直连", "test.m3u"); }

    @Test public void uploadChecksForDuplicatesAndSendsNoPersistentDeviceIdentity() {
        ChannelListShareManager.ShareResult result = manager.checkAndUploadSync(settings(), PLAYLIST, 1);
        assertTrue(result.errorMessage, result.uploaded);
        assertEquals(1, uploads.get()); assertTrue(uploadBody.get().contains(PLAYLIST));
        assertFalse(uploadBody.get().contains("name=\"device_id\""));
        assertEquals(0, new IptvSettings(context).getIspProvider());
        assertEquals("hebei", new IptvSettings(context).getSourceRegion());
        assertEquals(1, ChannelRepository.getInstance(context).getUploadedChannelSources().size());
    }

    @Test public void duplicateIsReportedWithoutUploadingOrChangingTheSource() {
        duplicate = true;
        ChannelListShareManager.ShareResult result = manager.checkAndUploadSync(settings(), PLAYLIST, 1);
        assertTrue(result.duplicateDetected); assertFalse(result.uploaded); assertEquals(0, uploads.get());
        assertEquals("hebei", new IptvSettings(context).getSourceRegion());
    }

    @Test public void listAndDetailRequestsParseMetadataAndContentSeparately() throws Exception {
        ChannelListShareManager.ListResponse list = ChannelListShareManager.executeListRequest(base + "/lists");
        assertNotNull(list); assertTrue(list.isSuccess()); assertEquals(1, list.items.size());
        assertFalse(list.items.get(0).hasM3uContent());
        ChannelListShareManager.SharedChannelListItem detail = ChannelListShareManager.executeGetDetailRequest(base + "/lists", 42);
        assertNotNull(detail); assertEquals(PLAYLIST, detail.m3uContent);
        assertEquals(0, new IptvSettings(context).getIspProvider());
    }
}
