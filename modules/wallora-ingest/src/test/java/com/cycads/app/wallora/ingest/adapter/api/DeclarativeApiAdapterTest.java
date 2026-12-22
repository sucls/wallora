package com.cycads.app.wallora.ingest.adapter.api;

import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.ingest.config.AdapterConfigParser;
import com.cycads.app.wallora.ingest.model.Candidate;
import com.cycads.app.wallora.ingest.model.DiscoverRequest;
import com.cycads.app.wallora.ingest.model.FetchedAsset;
import com.cycads.app.wallora.ingest.model.NormalizedItem;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import com.cycads.app.wallora.ingest.adapter.api.http.ApiHttpException;
import com.cycads.app.wallora.ingest.adapter.api.http.HttpTransport;

/**
 * 声明式 API 适配器测试：只用桩传输，不访问真实接口。
 */
class DeclarativeApiAdapterTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Map<String, String> ENV = Map.of("DEMO_KEY", "test-key", "DEMO_TOKEN", "tok", "TOKEN", "secret-token");

    private static ApiProfile profile(String json) {
        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> map = JSON.readValue(json, Map.class);
            return new AdapterConfigParser().api(map);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static DeclarativeApiAdapter adapter(String json, HttpTransport http) {
        return new DeclarativeApiAdapter(profile(json), http, ENV::get);
    }

    /** 内存桩：按「方法 + URL」返回预置响应，并记录全部请求。 */
    private static final class FakeHttp implements HttpTransport {
        final List<Request> requests = new ArrayList<>();
        final Map<String, String> json = new LinkedHashMap<>();
        final Map<String, byte[]> bytes = new HashMap<>();
        final Map<String, String> types = new HashMap<>();

        @Override
        public Response get(String url) {
            return send(new Request("GET", url, Map.of(), null));
        }

        @Override
        public Response send(Request request) {
            requests.add(request);
            String key = request.method() + " " + request.url();
            String body = json.get(key);
            if (body != null) {
                return new Response(200, body.getBytes(StandardCharsets.UTF_8), "application/json");
            }
            byte[] bin = bytes.get(request.url());
            if (bin != null) {
                return new Response(200, bin, types.getOrDefault(request.url(), "image/png"));
            }
            throw new AssertionError("未预置响应: " + key);
        }
    }

    private static final String PAGED_PROFILE = """
            {
              "name": "demo-api",
              "base-url": "https://api.example.test/v1/",
              "path": "/search",
              "params": {"q": "{query}", "page": "{page}", "size": "{pageSize}", "key": "${DEMO_KEY}"},
              "headers": {"X-Token": "Bearer ${DEMO_TOKEN}"},
              "pagination": {"page-param": "page", "size-param": "size", "start-page": 1, "default-size": 2, "max-pages": 3},
              "items-path": "result.items",
              "fields": {"external-id": "id", "image-url": ["images.full", "images.thumb"],
                         "title": "title", "author": "author.name", "source-page": "links.page"},
              "license": "CC0 1.0",
              "license-url": "https://creativecommons.org/publicdomain/zero/1.0/",
              "redistributable": true,
              "attribution-required": false,
              "category-hint": "art",
              "delay-ms": 0
            }
            """;

    @Test
    void discoversAcrossPagesWithParamsEnvAndFieldFallbacks() {
        FakeHttp http = new FakeHttp();
        String page1 = "https://api.example.test/v1/search?q=" + enc("星空 space")
                + "&page=1&size=2&key=test-key";
        String page2 = "https://api.example.test/v1/search?q=" + enc("星空 space")
                + "&page=2&size=2&key=test-key";
        http.json.put("GET " + page1, """
                {"result":{"items":[
                  {"id":"a1","title":"Nebula","author":{"name":"Ada"},
                   "images":{"full":"https://cdn.example.test/a1.jpg"},
                   "links":{"page":"https://site.example.test/a1"}},
                  {"id":"a2","title":"Comet","images":{"thumb":"https://cdn.example.test/a2.jpg"}}
                ]}}
                """);
        http.json.put("GET " + page2, """
                {"result":{"items":[{"id":"a3","title":"Orbit","images":{"full":"https://cdn.example.test/a3.jpg"}}]}}
                """);

        DeclarativeApiAdapter adapter = adapter(PAGED_PROFILE, http);
        List<Candidate> candidates = adapter.discover(new DiscoverRequest("星空 space", 10, null));

        assertThat(candidates).extracting(Candidate::externalId).containsExactly("a1", "a2", "a3");
        assertThat(candidates.get(0).ref()).isEqualTo("https://cdn.example.test/a1.jpg");
        assertThat(candidates.get(1).ref()).isEqualTo("https://cdn.example.test/a2.jpg");
        assertThat(candidates.get(0).hints())
                .containsEntry("title", "Nebula")
                .containsEntry("author", "Ada")
                .containsEntry("sourcePage", "https://site.example.test/a1");

        assertThat(http.requests).hasSize(2);
        HttpTransport.Request first = http.requests.get(0);
        assertThat(first.method()).isEqualTo("GET");
        assertThat(first.url()).isEqualTo(page1);
        assertThat(first.headers()).containsEntry("X-Token", "Bearer tok");
        assertThat(first.body()).isNull();
        assertThat(http.requests.get(1).url()).isEqualTo(page2);
    }

    @Test
    void headRequestStartsFromCursorPage() {
        FakeHttp http = new FakeHttp();
        String page2 = "https://api.example.test/v1/search?q=x&page=2&size=2&key=test-key";
        http.json.put("GET " + page2, "{\"result\":{\"items\":[]}}");

        List<Candidate> candidates = adapter(PAGED_PROFILE, http).discover(new DiscoverRequest("x", 4, "2"));

        assertThat(candidates).isEmpty();
        assertThat(http.requests).singleElement().extracting(HttpTransport.Request::url).isEqualTo(page2);
    }

    @Test
    void nonPagedRequestUsesMaxResultsTemplate() {
        FakeHttp http = new FakeHttp();
        String url = "https://api.example.test/items?limit=7&q=art";
        http.json.put("GET " + url, "{\"hits\":[]}");
        DeclarativeApiAdapter adapter = adapter("""
                {
                  "name": "single-api",
                  "base-url": "https://api.example.test",
                  "path": "/items",
                  "params": {"limit": "{maxResults}", "q": "{query}"},
                  "items-path": "hits",
                  "fields": {"external-id": "id", "image-url": ["url"]},
                  "license": "CC0",
                  "delay-ms": 0
                }
                """, http);

        adapter.discover(new DiscoverRequest("art", 7, null));

        assertThat(http.requests).singleElement().extracting(HttpTransport.Request::url).isEqualTo(url);
    }

    @Test
    void postSendsJsonBodyAndKeepsApiHeadersAwayFromImageHost() {
        FakeHttp http = new FakeHttp();
        String imageUrl = "https://api.example.test/images/pic.png";
        String apiUrl = "https://api.example.test/v1/search";
        http.json.put("POST " + apiUrl, "{\"hits\":[{\"objectID\":\"p1\",\"thumb\":\"images/pic.png\"}]}");
        http.bytes.put(imageUrl, png(12, 18));
        http.types.put(imageUrl, "image/png");

        DeclarativeApiAdapter adapter = adapter("""
                {
                  "name": "post-api",
                  "base-url": "https://api.example.test",
                  "path": "/v1/search",
                  "method": "POST",
                  "headers": {"Authorization": "Bearer ${TOKEN}"},
                  "body": {"q": "{query}", "limit": "{maxResults}",
                           "filters": {"source": "open", "tags": ["{query}", "fixed"]}},
                  "items-path": "hits",
                  "fields": {"external-id": "objectID", "image-url": ["thumb"]},
                  "license": "CC0",
                  "delay-ms": 0
                }
                """, http);

        List<Candidate> candidates = adapter.discover(new DiscoverRequest("nebula", 5, null));
        assertThat(candidates).singleElement().extracting(Candidate::ref).isEqualTo(imageUrl);

        HttpTransport.Request discovery = http.requests.get(0);
        assertThat(discovery.method()).isEqualTo("POST");
        assertThat(discovery.headers()).containsEntry("Authorization", "Bearer secret-token");
        JsonNode body = readJson(discovery.body());
        assertThat(body.get("q").asText()).isEqualTo("nebula");
        assertThat(body.get("limit").isInt()).isTrue();
        assertThat(body.get("limit").asInt()).isEqualTo(5);
        assertThat(body.get("filters").get("source").asText()).isEqualTo("open");
        assertThat(body.get("filters").get("tags").get(0).asText()).isEqualTo("nebula");
        assertThat(body.get("filters").get("tags").get(1).asText()).isEqualTo("fixed");

        FetchedAsset asset = adapter.acquire(candidates.get(0));
        assertThat(asset.contentType()).isEqualTo("image/png");
        assertThat(asset.rawMeta()).contains("\"externalId\":\"p1\"").contains("\"source\":\"post-api\"");
        HttpTransport.Request imageReq = http.requests.get(1);
        assertThat(imageReq.method()).isEqualTo("GET");
        assertThat(imageReq.url()).isEqualTo(imageUrl);
        assertThat(imageReq.headers()).doesNotContainKey("Authorization");

        NormalizedItem item = adapter.normalize(candidates.get(0), asset);
        assertThat(item.width()).isEqualTo(12);
        assertThat(item.height()).isEqualTo(18);
        assertThat(item.title()).isEqualTo("p1");
        // redistributable 默认 false：即使没有许可字段也一律受限
        assertThat(item.rightsFlags().distributable()).isFalse();
        assertThat(item.rightsFlags().canRedistribute()).isFalse();
        assertThat(item.provenance()).contains("api-decl").contains("post-api");
    }

    @Test
    void licenseFieldGatesDistributableFlagIgnoringCase() {
        FakeHttp http = new FakeHttp();
        String url = "https://api.example.test/search?q=&limit=10";
        http.json.put("GET " + url, """
                {"hits":[
                  {"id":"ok","license":"cc0","img":"https://cdn.example.test/ok.png"},
                  {"id":"no","license":"CC BY","img":"https://cdn.example.test/no.png"},
                  {"id":"missing","img":"https://cdn.example.test/missing.png"}
                ]}
                """);
        byte[] img = png(30, 40);
        http.bytes.put("https://cdn.example.test/ok.png", img);
        http.bytes.put("https://cdn.example.test/no.png", img);
        http.bytes.put("https://cdn.example.test/missing.png", img);
        DeclarativeApiAdapter adapter = adapter("""
                {
                  "name": "gated-api",
                  "base-url": "https://api.example.test",
                  "path": "/search",
                  "params": {"q": "{query}", "limit": "{maxResults}"},
                  "items-path": "hits",
                  "fields": {"external-id": "id", "image-url": ["img"]},
                  "license-field": "license",
                  "license-allowed": ["CC0"],
                  "license": "CC0 1.0",
                  "redistributable": true,
                  "attribution-required": false,
                  "delay-ms": 0
                }
                """, http);

        List<Candidate> candidates = adapter.discover(new DiscoverRequest("", 10, null));
        assertThat(candidates).hasSize(3);
        List<NormalizedItem> items = candidates.stream()
                .map(c -> adapter.normalize(c, adapter.acquire(c)))
                .toList();

        assertThat(items.get(0).rightsFlags().distributable()).isTrue();
        assertThat(items.get(0).rightsFlags().attributionRequired()).isFalse();
        assertThat(items.get(1).rightsFlags().distributable()).isFalse();
        assertThat(items.get(2).rightsFlags().distributable()).isFalse();
    }

    @Test
    void missingEnvironmentVariableFailsFastAtCreation() {
        ApiProfile profile = profile("""
                {
                  "name": "env-api",
                  "base-url": "https://api.example.test",
                  "headers": {"X-Key": "${NOT_SET_VAR}"},
                  "items-path": "data",
                  "fields": {"external-id": "id", "image-url": ["url"]},
                  "license": "CC0"
                }
                """);

        assertThatThrownBy(() -> new DeclarativeApiAdapter(profile, new FakeHttp(), var -> null))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("NOT_SET_VAR");
    }

    @Test
    void missingItemsArrayIsReportedAsFetchFailure() {
        FakeHttp http = new FakeHttp();
        http.json.put("GET https://api.example.test/search?q=a&limit=5", "{\"result\":{}}");
        DeclarativeApiAdapter adapter = adapter("""
                {
                  "name": "shape-api",
                  "base-url": "https://api.example.test",
                  "path": "/search",
                  "params": {"q": "{query}", "limit": "{maxResults}"},
                  "items-path": "result.items",
                  "fields": {"external-id": "id", "image-url": ["url"]},
                  "license": "CC0",
                  "delay-ms": 0
                }
                """, http);

        assertThatThrownBy(() -> adapter.discover(new DiscoverRequest("a", 5, null)))
                .isInstanceOf(ApiHttpException.class)
                .hasMessageContaining("result.items");
    }

    @Test
    void invalidProfilesAreRejectedWithClearMessages() {
        assertThatThrownBy(() -> profile("""
                {"name":"no-license","base-url":"https://api.example.test","items-path":"data",
                 "fields":{"external-id":"id","image-url":["url"]}}
                """)).isInstanceOf(BusinessException.class).hasMessageContaining("license");

        assertThatThrownBy(() -> profile("""
                {"name":"no-items","base-url":"https://api.example.test",
                 "fields":{"external-id":"id","image-url":["url"]},"license":"CC0"}
                """)).isInstanceOf(BusinessException.class).hasMessageContaining("itemsPath");

        assertThatThrownBy(() -> profile("""
                {"name":"bad-var","base-url":"https://api.example.test","params":{"q":"{q}"},
                 "items-path":"data","fields":{"external-id":"id","image-url":["url"]},"license":"CC0"}
                """)).isInstanceOf(BusinessException.class).hasMessageContaining("未知模板变量");

        assertThatThrownBy(() -> profile("""
                {"name":"Bad Name","base-url":"https://api.example.test","items-path":"data",
                 "fields":{"external-id":"id","image-url":["url"]},"license":"CC0"}
                """)).isInstanceOf(BusinessException.class).hasMessageContaining("name");

        assertThatThrownBy(() -> profile("""
                {"name":"get-with-body","base-url":"https://api.example.test","body":{"q":"{query}"},
                 "items-path":"data","fields":{"external-id":"id","image-url":["url"]},"license":"CC0"}
                """)).isInstanceOf(BusinessException.class).hasMessageContaining("body");

        assertThatThrownBy(() -> profile("""
                {"name":"no-image-path","base-url":"https://api.example.test","items-path":"data",
                 "fields":{"external-id":"id"},"license":"CC0"}
                """)).isInstanceOf(BusinessException.class).hasMessageContaining("imageUrl");

        assertThatThrownBy(() -> profile("""
                {"name":"gate-without-allowed","base-url":"https://api.example.test","items-path":"data",
                 "fields":{"external-id":"id","image-url":["url"]},"license":"CC0","license-field":"license"}
                """)).isInstanceOf(BusinessException.class).hasMessageContaining("licenseAllowed");
    }

    // ---------------------------------------------------------------- ADR-009 扩展能力

    @Test
    void cursorPaginationReadsNextTokenFromResponseAndSkipsEmptyCursorOnFirstRequest() {
        FakeHttp http = new FakeHttp();
        String first = "https://api.example.test/feed?q=x&limit=2";
        String second = "https://api.example.test/feed?q=x&limit=2&cursor=t2";
        http.json.put("GET " + first, """
                {"data":[{"id":"a","img":"https://cdn.example.test/a.png"},
                         {"id":"b","img":"https://cdn.example.test/b.png"}],
                 "meta":{"next_token":"t2"}}
                """);
        http.json.put("GET " + second, """
                {"data":[{"id":"c","img":"https://cdn.example.test/c.png"}],"meta":{}}
                """);
        DeclarativeApiAdapter adapter = adapter("""
                {
                  "name": "cursor-api",
                  "base-url": "https://api.example.test",
                  "path": "/feed",
                  "params": {"q": "{query}", "limit": "{pageSize}", "cursor": "{cursor}"},
                  "pagination": {"mode": "cursor", "cursor-param": "cursor",
                                 "cursor-path": "meta.next_token", "default-size": 2, "max-pages": 5},
                  "items-path": "data",
                  "fields": {"external-id": "id", "image-url": ["img"]},
                  "license": "CC0",
                  "delay-ms": 0
                }
                """, http);

        List<Candidate> candidates = adapter.discover(new DiscoverRequest("x", 10, null));

        assertThat(candidates).extracting(Candidate::externalId).containsExactly("a", "b", "c");
        assertThat(http.requests).extracting(HttpTransport.Request::url).containsExactly(first, second);
    }

    @Test
    void offsetPaginationStepsByPageSizeAndStopsOnShortPage() {
        FakeHttp http = new FakeHttp();
        String first = "https://api.example.test/feed?q=x&offset=0&limit=2";
        String second = "https://api.example.test/feed?q=x&offset=2&limit=2";
        http.json.put("GET " + first, """
                {"data":[{"id":"a","img":"https://cdn.example.test/a.png"},
                         {"id":"b","img":"https://cdn.example.test/b.png"}]}
                """);
        http.json.put("GET " + second, """
                {"data":[{"id":"c","img":"https://cdn.example.test/c.png"}]}
                """);
        DeclarativeApiAdapter adapter = adapter("""
                {
                  "name": "offset-api",
                  "base-url": "https://api.example.test",
                  "path": "/feed",
                  "params": {"q": "{query}", "offset": "{offset}", "limit": "{pageSize}"},
                  "pagination": {"mode": "offset", "page-param": "offset",
                                 "start-page": 0, "default-size": 2, "max-pages": 3},
                  "items-path": "data",
                  "fields": {"external-id": "id", "image-url": ["img"]},
                  "license": "CC0",
                  "delay-ms": 0
                }
                """, http);

        List<Candidate> candidates = adapter.discover(new DiscoverRequest("x", 10, null));

        assertThat(candidates).extracting(Candidate::externalId).containsExactly("a", "b", "c");
        assertThat(http.requests).extracting(HttpTransport.Request::url).containsExactly(first, second);
    }

    @Test
    void imagesPathExpandsArrayIntoMultipleCandidatesAndExtraFlowsToNormalizedItem() {
        FakeHttp http = new FakeHttp();
        String url = "https://api.example.test/posts?limit=5";
        http.json.put("GET " + url, """
                {"items":[{"id":"p1","title":"Post","likes":"47","attachments":[
                    {"url":"https://cdn.example.test/1.png"},{"url":"https://cdn.example.test/2.png"}]}]}
                """);
        http.bytes.put("https://cdn.example.test/1.png", png(20, 30));
        http.bytes.put("https://cdn.example.test/2.png", png(20, 30));
        DeclarativeApiAdapter adapter = adapter("""
                {
                  "name": "multi-api",
                  "base-url": "https://api.example.test",
                  "path": "/posts",
                  "params": {"limit": "{maxResults}"},
                  "items-path": "items",
                  "fields": {"external-id": "id", "images-path": "attachments",
                             "image-item-path": "url", "title": "title",
                             "extra": {"likes": "likes"}},
                  "license": "CC0",
                  "delay-ms": 0
                }
                """, http);

        List<Candidate> candidates = adapter.discover(new DiscoverRequest("", 5, null));

        assertThat(candidates).extracting(Candidate::externalId).containsExactly("p1#1", "p1#2");
        assertThat(candidates).extracting(Candidate::ref)
                .containsExactly("https://cdn.example.test/1.png", "https://cdn.example.test/2.png");
        assertThat(candidates.get(0).hints()).containsEntry("title", "Post")
                .containsEntry("extra:likes", "47");
        NormalizedItem item = adapter.normalize(candidates.get(0), adapter.acquire(candidates.get(0)));
        assertThat(item.extra()).containsEntry("likes", "47");
        assertThat(item.originalUrl()).isEqualTo("https://cdn.example.test/1.png");
    }

    @Test
    void bodyResolvesEnvironmentVariables() {
        FakeHttp http = new FakeHttp();
        String url = "https://api.example.test/graphql";
        http.json.put("POST " + url, "{\"data\":[]}");
        DeclarativeApiAdapter adapter = adapter("""
                {
                  "name": "env-body-api",
                  "base-url": "https://api.example.test",
                  "path": "/graphql",
                  "method": "POST",
                  "body": {"q": "{query}", "token": "${TOKEN}"},
                  "items-path": "data",
                  "fields": {"external-id": "id", "image-url": ["url"]},
                  "license": "CC0",
                  "delay-ms": 0
                }
                """, http);

        adapter.discover(new DiscoverRequest("art", 3, null));

        JsonNode body = readJson(http.requests.get(0).body());
        assertThat(body.get("token").asText()).isEqualTo("secret-token");
        assertThat(body.get("q").asText()).isEqualTo("art");
    }

    @Test
    void invalidPaginationConfigIsRejected() {
        assertThatThrownBy(() -> profile("""
                {"name":"cursor-no-param","base-url":"https://api.example.test","items-path":"data",
                 "fields":{"external-id":"id","image-url":["url"]},"license":"CC0",
                 "pagination":{"mode":"cursor","cursor-path":"meta.next"}}
                """)).isInstanceOf(BusinessException.class).hasMessageContaining("cursor-param");

        assertThatThrownBy(() -> profile("""
                {"name":"offset-no-param","base-url":"https://api.example.test","items-path":"data",
                 "fields":{"external-id":"id","image-url":["url"]},"license":"CC0",
                 "pagination":{"mode":"offset","start-page":0,"default-size":10}}
                """)).isInstanceOf(BusinessException.class).hasMessageContaining("page-param");
    }

    private static String enc(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static JsonNode readJson(String text) {
        try {
            return JSON.readTree(text);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static byte[] png(int width, int height) {
        try {
            BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(image, "png", out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
