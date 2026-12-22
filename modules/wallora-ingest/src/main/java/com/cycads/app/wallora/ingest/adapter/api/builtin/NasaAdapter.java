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
 * NASA Image Library（images-api.nasa.gov）适配器。
 *
 * <p>接口：{@code GET /search?q=&media_type=image&page_size=}。
 * 图片资源地址从 {@code links} 中取 {@code rel=canonical}（即 {@code ~orig}），
 * 这是满足「长边 ≥ 1200」门槛的关键：{@code ~medium} 只有 1280px，横图裁切后不够用。
 *
 * <p>合规注意：NASA 影像一般为公有领域，但页面可能标注第三方版权素材；且不得暗示 NASA 背书。
 * 因此归一化时保留 {@code attributionRequired=true}，并在 provenance 写入复核提示。
 */
@Component
public class NasaAdapter implements IngestAdapter {

    public static final String SOURCE = "nasa";
    public static final String DEFAULT_BASE_URL = "https://images-api.nasa.gov";
    /** 图片资源主机与 API 主机不同：API 是 images-api，资源是 images-assets。 */
    public static final String DEFAULT_ASSET_BASE = "https://images-assets.nasa.gov";

    private static final String LICENSE = "NASA Media Usage Guidelines";
    private static final String LICENSE_URL = "https://www.nasa.gov/nasa-brand-center/images-and-media/";
    private static final String PROVENANCE =
            "{\"note\":\"NASA 影像可能含第三方版权素材，上架前按来源页复核；不得暗示 NASA 背书\"}";

    /** 公有领域 + 要求署名机构（credit NASA）。 */
    private static final RightsFlags NASA_RIGHTS = new RightsFlags(true, true, true, true, null, null, null);

    private final HttpTransport http;
    private final String baseUrl;
    private final String assetBase;

    public NasaAdapter() {
        this(new JdkHttpTransport(), DEFAULT_BASE_URL, DEFAULT_ASSET_BASE);
    }

    NasaAdapter(HttpTransport http, String baseUrl, String assetBase) {
        this.http = http;
        this.baseUrl = trimSlash(baseUrl);
        this.assetBase = trimSlash(assetBase);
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
            throw IngestException.illegalArgument("NASA 检索词不可为空");
        }
        int limit = Math.max(1, Math.min(request.maxResults(), 100));
        String url = baseUrl + "/search?q=" + URLEncoder.encode(request.query(), StandardCharsets.UTF_8)
                + "&media_type=image&page_size=" + limit;

        JsonNode root = Json.parse(http.get(url).text());
        JsonNode items = root.path("collection").path("items");
        if (!items.isArray()) {
            return List.of();
        }

        List<Candidate> out = new ArrayList<>();
        for (JsonNode item : items) {
            if (out.size() >= limit) {
                break;
            }
            JsonNode data = item.path("data").path(0);
            String nasaId = Json.text(data, "nasa_id");
            if (nasaId == null) {
                continue;
            }
            Map<String, String> hints = new LinkedHashMap<>();
            put(hints, "title", Json.text(data, "title"));
            put(hints, "author", firstNonNull(Json.text(data, "photographer"),
                    Json.text(data, "secondary_creator"),
                    Json.text(data, "center")));
            hints.put("sourcePage", "https://images.nasa.gov/details/" + nasaId);
            out.add(new Candidate(nasaId, imageUrl(item, nasaId), hints));
        }
        return out;
    }

    @Override
    public FetchedAsset acquire(Candidate candidate) {
        List<String> candidates = new ArrayList<>();
        if (candidate.ref() != null && !candidate.ref().isBlank()) {
            candidates.add(candidate.ref());
        }
        for (String suffix : List.of("~orig.jpg", "~large.jpg", "~medium.jpg")) {
            String u = assetBase + "/image/" + candidate.externalId() + "/" + candidate.externalId() + suffix;
            if (!candidates.contains(u)) {
                candidates.add(u);
            }
        }

        ApiHttpException last = null;
        for (String u : candidates) {
            try {
                HttpTransport.Response r = http.get(u);
                byte[] bytes = r.body();
                if (bytes != null && bytes.length > 0) {
                    String contentType = r.contentType() == null || r.contentType().isBlank()
                            ? "image/jpeg" : r.contentType();
                    String raw = "{\"source\":\"" + SOURCE + "\",\"externalId\":\"" + candidate.externalId()
                            + "\",\"imageUrl\":\"" + u + "\"}";
                    return new FetchedAsset(bytes, contentType, raw);
                }
            } catch (ApiHttpException e) {
                last = e;
                // 仅在 404 时尝试下一个尺寸；其他错误（403/5xx/网络）直接抛出，不浪费配额
                if (e.status() != 404) {
                    throw e;
                }
            }
        }
        throw last == null ? new ApiHttpException("NASA 图片不存在: " + candidate.externalId(), 404) : last;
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
                .rightsFlags(NASA_RIGHTS)
                .categoryHint("astronomy")
                .originalUrl(candidate.ref())
                .provenance(PROVENANCE)
                .build();
    }

    /** 优先取 links 中的 canonical（orig）；没有则按 NASA 资源命名规则拼 orig 地址。 */
    private String imageUrl(JsonNode item, String nasaId) {
        JsonNode links = item.path("links");
        if (links.isArray()) {
            for (JsonNode l : links) {
                String rel = Json.text(l, "rel");
                String href = Json.text(l, "href");
                if ("canonical".equals(rel) && href != null) {
                    return href;
                }
            }
        }
        return assetBase + "/image/" + nasaId + "/" + nasaId + "~orig.jpg";
    }

    private static String trimSlash(String v) {
        return v.endsWith("/") ? v.substring(0, v.length() - 1) : v;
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
