package com.cycads.app.wallora.ingest.adapter.api;

import com.cycads.app.wallora.ingest.spi.AdapterType;
import com.cycads.app.wallora.ingest.model.Candidate;
import com.cycads.app.wallora.ingest.model.DiscoverRequest;
import com.cycads.app.wallora.ingest.model.FetchedAsset;
import com.cycads.app.wallora.ingest.spi.IngestAdapter;
import com.cycads.app.wallora.ingest.model.NormalizedItem;
import com.cycads.app.wallora.ingest.model.RightsFlags;
import com.cycads.app.wallora.ingest.model.SyncPolicy;
import com.cycads.app.wallora.ingest.support.ImageDimensions;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import com.cycads.app.wallora.ingest.adapter.api.http.ApiHttpException;
import com.cycads.app.wallora.ingest.adapter.api.http.HttpTransport;
import com.cycads.app.wallora.ingest.adapter.api.json.Json;
import com.cycads.app.wallora.ingest.adapter.api.json.JsonPaths;

/**
 * 声明式 API 适配器：按 {@link ApiProfile} 发 HTTP 请求并解析 JSON，不写 Java 类。
 *
 * <p>覆盖「方法 + URL + 查询参数 + 请求头 + 请求体 + 翻页 + 字段路径」的常见 REST/JSON 接口；
 * 需要签名算法、OAuth 刷新、GraphQL 变量拼装等特殊逻辑的源，仍写专用适配器类（如 Cleveland / NASA / Met）。
 *
 * <p>三条与站点型一致的硬约束：
 * <ol>
 *   <li>权利默认受限：{@code redistributable=false} 时 {@link RightsFlags} 全禁分发，入库即 PRIVATE；
 *       配置了 {@code licenseField} 时还必须命中 {@code licenseAllowed} 才可分发；</li>
 *   <li>请求有间隔（{@code delayMs}，默认 500ms），4xx 不重试；</li>
 *   <li>发现请求的请求头（可能含密钥）不会自动带给图片下载，除非显式配置 {@code imageHeaders}。</li>
 * </ol>
 */
public class DeclarativeApiAdapter implements IngestAdapter {

    private static final int HARD_MAX = 100;
    private static final String HINTS_IMAGE = "image";
    private static final String HINTS_LICENSE = "licenseStatus";

    private final ApiProfile profile;
    private final HttpTransport http;
    private final Map<String, String> params;
    private final Map<String, String> headers;
    private final Map<String, String> imageHeaders;

    public DeclarativeApiAdapter(ApiProfile profile, HttpTransport http, Function<String, String> env) {
        this.profile = profile;
        this.http = http;
        this.params = EnvResolver.resolve(profile.params(), "params", profile.name(), env);
        this.headers = EnvResolver.resolve(profile.headers(), "headers", profile.name(), env);
        this.imageHeaders = EnvResolver.resolve(profile.imageHeaders(), "imageHeaders", profile.name(), env);
    }

    @Override
    public String sourceKey() {
        return profile.name();
    }

    @Override
    public AdapterType adapterType() {
        return AdapterType.API;
    }

    @Override
    public Optional<SyncPolicy> syncPolicy() {
        return Optional.ofNullable(profile.sync());
    }

    @Override
    public List<Candidate> discover(DiscoverRequest request) {
        int limit = request.maxResults() <= 0
                ? profile.pagination().defaultSize()
                : Math.min(request.maxResults(), HARD_MAX);
        String query = request.query() == null ? "" : request.query();
        int page = startPage(request.cursor());
        List<Candidate> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (int fetched = 0; fetched < profile.pagination().maxPages() && out.size() < limit; fetched++, page++) {
            if (fetched > 0) {
                pause();
            }
            int pageSize = pageSize(limit);
            JsonNode items = fetchItems(query, page, pageSize, limit);
            if (items.isEmpty()) {
                break;
            }
            collect(items, limit, seen, out);
            if (!profile.pagination().paged() || items.size() < pageSize) {
                break;
            }
        }
        return out;
    }

    @Override
    public FetchedAsset acquire(Candidate candidate) {
        if (candidate.ref() == null || candidate.ref().isBlank()) {
            throw new ApiHttpException("候选缺少图片地址: " + candidate.externalId(), 0);
        }
        pause();
        HttpTransport.Response r = http.send(new HttpTransport.Request("GET", candidate.ref(), imageHeaders, null));
        byte[] bytes = r.body();
        if (bytes == null || bytes.length == 0) {
            throw new ApiHttpException("图片响应为空: " + candidate.ref(), r.status());
        }
        String contentType = r.contentType() == null || r.contentType().isBlank()
                ? "image/jpeg" : r.contentType();
        return new FetchedAsset(bytes, contentType, rawMeta(candidate));
    }

    @Override
    public NormalizedItem normalize(Candidate candidate, FetchedAsset asset) {
        ImageDimensions.Size size = ImageDimensions.of(asset.bytes());
        boolean distributable = profile.redistributable() && licenseAllows(candidate);
        RightsFlags flags = new RightsFlags(distributable, distributable, distributable,
                profile.requiresAttribution(), null, null, null);
        String title = candidate.hints().get("title");
        if (title == null || title.isBlank()) {
            title = candidate.externalId();
        }
        return NormalizedItem.builder()
                .source(profile.name())
                .externalId(candidate.externalId())
                .title(title)
                .author(candidate.hints().get("author"))
                .sourcePage(candidate.hints().get("sourcePage"))
                .width(size.width())
                .height(size.height())
                .mediaType("image")
                .license(profile.license())
                .licenseUrl(profile.licenseUrl())
                .rightsFlags(flags)
                .categoryHint(profile.categoryHint())
                .provenance("{\"via\":\"api-decl\",\"profile\":\"" + profile.name() + "\"}")
                .build();
    }

    private int startPage(String cursor) {
        if (cursor == null || cursor.isBlank()) {
            return profile.pagination().startPage();
        }
        try {
            return Math.max(profile.pagination().startPage(), Integer.parseInt(cursor.trim()));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("分页游标非法（应为页码）: " + cursor);
        }
    }

    private int pageSize(int limit) {
        return profile.pagination().paged() ? Math.min(profile.pagination().defaultSize(), limit) : limit;
    }

    private JsonNode fetchItems(String query, int page, int pageSize, int limit) {
        Map<String, String> vars = Map.of(
                "query", query,
                "page", String.valueOf(page),
                "pageSize", String.valueOf(pageSize),
                "maxResults", String.valueOf(limit));
        String url = buildUrl(vars);
        String body = "POST".equals(profile.method()) ? renderBody(profile.body(), vars) : null;
        HttpTransport.Response response = http.send(new HttpTransport.Request(profile.method(), url, headers, body));
        JsonNode root = JsonPaths.parse(response.text());
        JsonNode items = JsonPaths.at(root, profile.itemsPath());
        if (items == null || !items.isArray()) {
            throw new ApiHttpException("响应中找不到数组 " + profile.itemsPath() + ": " + url, response.status());
        }
        return items;
    }

    private String buildUrl(Map<String, String> vars) {
        StringBuilder url = new StringBuilder(profile.baseUrl()).append(profile.path());
        if (params.isEmpty()) {
            return url.toString();
        }
        url.append('?');
        boolean first = true;
        for (Map.Entry<String, String> e : params.entrySet()) {
            if (!first) {
                url.append('&');
            }
            first = false;
            url.append(encode(e.getKey())).append('=').append(render(e.getValue(), vars, true));
        }
        return url.toString();
    }

    /** 渲染模板；urlEncode=true 时对字面量与替换值分别编码（避免对已编码内容二次编码）。 */
    static String render(String template, Map<String, String> vars, boolean urlEncode) {
        Matcher m = ApiProfile.PLACEHOLDER.matcher(template);
        StringBuilder sb = new StringBuilder();
        int last = 0;
        while (m.find()) {
            String literal = template.substring(last, m.start());
            sb.append(urlEncode ? encode(literal) : literal);
            sb.append(urlEncode ? encode(variable(m.group(1), vars)) : variable(m.group(1), vars));
            last = m.end();
        }
        String tail = template.substring(last);
        sb.append(urlEncode ? encode(tail) : tail);
        return sb.toString();
    }

    private static String variable(String name, Map<String, String> vars) {
        String value = vars.get(name);
        if (value == null) {
            throw new IllegalArgumentException("未知模板变量 {" + name + "}");
        }
        return value;
    }

    private String renderBody(Map<String, Object> body, Map<String, String> vars) {
        try {
            return Json.writeValueAsString(renderJsonValue(body, vars));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("请求体序列化失败", e);
        }
    }

    private static Object renderJsonValue(Object value, Map<String, String> vars) {
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> out = new LinkedHashMap<>();
            for (Map.Entry<?, ?> e : map.entrySet()) {
                out.put(String.valueOf(e.getKey()), renderJsonValue(e.getValue(), vars));
            }
            return out;
        }
        if (value instanceof List<?> list) {
            List<Object> out = new ArrayList<>(list.size());
            for (Object item : list) {
                out.add(renderJsonValue(item, vars));
            }
            return out;
        }
        if (value instanceof String s) {
            return renderJsonString(s, vars);
        }
        return value;
    }

    /** 纯占位符：数字型变量按 JSON 数字发送，query 仍为字符串；其余情况按文本插值。 */
    private static Object renderJsonString(String template, Map<String, String> vars) {
        Matcher m = ApiProfile.PLACEHOLDER.matcher(template);
        if (m.matches()) {
            String name = m.group(1);
            String value = variable(name, vars);
            if ("query".equals(name)) {
                return value;
            }
            try {
                return Integer.valueOf(value);
            } catch (NumberFormatException e) {
                return value;
            }
        }
        return render(template, vars, false);
    }

    private void collect(JsonNode items, int limit, Set<String> seen, List<Candidate> out) {
        for (JsonNode item : items) {
            if (out.size() >= limit) {
                break;
            }
            Candidate candidate = toCandidate(item, seen);
            if (candidate != null) {
                out.add(candidate);
            }
        }
    }

    private Candidate toCandidate(JsonNode item, Set<String> seen) {
        ApiProfile.Fields fields = profile.fields();
        String id = JsonPaths.firstText(item, List.of(fields.externalId()));
        String image = absoluteUrl(JsonPaths.firstText(item, fields.imageUrl()));
        if (id == null || image == null || !seen.add(id)) {
            return null;
        }
        Map<String, String> hints = new LinkedHashMap<>();
        hints.put(HINTS_IMAGE, image);
        putIfPresent(hints, "title", JsonPaths.textAt(item, fields.title()));
        putIfPresent(hints, "author", JsonPaths.textAt(item, fields.author()));
        putIfPresent(hints, "sourcePage", JsonPaths.textAt(item, fields.sourcePage()));
        if (profile.licenseField() != null) {
            putIfPresent(hints, HINTS_LICENSE, JsonPaths.textAt(item, profile.licenseField()));
        }
        return new Candidate(id, image, hints);
    }

    private String absoluteUrl(String url) {
        if (url == null || url.isBlank()) {
            return null;
        }
        try {
            return URI.create(profile.baseUrl() + "/").resolve(url.trim()).toString();
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private boolean licenseAllows(Candidate candidate) {
        if (profile.licenseField() == null) {
            return true;
        }
        String actual = candidate.hints().get(HINTS_LICENSE);
        if (actual == null) {
            return false;
        }
        return profile.licenseAllowed().stream().anyMatch(v -> v.equalsIgnoreCase(actual.trim()));
    }

    private String rawMeta(Candidate candidate) {
        Map<String, String> meta = new LinkedHashMap<>();
        meta.put("source", profile.name());
        meta.put("externalId", candidate.externalId());
        meta.put("imageUrl", candidate.ref());
        candidate.hints().forEach(meta::putIfAbsent);
        try {
            return Json.writeValueAsString(meta);
        } catch (JsonProcessingException e) {
            return null;
        }
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static void putIfPresent(Map<String, String> map, String key, String value) {
        if (value != null && !value.isBlank()) {
            map.put(key, value);
        }
    }

    private void pause() {
        long ms = profile.pauseMs();
        if (ms <= 0) {
            return;
        }
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
