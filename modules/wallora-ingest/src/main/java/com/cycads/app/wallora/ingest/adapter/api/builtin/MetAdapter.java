package com.cycads.app.wallora.ingest.adapter.api.builtin;

import com.cycads.app.wallora.ingest.error.IngestException;
import com.cycads.app.wallora.ingest.spi.AdapterType;
import com.cycads.app.wallora.ingest.model.Candidate;
import com.cycads.app.wallora.ingest.model.DiscoverRequest;
import com.cycads.app.wallora.ingest.model.FetchedAsset;
import com.cycads.app.wallora.ingest.spi.IngestAdapter;
import com.cycads.app.wallora.ingest.model.NormalizedItem;
import com.cycads.app.wallora.ingest.model.RightsFlags;
import com.cycads.app.wallora.ingest.support.ImageDimensions;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.stereotype.Component;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import com.cycads.app.wallora.ingest.adapter.api.http.ApiHttpException;
import com.cycads.app.wallora.ingest.adapter.api.http.HttpTransport;
import com.cycads.app.wallora.ingest.adapter.api.http.JdkHttpTransport;
import com.cycads.app.wallora.ingest.adapter.api.json.Json;

/**
 * The Metropolitan Museum of Art（Open Access）适配器。
 *
 * <p>两个必须记住的接口细节（方案 3.2.1）：
 * <ul>
 *   <li><b>搜索与对象端点的版本号不同</b>：搜索走 {@code /v1.1/search}（2026-10 起 v1 搜索已退役返回 410），
 *       对象走 {@code /v1/objects/{id}}。只记一个前缀会表现为「搜得到、取不到」。</li>
 *   <li>{@code isPublicDomain} 必须逐条判断：不能按检索词或年代批量推定（现代与当代艺术绝大多数有版权）。</li>
 * </ul>
 *
 * <p>{@code discover} 只对搜索命中的前若干个 objectID 取元数据做筛选（不下载图片），
 * 因此单次检索的对象请求数上限为 {@code maxResults * 3}，避免一次探测消耗过多配额。
 */
@Component
public class MetAdapter implements IngestAdapter {

    public static final String SOURCE = "met";
    public static final String DEFAULT_BASE_URL = "https://collectionapi.metmuseum.org/public/collection";

    private static final String LICENSE = "CC0 1.0 Universal (The Met Open Access)";
    private static final String LICENSE_URL = "https://www.metmuseum.org/policies/image-resources";
    private static final String MUSEUM_AUTHOR = "The Metropolitan Museum of Art";

    private final HttpTransport http;
    private final String baseUrl;

    public MetAdapter() {
        this(new JdkHttpTransport(), DEFAULT_BASE_URL);
    }

    MetAdapter(HttpTransport http, String baseUrl) {
        this.http = http;
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
    }

    @Override
    public String sourceKey() {
        return SOURCE;
    }

    @Override
    public AdapterType adapterType() {
        return AdapterType.API;
    }

    @Override
    public List<Candidate> discover(DiscoverRequest request) {
        if (request.query() == null || request.query().isBlank()) {
            throw IngestException.illegalArgument("Met 检索词不可为空");
        }
        int limit = Math.max(1, Math.min(request.maxResults(), 50));
        String searchUrl = baseUrl + "/v1.1/search?q=" + URLEncoder.encode(request.query(), StandardCharsets.UTF_8)
                + "&hasImages=true";
        JsonNode root = Json.parse(http.get(searchUrl).text());
        JsonNode ids = root.get("objectIDs");
        if (ids == null || !ids.isArray() || ids.isEmpty()) {
            return List.of();
        }

        int maxLookups = Math.min(ids.size(), limit * 3);
        List<Candidate> out = new ArrayList<>();
        for (int i = 0; i < maxLookups && out.size() < limit; i++) {
            String objectId = ids.get(i).asText();
            JsonNode obj;
            try {
                // 对象端点版本是 v1，不是 v1.1
                obj = Json.parse(http.get(baseUrl + "/v1/objects/" + objectId).text());
            } catch (ApiHttpException e) {
                // 单个对象缺失/失败不打断整批检索
                if (e.status() == 404) {
                    continue;
                }
                throw e;
            }
            if (!obj.path("isPublicDomain").asBoolean(false)) {
                continue;
            }
            String imageUrl = Json.text(obj, "primaryImage");
            if (imageUrl == null) {
                continue;
            }
            Map<String, String> hints = new LinkedHashMap<>();
            put(hints, "title", Json.text(obj, "title"));
            put(hints, "author", firstNonNull(Json.text(obj, "artistDisplayName"), MUSEUM_AUTHOR));
            put(hints, "sourcePage", Json.text(obj, "objectURL"));
            put(hints, "objectType", Json.text(obj, "classification"));
            out.add(new Candidate(objectId, imageUrl, hints));
        }
        return out;
    }

    @Override
    public FetchedAsset acquire(Candidate candidate) {
        HttpTransport.Response r = http.get(candidate.ref());
        byte[] bytes = r.body();
        if (bytes == null || bytes.length == 0) {
            throw new ApiHttpException("图片响应为空: " + candidate.ref(), 0);
        }
        String contentType = r.contentType() == null || r.contentType().isBlank()
                ? "image/jpeg" : r.contentType();
        String raw = "{\"source\":\"" + SOURCE + "\",\"externalId\":\"" + candidate.externalId()
                + "\",\"imageUrl\":\"" + candidate.ref() + "\"}";
        return new FetchedAsset(bytes, contentType, raw);
    }

    @Override
    public NormalizedItem normalize(Candidate candidate, FetchedAsset asset) {
        ImageDimensions.Size size = ImageDimensions.of(asset.bytes());
        Map<String, String> h = candidate.hints();
        return NormalizedItem.builder()
                .source(SOURCE)
                .externalId(candidate.externalId())
                .title(h.getOrDefault("title", "Untitled"))
                .author(h.get("author"))
                .sourcePage(h.get("sourcePage"))
                .width(size.width())
                .height(size.height())
                .mediaType("image")
                .license(LICENSE)
                .licenseUrl(LICENSE_URL)
                .rightsFlags(RightsFlags.publicDomain())
                .categoryHint("art")
                .originalUrl(candidate.ref())
                .build();
    }

    private static String firstNonNull(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                return v;
            }
        }
        return null;
    }

    private static void put(Map<String, String> map, String key, String value) {
        if (value != null && !value.isBlank()) {
            map.put(key, value.trim());
        }
    }
}
