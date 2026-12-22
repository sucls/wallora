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
 * Cleveland Museum of Art（Open Access API）适配器。
 *
 * <p>接口：{@code GET /api/artworks/?q=&cc0=1&has_image=1&limit=}。
 * 只收 {@code cc0=1} 的条目；即使接口返回非 CC0 条目，normalize 也会降级为受限权利位。
 *
 * <p>候选的 {@code ref} 是原图（print）URL，取不到时回退 web 图。
 */
@Component
public class ClevelandAdapter implements IngestAdapter {

    public static final String SOURCE = "cleveland";
    public static final String DEFAULT_BASE_URL = "https://openaccess-api.clevelandart.org/api";

    private static final String LICENSE = "CC0 1.0 Universal (Cleveland Museum of Art Open Access)";
    private static final String LICENSE_URL = "https://creativecommons.org/publicdomain/zero/1.0/";

    private final HttpTransport http;
    private final String baseUrl;

    public ClevelandAdapter() {
        this(new JdkHttpTransport(), DEFAULT_BASE_URL);
    }

    ClevelandAdapter(HttpTransport http, String baseUrl) {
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
            throw IngestException.illegalArgument("Cleveland 检索词不可为空");
        }
        int limit = Math.max(1, Math.min(request.maxResults(), 100));
        String url = baseUrl + "/artworks/?q=" + URLEncoder.encode(request.query(), StandardCharsets.UTF_8)
                + "&cc0=1&has_image=1&limit=" + limit;

        JsonNode root = Json.parse(http.get(url).text());
        JsonNode data = root.get("data");
        if (data == null || !data.isArray()) {
            return List.of();
        }

        List<Candidate> out = new ArrayList<>();
        for (JsonNode a : data) {
            if (out.size() >= limit) {
                break;
            }
            String id = Json.text(a, "id");
            String imageUrl = imageUrl(a);
            if (id == null || imageUrl == null) {
                continue;
            }
            Map<String, String> hints = new LinkedHashMap<>();
            put(hints, "title", Json.text(a, "title"));
            put(hints, "author", firstCreator(a));
            put(hints, "sourcePage", Json.text(a, "url"));
            put(hints, "licenseStatus", Json.text(a, "share_license_status"));
            put(hints, "objectType", Json.text(a, "type"));
            out.add(new Candidate(id, imageUrl, hints));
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
        boolean cc0 = "CC0".equalsIgnoreCase(h.get("licenseStatus"));
        RightsFlags rights = cc0 ? RightsFlags.publicDomain() : RightsFlags.restricted();
        String title = h.getOrDefault("title", "Untitled");
        return NormalizedItem.builder()
                .source(SOURCE)
                .externalId(candidate.externalId())
                .title(title)
                .author(h.get("author"))
                .sourcePage(h.get("sourcePage"))
                .width(size.width())
                .height(size.height())
                .mediaType("image")
                .license(LICENSE)
                .licenseUrl(LICENSE_URL)
                .rightsFlags(rights)
                .categoryHint("art")
                .originalUrl(candidate.ref())
                .build();
    }

    private static String imageUrl(JsonNode artwork) {
        JsonNode images = artwork.get("images");
        if (images == null || images.isNull()) {
            return null;
        }
        for (String key : new String[]{"print", "web", "full"}) {
            JsonNode node = images.get(key);
            String url = Json.text(node, "url");
            if (url != null) {
                return url;
            }
        }
        return null;
    }

    private static String firstCreator(JsonNode artwork) {
        JsonNode creators = artwork.get("creators");
        if (creators == null || !creators.isArray() || creators.isEmpty()) {
            return null;
        }
        return Json.text(creators.get(0), "description");
    }

    private static void put(Map<String, String> map, String key, String value) {
        if (value != null && !value.isBlank()) {
            map.put(key, value);
        }
    }
}
