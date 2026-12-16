package com.cycads.app.wallora.ingest.adapter.site;

import com.cycads.app.wallora.ingest.model.Candidate;
import com.cycads.app.wallora.ingest.model.DiscoverRequest;
import com.cycads.app.wallora.ingest.model.FetchedAsset;
import com.cycads.app.wallora.ingest.model.NormalizedItem;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SiteAdapterTest {

    private static final String LIST_URL = "https://img.example.test/search?q=space&page=1";
    private static final String ITEM_LINK = "https://img.example.test/photo/123";
    private static final String DETAIL_URL = "https://img.example.test/photo/123";
    private static final String DETAIL_IMG = "https://img.example.test/img/123.png";

    private static final String LIST_HTML = """
            <html><body>
              <div class="grid">
                <div class="card">
                  <a class="thumb" href="/photo/123"><img data-src="/img/123.png" alt="starry"></a>
                  <h3 class="t">Starry Field</h3>
                  <span class="a">Ada Lovelace</span>
                </div>
              </div>
            </body></html>
            """;

    private static final String DETAIL_HTML = """
            <html><body>
              <img class="big" src="/img/123.png">
            </body></html>
            """;

    /** 内存桩：按 URL 返回预置内容，同时记录 robots 请求。 */
    private static final class FakeFetcher implements HtmlFetcher {
        final Map<String, String> texts = new HashMap<>();
        final Map<String, byte[]> bytes = new HashMap<>();
        String robots = "";

        @Override
        public String getText(String url) {
            String v = texts.get(url);
            if (v != null) {
                return v;
            }
            // 列表页 URL 会随 query 编码与页码变化，统一用前缀匹配
            if (url.startsWith("https://img.example.test/search")) {
                return LIST_HTML;
            }
            throw new IngestFetchException("404: " + url);
        }

        @Override
        public byte[] getBytes(String url) {
            byte[] v = bytes.get(url);
            if (v == null) {
                throw new IngestFetchException("404: " + url);
            }
            return v;
        }

        @Override
        public Optional<String> getTextIfPresent(String url) {
            return url.endsWith("/robots.txt") ? Optional.of(robots) : Optional.ofNullable(texts.get(url));
        }
    }

    private static SiteProfile profile(String detailSelector) {
        return new SiteProfile(
                "demo-site", "Demo Site", "https://img.example.test/search?q={query}&page={page}",
                "div.card", "a.thumb", "href", "img", "data-src",
                "h3.t", "span.a", detailSelector, "src",
                2, "WalloraBot/0.1", "Demo License", "https://img.example.test/license",
                false, null, 0L, null);
    }

    private static byte[] png(int w, int h) {
        try {
            BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(img, "png", out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void discoversCandidatesWithResolvedUrlsAndExternalId() {
        FakeFetcher fetcher = new FakeFetcher();
        fetcher.texts.put(LIST_URL, LIST_HTML);
        SiteAdapter adapter = new SiteAdapter(profile(null), fetcher, new RobotsGuard(fetcher));

        var list = adapter.discover(new DiscoverRequest("space travel", 10, null));

        assertThat(list).hasSize(1);
        Candidate c = list.get(0);
        assertThat(c.ref()).isEqualTo(ITEM_LINK);
        assertThat(c.externalId()).hasSize(32);
        assertThat(c.hints()).containsEntry("image", DETAIL_IMG)
                .containsEntry("title", "Starry Field")
                .containsEntry("author", "Ada Lovelace");
    }

    @Test
    void normalizeReturnsNonDistributableRightsAndParsedDimensions() {
        FakeFetcher fetcher = new FakeFetcher();
        fetcher.texts.put(LIST_URL, LIST_HTML);
        fetcher.bytes.put(DETAIL_IMG, png(40, 72));
        SiteAdapter adapter = new SiteAdapter(profile(null), fetcher, new RobotsGuard(fetcher));

        Candidate c = adapter.discover(new DiscoverRequest("space", 10, null)).get(0);
        FetchedAsset asset = adapter.acquire(c);
        NormalizedItem item = adapter.normalize(c, asset);

        assertThat(item.width()).isEqualTo(40);
        assertThat(item.height()).isEqualTo(72);
        assertThat(item.license()).isEqualTo("Demo License");
        assertThat(item.source()).isEqualTo("demo-site");
        // 站点来源默认不可分发，且按署名要求置位
        assertThat(item.rightsFlags().canRedistribute()).isFalse();
        assertThat(item.rightsFlags().canCommercial()).isFalse();
        assertThat(item.rightsFlags().attributionRequired()).isTrue();
        assertThat(item.rightsFlags().distributable()).isFalse();
    }

    @Test
    void detailPageExtractionWorksWhenListHasNoImage() {
        FakeFetcher fetcher = new FakeFetcher();
        fetcher.texts.put(LIST_URL, LIST_HTML);
        fetcher.texts.put(DETAIL_URL, DETAIL_HTML);
        fetcher.bytes.put(DETAIL_IMG, png(10, 10));
        SiteAdapter adapter = new SiteAdapter(profile("img.big"), fetcher, new RobotsGuard(fetcher));

        Candidate c = adapter.discover(new DiscoverRequest("space", 10, null)).get(0);
        // detailImageSelector 非空时不从列表页取图
        assertThat(c.hints()).doesNotContainKey("image");

        FetchedAsset asset = adapter.acquire(c);
        assertThat(asset.bytes()).isNotEmpty();
        assertThat(asset.contentType()).isEqualTo("image/png");
    }

    @Test
    void robotsDisallowBlocksListFetch() {
        FakeFetcher fetcher = new FakeFetcher();
        fetcher.robots = "User-agent: *\nDisallow: /search\n";
        SiteAdapter adapter = new SiteAdapter(profile(null), fetcher, new RobotsGuard(fetcher));

        assertThatThrownBy(() -> adapter.discover(new DiscoverRequest("x", 5, null)))
                .isInstanceOf(IngestFetchException.class)
                .hasMessageContaining("robots.txt");
    }

    @Test
    void robotsDisallowSkipsIndividualItem() {
        FakeFetcher fetcher = new FakeFetcher();
        fetcher.robots = "User-agent: *\nDisallow: /photo\n";
        fetcher.texts.put(LIST_URL, LIST_HTML);
        SiteAdapter adapter = new SiteAdapter(profile(null), fetcher, new RobotsGuard(fetcher));

        assertThat(adapter.discover(new DiscoverRequest("x", 5, null))).isEmpty();
    }

    @Test
    void missingImageUrlFailsFast() {
        FakeFetcher fetcher = new FakeFetcher();
        fetcher.texts.put(LIST_URL, "<div class='card'><a class='thumb' href='/photo/123'>x</a></div>");
        SiteAdapter adapter = new SiteAdapter(profile(null), fetcher, new RobotsGuard(fetcher));

        Candidate c = adapter.discover(new DiscoverRequest("space", 5, null)).get(0);
        assertThatThrownBy(() -> adapter.acquire(c))
                .isInstanceOf(IngestFetchException.class)
                .hasMessageContaining("未解析到图片地址");
    }
}
