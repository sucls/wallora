package com.cycads.app.wallora.ingest.adapter.api;

import com.cycads.app.wallora.ingest.error.IngestException;
import com.cycads.app.wallora.ingest.support.SourceKeys;
import com.cycads.app.wallora.ingest.model.SyncPolicy;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import com.cycads.app.wallora.ingest.adapter.api.json.JsonPaths;

/**
 * API 型适配器的声明式配置：一个 HTTP 接口一份配置，不写 Java 类。
 *
 * <p>与 {@code SiteProfile} 同构，既可写在 YAML（{@code wallora.ingest.apis}），也可存于
 * {@code sources.config}（jsonb，kebab-case 键与 YAML 一致），由 {@code DeclarativeApiAdapter} 解释执行。
 *
 * <p>配置模型只抽象「请求」与「解析」两件事：
 * <ul>
 *   <li>请求：{@code method} / {@code baseUrl + path} / {@code params}（query string）/
 *       {@code headers} / POST 时的 {@code body}；</li>
 *   <li>解析：{@code itemsPath} 定位列表，{@code fields} 把条目字段映射到
 *       {@code Candidate}（externalId / imageUrl / title / author / sourcePage）。</li>
 * </ul>
 *
 * <p>模板变量：{@code {query}}、{@code {page}}、{@code {pageSize}}、{@code {maxResults}}、
 * {@code {offset}}、{@code {cursor}} 可用于 params 值与 body 字符串中；
 * {@code ${ENV_NAME}} 用于引用环境变量（密钥不入库、不入配置库），body 字符串同样解析。
 *
 * <p>默认值刻意保守：{@code redistributable=false}、{@code attributionRequired=true}、
 * 单页（{@code maxPages=1}）、{@code license} 必填；配置了 {@code licenseField} 时还必须给出
 * {@code licenseAllowed}，字段值不在允许列表内即降级为受限权利位（不可分发）。
 */
public record ApiProfile(
        String name,
        String displayName,
        /** 接口根地址，不含末尾斜杠。 */
        String baseUrl,
        /** 追加在 baseUrl 后的固定路径，如 /artworks/；可为空。 */
        String path,
        /** GET（默认）或 POST。 */
        String method,
        /** query string 参数，值支持模板变量与 ${ENV}；顺序即拼装顺序。 */
        Map<String, String> params,
        /** 发现请求的附加请求头，值支持 ${ENV}；不会自动带到图片下载请求。 */
        Map<String, String> headers,
        /** 图片下载请求的附加请求头，值支持 ${ENV}；默认不带，避免把密钥发往第三方图片主机。 */
        Map<String, String> imageHeaders,
        /** POST 请求的 JSON 请求体模板（值可为字符串/数字/嵌套对象/数组）。 */
        Map<String, Object> body,
        /** 翻页策略；不配 pageParam 时只发一次请求。 */
        Pagination pagination,
        /** 列表在响应 JSON 中的路径，如 data 或 result.items。 */
        String itemsPath,
        /** 条目字段到统一契约的映射。 */
        Fields fields,
        /** 可选的许可判定字段路径（条目内），与 licenseAllowed 配合决定是否可分发。 */
        String licenseField,
        /** licenseField 的允许值列表（忽略大小写）。 */
        List<String> licenseAllowed,
        /** 许可名称，必填；仅作展示与举证，判断一律看 RightsFlags。 */
        String license,
        String licenseUrl,
        /** 是否允许对外再分发；默认 false（入库即 PRIVATE）。 */
        boolean redistributable,
        /** 是否强制署名；未显式配置时默认 true。 */
        Boolean attributionRequired,
        String categoryHint,
        Long delayMs,
        /** 定时采集策略（可选）；写了 sync 块即参与调度，enabled=false 可关闭。 */
        SyncPolicy sync
) {

    public static final String DEFAULT_USER_AGENT = "WalloraBot/0.1 (+https://wallora.example/bot)";

    /** 支持的模板变量：未列出的占位符视为配置错误，避免拼错后把 "{q}" 原样发出去。 */
    static final List<String> KNOWN_VARS = List.of(
            "query", "page", "pageSize", "maxResults", "offset", "cursor");
    static final Pattern PLACEHOLDER = Pattern.compile("(?<!\\$)\\{([^}]*)\\}");

    /**
     * 翻页策略（ADR-009 扩展）。
     *
     * <ul>
     *   <li>{@code mode=page}（默认，pageParam 非空时）：按页码翻页，{page} = startPage + 页序 × 1；</li>
     *   <li>{@code mode=offset}：按偏移量翻页，{offset} = startPage（默认 0）+ 页序 × defaultSize；</li>
     *   <li>{@code mode=cursor}：游标翻页，从响应 JSON 的 {@code cursorPath} 读取下一页游标，
     *       空/缺失即停止；游标作为 {@code cursorParam} 查询参数发送（首轮无游标时不发送）；</li>
     *   <li>{@code mode=none}：不指定页码参数即单次请求（用 {@code {maxResults}} 控制条数）。</li>
     * </ul>
     *
     * @param mode        翻页模式 page / offset / cursor / none；为空时按 pageParam/cursorParam 推断
     * @param pageParam   页码（page 模式）或偏移量（offset 模式）参数名；为空表示不翻页
     * @param sizeParam   每页条数参数名，可为空（接口不支持时用 maxResults 一次取）
     * @param startPage   起始页码（page 模式默认 1）或起始偏移（offset 模式默认 0）
     * @param defaultSize 每页条数，默认 20；offset 模式下同时是偏移步长
     * @param maxPages    最多翻多少页，默认 1
     * @param cursorParam cursor 模式下游标参数名
     * @param cursorPath  cursor 模式读取下一页游标的响应 JSON 路径（如 meta.next_token）
     */
    public record Pagination(String mode, String pageParam, String sizeParam, int startPage,
                             int defaultSize, int maxPages, String cursorParam, String cursorPath) {

        public Pagination {
            mode = normalizeMode(mode, pageParam, cursorParam);
            if ("offset".equals(mode)) {
                startPage = startPage < 0 ? 0 : startPage;
            } else {
                startPage = startPage <= 0 ? 1 : startPage;
            }
            defaultSize = defaultSize <= 0 ? 20 : defaultSize;
            maxPages = maxPages <= 0 ? 1 : maxPages;
            cursorParam = blankToNull(cursorParam);
            cursorPath = blankToNull(cursorPath);
            if (("page".equals(mode) || "offset".equals(mode))
                    && (pageParam == null || pageParam.isBlank())) {
                throw IngestException.illegalArgument("pagination.mode=" + mode + " 必须配置 page-param");
            }
            if ("cursor".equals(mode) && cursorParam == null) {
                throw IngestException.illegalArgument("pagination.mode=cursor 必须配置 cursor-param");
            }
        }

        public boolean paged() {
            if ("cursor".equals(mode)) {
                return cursorParam != null;
            }
            return pageParam != null && !pageParam.isBlank();
        }

        public boolean cursor() {
            return "cursor".equals(mode);
        }

        public boolean offset() {
            return "offset".equals(mode);
        }

        private static String normalizeMode(String mode, String pageParam, String cursorParam) {
            String m = blankToNull(mode);
            if (m == null) {
                if (pageParam == null || pageParam.isBlank()) {
                    return cursorParam != null && !cursorParam.isBlank() ? "cursor" : "none";
                }
                return "page";
            }
            m = m.toLowerCase(Locale.ROOT);
            if (!Set.of("page", "offset", "cursor", "none").contains(m)) {
                throw IngestException.illegalArgument("pagination.mode 仅支持 page / offset / cursor / none: " + mode);
            }
            return m;
        }
    }

    /**
     * 字段映射：路径写法见 {@link JsonPaths}。externalId 与图片路径至少一个必填，
     * 其余字段缺失只影响元数据完整度。
     *
     * @param externalId    源内唯一 ID 的路径（必填）
     * @param imageUrl      单图原图地址路径列表，按顺序取第一个非空
     * @param title         标题路径
     * @param author        作者/机构路径
     * @param sourcePage    来源页地址路径（举证与回查用）
     * @param imagesPath    多图数组路径（如 attachments）；配置后按数组元素逐个产出候选，
     *                      externalId 为 {@code {externalId}#{序号}}（序号从 1 开始）
     * @param imageItemPath 数组元素的图片地址路径（如 url）；为空时元素本身按字符串 URL 解释
     * @param extra         来源侧扩展属性：键 → JSON 路径，落 NormalizedItem.extra → provenance.remote
     */
    public record Fields(String externalId, List<String> imageUrl, String title, String author,
                         String sourcePage, String imagesPath, String imageItemPath,
                         Map<String, String> extra) {

        public Fields {
            if (externalId == null || externalId.isBlank()) {
                throw IngestException.illegalArgument("fields.externalId 必填：它是幂等键的一半");
            }
            List<String> paths = imageUrl == null ? List.of()
                    : imageUrl.stream().filter(p -> p != null && !p.isBlank()).map(String::trim).toList();
            imagesPath = blankToNull(imagesPath);
            imageItemPath = blankToNull(imageItemPath);
            if (paths.isEmpty() && imagesPath == null) {
                throw IngestException.illegalArgument("fields.imageUrl 至少需要一个取值路径（或配置 fields.imagesPath）");
            }
            imageUrl = List.copyOf(paths);
            extra = orderedStrings(extra, "fields.extra");
        }
    }

    public ApiProfile {
        if (!SourceKeys.isValid(name)) {
            throw IngestException.illegalArgument("API 源 name 不合法（小写字母/数字/-/_，2-63 位）: " + name);
        }
        if (baseUrl == null || !(baseUrl.startsWith("http://") || baseUrl.startsWith("https://"))) {
            throw IngestException.illegalArgument("API 源 " + name + " 的 baseUrl 必须是 http(s) 地址");
        }
        displayName = (displayName == null || displayName.isBlank()) ? name : displayName;
        baseUrl = trimTrailingSlash(baseUrl);
        path = normalizePath(path);
        method = (method == null || method.isBlank()) ? "GET" : method.trim().toUpperCase(Locale.ROOT);
        if (!"GET".equals(method) && !"POST".equals(method)) {
            throw IngestException.illegalArgument("API 源 " + name + " 仅支持 GET / POST，实际: " + method);
        }
        params = orderedStrings(params, "params", name);
        headers = orderedStrings(headers, "headers", name);
        imageHeaders = orderedStrings(imageHeaders, "imageHeaders", name);
        body = copyMap(body);
        if ("POST".equals(method) && body.isEmpty()) {
            throw IngestException.illegalArgument("API 源 " + name + " 为 POST 时必须提供 body");
        }
        if ("GET".equals(method) && !body.isEmpty()) {
            throw IngestException.illegalArgument("API 源 " + name + " 为 GET 时不应配置 body");
        }
        pagination = pagination == null ? new Pagination(null, null, null, 1, 20, 1, null, null) : pagination;
        if (itemsPath == null || itemsPath.isBlank()) {
            throw IngestException.illegalArgument("API 源 " + name + " 缺少 itemsPath（列表在 JSON 中的路径）");
        }
        if (fields == null) {
            throw IngestException.illegalArgument("API 源 " + name + " 缺少 fields 字段映射");
        }
        if (license == null || license.isBlank()) {
            throw IngestException.illegalArgument("API 源 " + name + " 必须填写 license（用于举证与展示）");
        }
        licenseField = (licenseField == null || licenseField.isBlank()) ? null : licenseField.trim();
        List<String> allowed = licenseAllowed == null ? List.of()
                : licenseAllowed.stream().filter(v -> v != null && !v.isBlank()).map(String::trim).toList();
        if (licenseField != null && allowed.isEmpty()) {
            throw IngestException.illegalArgument("API 源 " + name + " 配置了 licenseField 就必须同时给出 licenseAllowed");
        }
        licenseAllowed = List.copyOf(allowed);
        checkTemplates(name, params, body);
    }

    /** 是否要求署名：未显式配置时默认 true。 */
    public boolean requiresAttribution() {
        return attributionRequired == null || attributionRequired;
    }

    /** 两次请求的间隔；未配置默认 500ms，显式配 0 可用于测试。 */
    public long pauseMs() {
        return delayMs == null ? 500L : Math.max(0L, delayMs);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static String trimTrailingSlash(String url) {
        String out = url.trim();
        while (out.endsWith("/")) {
            out = out.substring(0, out.length() - 1);
        }
        return out;
    }

    private static String normalizePath(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String p = raw.trim();
        if (!p.startsWith("/")) {
            p = "/" + p;
        }
        while (p.length() > 1 && p.endsWith("/")) {
            p = p.substring(0, p.length() - 1);
        }
        return "/".equals(p) ? "" : p;
    }

    /** 保留配置书写顺序（Map.copyOf 不保证顺序，会导致 URL 参数顺序抖动、测试不可复现）。 */
    private static Map<String, String> orderedStrings(Map<String, String> src, String label) {
        if (src == null || src.isEmpty()) {
            return Map.of();
        }
        Map<String, String> out = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : src.entrySet()) {
            if (e.getKey() == null || e.getKey().isBlank() || e.getValue() == null) {
                throw IngestException.illegalArgument(label + " 含空键或空值");
            }
            out.put(e.getKey(), e.getValue());
        }
        return Collections.unmodifiableMap(out);
    }

    /** 保留配置书写顺序（Map.copyOf 不保证顺序，会导致 URL 参数顺序抖动、测试不可复现）。 */
    private static Map<String, String> orderedStrings(Map<String, String> src, String label, String name) {
        if (src == null || src.isEmpty()) {
            return Map.of();
        }
        Map<String, String> out = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : src.entrySet()) {
            if (e.getKey() == null || e.getKey().isBlank() || e.getValue() == null) {
                throw IngestException.illegalArgument("API 源 " + name + " 的 " + label + " 含空键或空值");
            }
            out.put(e.getKey(), e.getValue());
        }
        return Collections.unmodifiableMap(out);
    }

    private static Map<String, Object> copyMap(Map<String, Object> src) {
        if (src == null || src.isEmpty()) {
            return Map.of();
        }
        return Collections.unmodifiableMap(new LinkedHashMap<>(src));
    }

    private static void checkTemplates(String name, Map<String, String> params, Map<String, Object> body) {
        for (Map.Entry<String, String> e : params.entrySet()) {
            checkTemplate(name, "params." + e.getKey(), e.getValue());
        }
        for (Map.Entry<String, Object> e : body.entrySet()) {
            checkBodyValue(name, "body." + e.getKey(), e.getValue());
        }
    }

    private static void checkBodyValue(String name, String where, Object value) {
        if (value instanceof String s) {
            checkTemplate(name, where, s);
        } else if (value instanceof Map<?, ?> map) {
            for (Map.Entry<?, ?> e : map.entrySet()) {
                checkBodyValue(name, where + "." + e.getKey(), e.getValue());
            }
        } else if (value instanceof List<?> list) {
            for (int i = 0; i < list.size(); i++) {
                checkBodyValue(name, where + "[" + i + "]", list.get(i));
            }
        }
    }

    private static void checkTemplate(String name, String where, String value) {
        Matcher m = PLACEHOLDER.matcher(value);
        while (m.find()) {
            String var = m.group(1);
            if (!KNOWN_VARS.contains(var)) {
                throw IngestException.illegalArgument("API 源 " + name + " 的 " + where
                        + " 使用了未知模板变量 {" + var + "}，可用: " + KNOWN_VARS);
            }
        }
    }

    /** 供测试与工具按名称列出全部可用模板变量。 */
    public static List<String> knownTemplateVars() {
        return new ArrayList<>(KNOWN_VARS);
    }
}
