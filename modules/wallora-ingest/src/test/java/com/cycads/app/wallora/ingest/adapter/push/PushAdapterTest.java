package com.cycads.app.wallora.ingest.adapter.push;

import com.cycads.app.wallora.ingest.adapter.api.http.HttpTransport;
import com.cycads.app.wallora.ingest.model.Candidate;
import com.cycads.app.wallora.ingest.model.DiscoverRequest;
import com.cycads.app.wallora.ingest.model.FetchedAsset;
import com.cycads.app.wallora.ingest.model.NormalizedItem;
import com.cycads.app.wallora.ingest.spi.AdapterType;
import com.cycads.app.wallora.ingest.spi.PushInboxPort;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PushAdapterTest {

    private static final class StubInbox implements PushInboxPort {
        final List<PushItem> pending = new ArrayList<>();
        final Map<String, byte[]> staged = new HashMap<>();
        final List<Long> processed = new ArrayList<>();
        final Map<Long, String> failed = new HashMap<>();

        @Override
        public List<PushItem> findPending(int limit) {
            return pending.subList(0, Math.min(limit, pending.size()));
        }

        @Override
        public byte[] loadStagedBytes(String stagedKey) {
            return staged.get(stagedKey);
        }

        @Override
        public void markProcessed(Long id, String stagedKey) {
            processed.add(id);
        }

        @Override
        public void markFailed(Long id, String error) {
            failed.put(id, error);
        }
    }

    private static final class FakeHttp implements HttpTransport {
        final List<Request> requests = new ArrayList<>();
        byte[] body = new byte[0];
        String contentType = "image/png";

        @Override
        public Response get(String url) {
            return send(new Request("GET", url, Map.of(), null));
        }

        @Override
        public Response send(Request request) {
            requests.add(request);
            return new Response(200, body, contentType);
        }
    }

    private static byte[] png(int w, int h) {
        try {
            BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(img, "png", out);
            return out.toByteArray();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static Map<String, Object> payload(String pageUrl, String originalUrl) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("mode", "bytes");
        p.put("pageUrl", pageUrl);
        p.put("pageTitle", "Example Page");
        p.put("originalUrl", originalUrl);
        p.put("alt", "starry night");
        p.put("naturalWidth", 1200);
        p.put("naturalHeight", 1800);
        p.put("extensionVersion", "0.1.0");
        return p;
    }

    @Test
    void discoverMapsPendingInboxRowsToCandidates() {
        StubInbox inbox = new StubInbox();
        inbox.pending.add(new PushInboxPort.PushItem(5L, "ext-1", "https://img.test/a.png",
                "image/png", "push/staging/ext-1", payload("https://site.test/p", "https://img.test/a.png")));
        PushAdapter adapter = new PushAdapter(inbox, new FakeHttp());

        List<Candidate> candidates = adapter.discover(new DiscoverRequest("", 10, null));

        assertThat(adapter.sourceKey()).isEqualTo("chrome-push");
        assertThat(adapter.adapterType()).isEqualTo(AdapterType.PUSH);
        assertThat(candidates).singleElement().satisfies(c -> {
            assertThat(c.externalId()).isEqualTo("ext-1");
            assertThat(c.ref()).isEqualTo("5");
            assertThat(c.hints())
                    .containsEntry("stagedKey", "push/staging/ext-1")
                    .containsEntry("originalUrl", "https://img.test/a.png")
                    .containsKey("payload");
        });
    }

    @Test
    void bytesModeReadsStagedBytesMarksProcessedAndNormalizesMetadata() {
        StubInbox inbox = new StubInbox();
        Map<String, Object> payload = payload("https://site.test/p/1", "https://img.test/a.png");
        inbox.pending.add(new PushInboxPort.PushItem(5L, "ext-1", "https://img.test/a.png",
                "image/png", "push/staging/ext-1", payload));
        byte[] bytes = png(40, 70);
        inbox.staged.put("push/staging/ext-1", bytes);
        PushAdapter adapter = new PushAdapter(inbox, new FakeHttp());

        Candidate c = adapter.discover(new DiscoverRequest("", 10, null)).get(0);
        FetchedAsset asset = adapter.acquire(c);
        NormalizedItem item = adapter.normalize(c, asset);

        assertThat(asset.bytes()).isEqualTo(bytes);
        assertThat(asset.contentType()).isEqualTo("image/png");
        assertThat(inbox.processed).containsExactly(5L);
        assertThat(inbox.failed).isEmpty();
        assertThat(item.source()).isEqualTo("chrome-push");
        assertThat(item.width()).isEqualTo(40);
        assertThat(item.height()).isEqualTo(70);
        assertThat(item.title()).isEqualTo("Example Page");
        assertThat(item.sourcePage()).isEqualTo("https://site.test/p/1");
        assertThat(item.originalUrl()).isEqualTo("https://img.test/a.png");
        assertThat(item.extra()).containsEntry("alt", "starry night")
                .containsEntry("naturalWidth", 1200)
                .containsEntry("extensionVersion", "0.1.0");
        assertThat(item.provenance()).contains("push");
        // 权利位 unknown：入库即 PRIVATE
        assertThat(item.rightsFlags().distributable()).isFalse();
        assertThat(item.rightsFlags().canRedistribute()).isFalse();
    }

    @Test
    void urlModeDownloadsWithRefererAndFallsBackToFileNameTitle() {
        StubInbox inbox = new StubInbox();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("mode", "url");
        payload.put("pageUrl", "https://site.test/page");
        inbox.pending.add(new PushInboxPort.PushItem(7L, "ext-2",
                "https://img.test/pic/large.png", null, null, payload));
        FakeHttp http = new FakeHttp();
        http.body = png(30, 50);
        http.contentType = "image/png";
        PushAdapter adapter = new PushAdapter(inbox, http);

        Candidate c = adapter.discover(new DiscoverRequest("", 10, null)).get(0);
        FetchedAsset asset = adapter.acquire(c);
        NormalizedItem item = adapter.normalize(c, asset);

        assertThat(http.requests).singleElement().satisfies(r -> {
            assertThat(r.url()).isEqualTo("https://img.test/pic/large.png");
            assertThat(r.headers()).containsEntry("Referer", "https://site.test/page");
        });
        assertThat(asset.contentType()).isEqualTo("image/png");
        assertThat(inbox.processed).containsExactly(7L);
        assertThat(item.title()).isEqualTo("large.png");
        assertThat(item.originalUrl()).isEqualTo("https://img.test/pic/large.png");
    }

    @Test
    void missingStagedBytesAreMarkedProcessedSoTheyNoLongerBlockQueue() {
        StubInbox inbox = new StubInbox();
        inbox.pending.add(new PushInboxPort.PushItem(9L, "ext-3", null, "image/png",
                "push/staging/missing", Map.of("mode", "bytes")));
        PushAdapter adapter = new PushAdapter(inbox, new FakeHttp());

        Candidate c = adapter.discover(new DiscoverRequest("", 10, null)).get(0);

        assertThatThrownBy(() -> adapter.acquire(c))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("暂存字节不存在");
        assertThat(inbox.processed).containsExactly(9L);
        assertThat(inbox.failed).containsEntry(9L, "推送暂存字节不存在: push/staging/missing");
    }
}
