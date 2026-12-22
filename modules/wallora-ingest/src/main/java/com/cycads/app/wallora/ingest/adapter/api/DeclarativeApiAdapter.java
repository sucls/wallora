package com.cycads.app.wallora.ingest.adapter.api;

import com.cycads.app.wallora.ingest.error.IngestException;
import com.cycads.app.wallora.ingest.adapter.api.http.ApiHttpException;
import com.cycads.app.wallora.ingest.adapter.api.http.HttpTransport;
import com.cycads.app.wallora.ingest.adapter.api.json.Json;
import com.cycads.app.wallora.ingest.adapter.api.json.JsonPaths;
import com.cycads.app.wallora.ingest.model.Candidate;
import com.cycads.app.wallora.ingest.model.DiscoverRequest;
import com.cycads.app.wallora.ingest.model.FetchedAsset;
import com.cycads.app.wallora.ingest.model.NormalizedItem;
import com.cycads.app.wallora.ingest.model.RightsFlags;
import com.cycads.app.wallora.ingest.model.SyncPolicy;
import com.cycads.app.wallora.ingest.spi.AdapterType;
import com.cycads.app.wallora.ingest.spi.IngestAdapter;
import com.cycads.app.wallora.ingest.support.EnvResolver;
import com.cycads.app.wallora.ingest.support.ImageDimensions;
import lombok.extern.slf4j.Slf4j;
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

/**
 * 声明式 API 适配器：按 {@link ApiProfile} 发 HTTP 请求并解析 JSON，不写 Java 类。
 *
 * <p>覆盖「方法 + URL + 查询参数 + 请求头 + 请求体 + 翻页 + 字段路径」的常见 REST/JSON 接口；
 * 需要签名算法、OAuth 刷新、GraphQL 变量拼装等特殊逻辑的源，仍写专用适配器类（如 Cleveland / NASA / Met）。
 *
 * <p>ADR-009 能力：翻页支持 {@code page} / {@code offset} / {@code cursor} 三种模式（游标从响应 JSON
 * 路径读取）；{@code fields.imagesPath} 把数组展开为多个候选；{@code fields.extra} 抽取来源侧属性；
 * body 字符串同样解析 {@code ${ENV}}。
 *
 * <p>三条与站点型一致的硬约束：
 * <ol>
 *   <li>权利默认受限：{@code redistributable=false} 时 {@link RightsFlags} 全禁分发，入库即 PRIVATE；
 *       配置了 {@code licenseField} 时还必须命中 {@code licenseAllowed} 才可分发；</li>
 *   <li>请求有间隔（{@code delayMs}，默认 500ms），4xx 不重试；</li>
 *   <li>发现请求的请求头（可能含密钥）不会自动带给图片下载，除非显式配置 {@code imageHeaders}。</li>
 * </ol>
 */
@Slf4j
public class DeclarativeApiAdapter implements IngestAdapter {

    private static final int HARD_MAX = 100;
    private static final String HINTS_IMAGE = "image";
    private static final String HINTS_LICENSE = "licenseStatus";
    private static final String HINTS_EXTRA_PREFIX = "extra:";

    private record Page(JsonNode root, JsonNode items) {
    }

    private final ApiProfile profile;
    private final HttpTransport http;
    private final Function<String, String> env;
    private final Map<String, String> params;
    private final Map<String, String> headers;
    private final Map<String, String> imageHeaders;

    public DeclarativeApiAdapter(ApiProfile profile, HttpTransport http, Function<String, String> env) {
        this.profile = profile;
        this.http = http;
        this.env = env;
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
        List<Candidate> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        if (log.isTraceEnabled()) {
            log.trace("声明式 API 发现开始: source={} hasQuery={} limit={} cursorMode={}",
                    profile.name(), !query.isBlank(), limit, profile.pagination().cursor());
        }
        if (profile.pagination().cursor()) {
            discoverCursor(query, request.cursor(), limit, seen, out);
        } else {
            discoverPaged(query, request.cursor(), limit, seen, out);
        }
        log.trace("声明式 API 发现完成: source={} 候选数={}", profile.name(), out.size());
        return out;
    }

    private void discoverPaged(String query, String cursor, int limit, Set<String> seen, List<Candidate> out) {
        ApiProfile.Pagination pg = profile.pagination();
        int value = initialValue(pg, cursor);
        for (int idx = 0; idx < pg.maxPages() && out.size() < limit; idx++) {
            if (idx > 0) {
                pause();
            }
            int pageSize = pageSize(limit);
            Map<String, String> vars = pagedVars(query, pg, value, idx, pageSize, limit);
            Page page = fetchPage(vars);
            if (page.items().isEmpty()) {
                break;
            }
            collect(page.items(), limit, seen, out);
            if (!pg.paged() || page.items().size() < pageSize) {
                break;
            }
            value += pg.offset() ? pg.defaultSize() : 1;
        }
    }

    private void discoverCursor(String query, String startCursor, int limit, Set<String> seen, List<Candidate> out) {
        ApiProfile.Pagination pg = profile.pagination();
        String token = startCursor == null || startCursor.isBlank() ? null : startCursor;
        Set<String> usedCursors = new HashSet<>();
        if (token != null) {
            usedCursors.add(token);
        }
        for (int idx = 0; idx < pg.maxPages() && out.size() < limit; idx++) {
            if (idx > 0) {
                pause();
            }
            int pageSize = pageSize(limit);
            Map<String, String> vars = cursorVars(query, token, idx, pageSize, limit);
            Page page = fetchPage(vars);
            if (page.items().isEmpty()) {
                break;
            }
            collect(page.items(), limit, seen, out);
            String next = pg.cursorPath() == null ? null : JsonPaths.textAt(page.root(), pg.cursorPath());
            if (next == null || next.isBlank() || !usedCursors.add(next)) {
                break;
            }
            token = next;
        }
    }

    private Map<String, String> pagedVars(String query, ApiProfile.Pagination pg, int value,
                                          int idx, int pageSize, int limit) {
        Map<String, String> vars = new LinkedHashMap<>();
        vars.put("query", query);
        vars.put("page", String.valueOf(pg.offset() ? idx + 1 : value));
        vars.put("pageSize", String.valueOf(pageSize));
        vars.put("maxResults", String.valueOf(limit));
        vars.put("offset", pg.offset() ? String.valueOf(value) : "");
        vars.put("cursor", "");
        return vars;
    }

    private Map<String, String> cursorVars(String query, String token, int idx, int pageSize, int limit) {
        Map<String, String> vars = new LinkedHashMap<>();
        vars.put("query", query);
        vars.put("page", String.valueOf(idx + 1));
        vars.put("pageSize", String.valueOf(pageSize));
        vars.put("maxResults", String.valueOf(limit));
        vars.put("offset", "");
        vars.put("cursor", token == null ? "" : token);
        return vars;
    }

    @Override
    public FetchedAsset acquire(Candidate candidate) {
        if (candidate.ref() == null || candidate.ref().isBlank()) {
            throw new ApiHttpException("候选缺少图片地址: " + candidate.externalId(), 0);
        }
        pause();
        HttpTransport.Response r = http.send(new HttpTransport.Request("GET", candidate.ref(), imageHeaders, null));
        log.trace("声明式 API 取图: source={} externalId={} status={} contentType={}",
                profile.name(), candidate.externalId(), r.status(), r.contentType());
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
                .originalUrl(candidate.ref())
                .extra(extraOf(candidate))
                .provenance("{\"via\":\"api-decl\",\"profile\":\"" + profile.name() + "\"}")
                .build();
    }

    private static Map<String, Object> extraOf(Candidate candidate) {
        Map<String, Object> extra = new LinkedHashMap<>();
        candidate.hints().forEach((k, v) -> {
            if (k.startsWith(HINTS_EXTRA_PREFIX) && k.length() > HINTS_EXTRA_PREFIX.length()) {
                extra.put(k.substring(HINTS_EXTRA_PREFIX.length()), v);
            }
        });
        return extra;
    }

    private int initialValue(ApiProfile.Pagination pg, String cursor) {
        if (cursor == null || cursor.isBlank()) {
            return pg.startPage();
        }
        try {
            return Math.max(pg.startPage(), Integer.parseInt(cursor.trim()));
        } catch (NumberFormatException e) {
            throw IngestException.illegalArgument("分页游标非法（应为页码/偏移量）", cursor);
        }
    }

    private int pageSize(int limit) {
        return profile.pagination().paged() ? Math.min(profile.pagination().defaultSize(), limit) : limit;
    }

    private Page fetchPage(Map<String, String> vars) {
        String url = buildUrl(vars);
        String body = "POST".equals(profile.method()) ? renderBody(profile.body(), vars) : null;
        HttpTransport.Response response = http.send(new HttpTransport.Request(profile.method(), url, headers, body));
        log.trace("声明式 API 列表响应: source={} method={} status={} bytes={}",
                profile.name(), profile.method(), response.status(),
                response.text() == null ? 0 : response.text().length());
        JsonNode root = JsonPaths.parse(response.text());
        JsonNode items = JsonPaths.at(root, profile.itemsPath());
        if (items == null || !items.isArray()) {
            throw new ApiHttpException("响应中找不到数组 " + profile.itemsPath() + ": " + url, response.status());
        }
        return new Page(root, items);
    }

    private String buildUrl(Map<String, String> vars) {
        StringBuilder url = new StringBuilder(profile.baseUrl()).append(profile.path());
        if (params.isEmpty()) {
            return url.toString();
        }
        url.append('?');
        boolean first = true;
        for (Map.Entry<String, String> e : params.entrySet()) {
            if (skipEmptyCursorParam(e, vars)) {
                continue;
            }
            if (!first) {
                url.append('&');
            }
            first = false;
            url.append(encode(e.getKey())).append('=').append(render(e.getValue(), vars, true));
        }
        return url.toString();
    }

    /** cursor 模式首轮没有游标时不发送游标参数（按参数名或 {cursor} 模板识别）。 */
    private boolean skipEmptyCursorParam(Map.Entry<String, String> e, Map<String, String> vars) {
        ApiProfile.Pagination pg = profile.pagination();
        if (!pg.cursor() || !vars.getOrDefault("cursor", "").isBlank()) {
            return false;
        }
        return e.getKey().equals(pg.cursorParam()) || e.getValue().trim().equals("{cursor}");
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
            throw IngestException.illegalArgument("未知模板变量 {" + name + "}");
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

    private Object renderJsonValue(Object value, Map<String, String> vars) {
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
            String withEnv = EnvResolver.resolveValue(s, "body", profile.name(), env);
            return renderJsonString(withEnv, vars);
        }
        return value;
    }

    /** 纯占位符：数字型变量按 JSON 数字发送，query 仍为字符串；其余情况按文本插值。 */
    private Object renderJsonString(String template, Map<String, String> vars) {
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
            for (Candidate candidate : toCandidates(item, seen)) {
                if (out.size() >= limit) {
                    break;
                }
                out.add(candidate);
            }
        }
    }

    private List<Candidate> toCandidates(JsonNode item, Set<String> seen) {
        ApiProfile.Fields fields = profile.fields();
        String id = JsonPaths.firstText(item, List.of(fields.externalId()));
        if (id == null) {
            return List.of();
        }
        Map<String, String> hints = commonHints(item, fields);
        if (fields.imagesPath() != null) {
            return expandImages(item, id, fields, hints, seen);
        }
        String image = absoluteUrl(JsonPaths.firstText(item, fields.imageUrl()));
        if (image == null || !seen.add(id)) {
            return List.of();
        }
        hints.put(HINTS_IMAGE, image);
        return List.of(new Candidate(id, image, hints));
    }

    private Map<String, String> commonHints(JsonNode item, ApiProfile.Fields fields) {
        Map<String, String> hints = new LinkedHashMap<>();
        putIfPresent(hints, "title", JsonPaths.textAt(item, fields.title()));
        putIfPresent(hints, "author", JsonPaths.textAt(item, fields.author()));
        putIfPresent(hints, "sourcePage", JsonPaths.textAt(item, fields.sourcePage()));
        if (profile.licenseField() != null) {
            putIfPresent(hints, HINTS_LICENSE, JsonPaths.textAt(item, profile.licenseField()));
        }
        fields.extra().forEach((key, path) -> putIfPresent(hints, HINTS_EXTRA_PREFIX + key,
                JsonPaths.textAt(item, path)));
        return hints;
    }

    private List<Candidate> expandImages(JsonNode item, String id, ApiProfile.Fields fields,
                                         Map<String, String> hints, Set<String> seen) {
        JsonNode array = JsonPaths.at(item, fields.imagesPath());
        if (array == null || !array.isArray()) {
            return List.of();
        }
        List<Candidate> out = new ArrayList<>();
        int index = 0;
        for (JsonNode element : array) {
            index++;
            String raw = fields.imageItemPath() != null
                    ? JsonPaths.textAt(element, fields.imageItemPath())
                    : scalarText(element);
            String image = absoluteUrl(raw);
            String externalId = id + "#" + index;
            if (image == null || !seen.add(externalId)) {
                continue;
            }
            Map<String, String> h = new LinkedHashMap<>(hints);
            h.put(HINTS_IMAGE, image);
            out.add(new Candidate(externalId, image, h));
        }
        return out;
    }

    private static String scalarText(JsonNode node) {
        if (node == null || node.isNull() || node.isMissingNode() || node.isContainerNode()) {
            return null;
        }
        String text = node.asText();
        return text == null || text.isBlank() ? null : text.trim();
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
