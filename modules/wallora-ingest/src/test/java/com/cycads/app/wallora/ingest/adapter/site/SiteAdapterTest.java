package com.cycads.app.wallora.ingest.adapter.site;

import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.ingest.config.AdapterConfigParser;
import com.cycads.app.wallora.ingest.model.Candidate;
import com.cycads.app.wallora.ingest.model.DiscoverRequest;
import com.cycads.app.wallora.ingest.model.FetchedAsset;
import com.cycads.app.wallora.ingest.model.NormalizedItem;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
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
        final Map<String, Map<String, String>> sentHeaders = new HashMap<>();
        final Map<String, Integer> textCalls = new HashMap<>();
        String robots = "";

        @Override
        public String getText(String url, Map<String, String> headers) {
            sentHeaders.put(url, headers);
            return getText(url);
        }

        @Override
        public byte[] getBytes(String url, Map<String, String> headers) {
            sentHeaders.put(url, headers);
            return getBytes(url);
        }

        @Override
        public String getText(String url) {
            textCalls.merge(url, 1, Integer::sum);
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
        String detail = detailSelector == null ? ""
                : ",\"detail-image-selector\":\"" + detailSelector + "\"";
        return jsonProfile("""
                {
                  "name": "demo-site", "display-name": "Demo Site",
                  "list-url-template": "https://img.example.test/search?q={query}&page={page}",
                  "item-selector": "div.card", "link-selector": "a.thumb", "link-attr": "href",
                  "image-selector": "img", "image-attr": "data-src",
                  "title-selector": "h3.t", "author-selector": "span.a",
                  "detail-image-attr": "src", "max-pages": 2, "user-agent": "WalloraBot/0.1",
                  "license": "Demo License", "license-url": "https://img.example.test/license",
                  "redistributable": false, "delay-ms": 0
                """ + detail + "}");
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

    // ---------------------------------------------------------------- ADR-009 扩展能力

    private static SiteProfile jsonProfile(String json) {
        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> map = new ObjectMapper().readValue(json, Map.class);
            return new AdapterConfigParser().site(map);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void supportsXpathSelectorsAndExtraFields() {
        FakeFetcher fetcher = new FakeFetcher();
        String url = "https://img.example.test/search?q=x";
        fetcher.texts.put(url, """
                <html><body>
                  <div class="card">
                    <a class="thumb" href="/photo/9"><img data-src="/img/9.png"></a>
                    <h3 class="t">Xpath Title</h3>
                    <span class="likes">12</span>
                  </div>
                </body></html>
                """);
        fetcher.bytes.put("https://img.example.test/img/9.png", png(30, 40));
        SiteProfile profile = jsonProfile("""
                {
                  "name": "xp-site",
                  "list-url-template": "https://img.example.test/search?q={query}",
                  "item-selector": "xpath://div[@class='card']",
                  "link-selector": "xpath:.//a[@class='thumb']",
                  "image-selector": "xpath:.//img",
                  "image-attr": "data-src",
                  "title-selector": "xpath:.//h3[@class='t']",
                  "extra-fields": {"likes": "span.likes"},
                  "license": "Demo License",
                  "delay-ms": 0
                }
                """);
        SiteAdapter adapter = new SiteAdapter(profile, fetcher, new RobotsGuard(fetcher));

        var candidates = adapter.discover(new DiscoverRequest("x", 5, null));

        assertThat(candidates).singleElement().satisfies(c -> {
            assertThat(c.hints()).containsEntry("title", "Xpath Title")
                    .containsEntry("image", "https://img.example.test/img/9.png")
                    .containsEntry("extra:likes", "12");
        });
        NormalizedItem item = adapter.normalize(candidates.get(0), adapter.acquire(candidates.get(0)));
        assertThat(item.extra()).containsEntry("likes", "12");
    }

    @Test
    void offsetPaginationUsesStartStepAndMaxPages() {
        FakeFetcher fetcher = new FakeFetcher();
        String page1 = "https://img.example.test/f?kw=space&pn=0";
        String page2 = "https://img.example.test/f?kw=space&pn=50";
        fetcher.texts.put(page1, """
                <div class="card"><a class="thumb" href="/photo/1"><img data-src="/img/1.png"></a></div>
                """);
        fetcher.texts.put(page2, """
                <div class="card"><a class="thumb" href="/photo/2"><img data-src="/img/2.png"></a></div>
                """);
        SiteProfile profile = jsonProfile("""
                {
                  "name": "tieba-like",
                  "list-url-template": "https://img.example.test/f?kw={query}&pn={offset}",
                  "pagination": {"mode": "offset", "start": 0, "step": 50},
                  "max-pages": 2,
                  "item-selector": "div.card",
                  "link-selector": "a.thumb",
                  "image-selector": "img",
                  "image-attr": "data-src",
                  "license": "L",
                  "delay-ms": 0
                }
                """);
        SiteAdapter adapter = new SiteAdapter(profile, fetcher, new RobotsGuard(fetcher));

        var candidates = adapter.discover(new DiscoverRequest("space", 10, null));

        assertThat(candidates).extracting(Candidate::ref).containsExactly(
                "https://img.example.test/photo/1",
                "https://img.example.test/photo/2");
        assertThat(fetcher.sentHeaders).containsKeys(page1, page2);
    }

    @Test
    void nextLinkPaginationFollowsNextSelector() {
        FakeFetcher fetcher = new FakeFetcher();
        String page1 = "https://img.example.test/search?q=space";
        String page2 = "https://img.example.test/search?q=space&page=2";
        fetcher.texts.put(page1, """
                <div class="card"><a class="thumb" href="/photo/1"><img src="/img/1.png"></a></div>
                <a class="next" href="/search?q=space&page=2">next</a>
                """);
        fetcher.texts.put(page2, """
                <div class="card"><a class="thumb" href="/photo/2"><img src="/img/2.png"></a></div>
                """);
        SiteProfile profile = jsonProfile("""
                {
                  "name": "next-site",
                  "list-url-template": "https://img.example.test/search?q={query}",
                  "pagination": {"mode": "next-link", "next-selector": "a.next", "next-attr": "href"},
                  "max-pages": 3,
                  "item-selector": "div.card",
                  "link-selector": "a.thumb",
                  "image-selector": "img",
                  "license": "L",
                  "delay-ms": 0
                }
                """);
        SiteAdapter adapter = new SiteAdapter(profile, fetcher, new RobotsGuard(fetcher));

        var candidates = adapter.discover(new DiscoverRequest("space", 10, null));

        assertThat(candidates).extracting(Candidate::ref).containsExactly(
                "https://img.example.test/photo/1",
                "https://img.example.test/photo/2");
    }

    @Test
    void multiImageDetailExpandsCandidatesInDiscoverAndReusesHintedImage() {
        FakeFetcher fetcher = new FakeFetcher();
        String listUrl = "https://img.example.test/search?q=space&page=1";
        String detailUrl = "https://img.example.test/photo/123";
        fetcher.texts.put(LIST_URL, """
                <div class="card"><a class="thumb" href="/photo/123"></a></div>
                """);
        fetcher.texts.put(detailUrl, """
                <img class="big" data-original="/img/a.png" src="/img/a-thumb.png">
                <img class="big" src="/img/b.png">
                <img class="big" src="/img/c.png">
                """);
        fetcher.bytes.put("https://img.example.test/img/a.png", png(10, 10));
        fetcher.bytes.put("https://img.example.test/img/b.png", png(10, 10));
        SiteProfile profile = jsonProfile("""
                {
                  "name": "multi-site",
                  "list-url-template": "https://img.example.test/search?q={query}&page={page}",
                  "item-selector": "div.card",
                  "link-selector": "a.thumb",
                  "detail-image-selector": "img.big",
                  "detail-image-attrs": ["data-original", "src"],
                  "max-images": 2,
                  "license": "L",
                  "delay-ms": 0
                }
                """);
        SiteAdapter adapter = new SiteAdapter(profile, fetcher, new RobotsGuard(fetcher));

        var candidates = adapter.discover(new DiscoverRequest("space", 10, null));

        assertThat(candidates).hasSize(2);
        String base = candidates.get(0).externalId().replaceAll("#\\d+$", "");
        assertThat(candidates).extracting(Candidate::externalId)
                .containsExactly(base + "#1", base + "#2");
        assertThat(candidates).extracting(c -> c.hints().get("image"))
                .containsExactly("https://img.example.test/img/a.png", "https://img.example.test/img/b.png");

        FetchedAsset asset = adapter.acquire(candidates.get(0));
        assertThat(asset.bytes()).isNotEmpty();
        // acquire 直接用候选里的图片地址，不再重复抓详情页
        assertThat(fetcher.textCalls.get(detailUrl)).isEqualTo(1);
    }

    @Test
    void headersAreSentWithEnvResolutionButNotToRobots() {
        FakeFetcher fetcher = new FakeFetcher();
        fetcher.texts.put(LIST_URL, LIST_HTML);
        fetcher.bytes.put(DETAIL_IMG, png(10, 10));
        SiteProfile profile = jsonProfile("""
                {
                  "name": "header-site",
                  "list-url-template": "https://img.example.test/search?q={query}&page={page}",
                  "item-selector": "div.card",
                  "link-selector": "a.thumb",
                  "image-selector": "img",
                  "image-attr": "data-src",
                  "headers": {"Cookie": "sid=${DEMO_COOKIE}", "Referer": "https://img.example.test/"},
                  "license": "L",
                  "delay-ms": 0
                }
                """);
        SiteAdapter adapter = new SiteAdapter(profile, fetcher, new RobotsGuard(fetcher),
                Map.of("DEMO_COOKIE", "abc123")::get);

        var candidates = adapter.discover(new DiscoverRequest("space", 10, null));
        adapter.acquire(candidates.get(0));

        assertThat(fetcher.sentHeaders.get(LIST_URL))
                .containsEntry("Cookie", "sid=abc123")
                .containsEntry("Referer", "https://img.example.test/");
        assertThat(fetcher.sentHeaders.get(DETAIL_IMG)).containsEntry("Cookie", "sid=abc123");
        assertThat(fetcher.sentHeaders).doesNotContainKey("https://img.example.test/robots.txt");
        assertThatThrownBy(() -> new SiteAdapter(profile, fetcher, new RobotsGuard(fetcher), var -> null))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("DEMO_COOKIE");
    }

    @Test
    void loginDetectSelectorFailsLoudlyInsteadOfEmptyResult() {
        FakeFetcher fetcher = new FakeFetcher();
        fetcher.texts.put(LIST_URL, "<html><body><form id=\"login\"></form></body></html>");
        SiteProfile profile = jsonProfile("""
                {
                  "name": "login-site",
                  "list-url-template": "https://img.example.test/search?q={query}&page={page}",
                  "item-selector": "div.card",
                  "login-detect-selector": "form#login",
                  "login-error": "请更新环境变量 TIEBA_COOKIE",
                  "license": "L",
                  "delay-ms": 0
                }
                """);
        SiteAdapter adapter = new SiteAdapter(profile, fetcher, new RobotsGuard(fetcher));

        assertThatThrownBy(() -> adapter.discover(new DiscoverRequest("space", 5, null)))
                .isInstanceOf(IngestFetchException.class)
                .hasMessageContaining("请更新环境变量 TIEBA_COOKIE");
    }

    @Test
    void imageAttrsFallbackPicksFirstNonEmptyAttribute() {
        FakeFetcher fetcher = new FakeFetcher();
        String url = "https://img.example.test/search?q=x";
        fetcher.texts.put(url, """
                <div class="card"><a class="thumb" href="/photo/1"><img data-original="/img/orig.png" src="/img/small.png"></a></div>
                <div class="card"><a class="thumb" href="/photo/2"><img src="/img/only-src.png"></a></div>
                """);
        SiteProfile profile = jsonProfile("""
                {
                  "name": "attr-site",
                  "list-url-template": "https://img.example.test/search?q={query}",
                  "item-selector": "div.card",
                  "link-selector": "a.thumb",
                  "image-selector": "img",
                  "image-attrs": ["data-original", "src"],
                  "license": "L",
                  "delay-ms": 0
                }
                """);
        SiteAdapter adapter = new SiteAdapter(profile, fetcher, new RobotsGuard(fetcher));

        var candidates = adapter.discover(new DiscoverRequest("x", 5, null));

        assertThat(candidates).extracting(c -> c.hints().get("image"))
                .containsExactly("https://img.example.test/img/orig.png",
                        "https://img.example.test/img/only-src.png");
    }
}
