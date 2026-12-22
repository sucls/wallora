package com.cycads.app.wallora.ingest.adapter.site;

import com.cycads.app.wallora.ingest.error.IngestException;
import com.cycads.app.wallora.ingest.model.SyncPolicy;
import com.cycads.app.wallora.ingest.support.SourceKeys;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 站点型（HTML）适配器的声明式配置：一个站点一份配置，不写一个 Java 类。
 *
 * <p>字段含义见方案 6.2.1 与 ADR-009。默认值刻意保守：
 * 权利默认为「不可再分发」（{@code redistributable=false}）、需署名、单页抓取、带抓取间隔；
 * 且 {@code license} 必填——不允许「忘记填许可」的站点上线抓取。
 *
 * <p>选择器写法（{@code itemSelector} 等全部字段）：默认 CSS；以 {@code xpath:} 开头按 XPath 解释，
 * 以 {@code css:} 开头等价于默认（见 {@code support.Selectors}）。
 *
 * <p>ADR-009 扩展（均可选，缺省行为与旧配置完全兼容）：
 * <ul>
 *   <li>{@code headers}：列表 / 详情 / 图片请求统一附加的请求头（如 Cookie、Referer），值支持
 *       {@code ${ENV}} 环境变量引用，密钥不入库；</li>
 *   <li>{@code pagination}：{@code page}（{page} 递增，默认）/ {@code offset}（{offset} 按步长递增）/
 *       {@code next-link}（按下一页链接翻页）；{@code maxPages} 仍为总页数上限；</li>
 *   <li>{@code imageAttrs} / {@code detailImageAttrs}：图片地址属性回退顺序（如
 *       {@code [data-original, src]}），取第一个非空属性；</li>
 *   <li>{@code maxImages}：每条目最多取多少张图（默认 1）；大于 1 时详情页多图在 discover 阶段
 *       解析并按 链接哈希 + "#序号" 展开成多个候选；</li>
 *   <li>{@code loginDetectSelector} / {@code loginError}：页面命中登录页特征即失败并提示
 *       「登录态失效」，不再静默返回 0 条；</li>
 *   <li>{@code extraFields}：标签/键 → 选择器，抽取来源侧扩展属性写入 {@code extra}（落 provenance.remote）。</li>
 * </ul>
 */
public record SiteProfile(
        String name,
        String displayName,
        String listUrlTemplate,
        String itemSelector,
        String linkSelector,
        String linkAttr,
        String imageSelector,
        String imageAttr,
        String titleSelector,
        String authorSelector,
        String detailImageSelector,
        String detailImageAttr,
        int maxPages,
        String userAgent,
        String license,
        String licenseUrl,
        boolean redistributable,
        Boolean attributionRequired,
        Long delayMs,
        /** 定时采集策略（可选）；写了 sync 块即参与调度，enabled=false 可关闭。 */
        SyncPolicy sync,
        /** 附加请求头（Cookie / Referer 等），值支持 ${ENV}；应用到列表、详情与图片下载。 */
        Map<String, String> headers,
        /** 翻页策略（可选）；缺省沿用 {page} 从 1 递增的旧行为。 */
        SitePagination pagination,
        /** 列表页图片属性回退顺序（可选）；为空时使用 imageAttr。 */
        List<String> imageAttrs,
        /** 详情页图片属性回退顺序（可选）；为空时使用 detailImageAttr。 */
        List<String> detailImageAttrs,
        /** 每条目最多取多少张图；默认 1（旧行为），大于 1 时展开多候选。 */
        Integer maxImages,
        /** 登录页特征选择器（CSS / xpath:）；命中即判定登录态失效。 */
        String loginDetectSelector,
        /** 登录态失效时的错误信息（可选）。 */
        String loginError,
        /** 来源侧扩展属性：键 → 选择器（在列表项内取值，落 extra）。 */
        Map<String, String> extraFields
) {

    public static final String DEFAULT_USER_AGENT = "WalloraBot/0.1 (+https://wallora.example/bot)";
    public static final String DEFAULT_LOGIN_ERROR = "登录态失效或需要登录";
    private static final int MAX_IMAGES_CAP = 50;

    /**
     * 翻页策略。
     *
     * @param mode         page（{page} = start + 页序 × step）/ offset（{offset} 同理）/ next-link（跟随下一页链接）
     * @param start        起始值；page 默认 1，offset 默认 0
     * @param step         步长；page 默认 1，offset 必填
     * @param nextSelector next-link 模式下「下一页」元素选择器
     * @param nextAttr     next-link 模式下取链接的属性，默认 href
     */
    public record SitePagination(String mode, Integer start, Integer step,
                                 String nextSelector, String nextAttr) {

        public SitePagination {
            String m = (mode == null || mode.isBlank()) ? "page" : mode.trim().toLowerCase(Locale.ROOT);
            if (!Set.of("page", "offset", "next-link").contains(m)) {
                throw IngestException.illegalArgument("site pagination.mode 仅支持 page / offset / next-link: " + mode);
            }
            mode = m;
            nextSelector = blankToNull(nextSelector);
            nextAttr = blankToNull(nextAttr);
            if (start != null && start < 0) {
                throw IngestException.illegalArgument("site pagination.start 不可为负");
            }
            if (step != null && step <= 0) {
                throw IngestException.illegalArgument("site pagination.step 必须为正数");
            }
            if ("next-link".equals(m)) {
                if (nextSelector == null) {
                    throw IngestException.illegalArgument("site pagination.mode=next-link 必须配置 next-selector");
                }
                nextAttr = nextAttr == null ? "href" : nextAttr;
            }
        }

        public boolean offset() {
            return "offset".equals(mode);
        }

        public boolean nextLink() {
            return "next-link".equals(mode);
        }
    }

    public SiteProfile {
        if (!SourceKeys.isValid(name)) {
            throw IngestException.illegalArgument("站点 name 不合法（小写字母/数字/-/_，2-63 位）: " + name);
        }
        if (listUrlTemplate == null || listUrlTemplate.isBlank()) {
            throw IngestException.illegalArgument("站点 " + name + " 缺少 listUrlTemplate");
        }
        if (itemSelector == null || itemSelector.isBlank()) {
            throw IngestException.illegalArgument("站点 " + name + " 缺少 itemSelector");
        }
        if (license == null || license.isBlank()) {
            throw IngestException.illegalArgument("站点 " + name + " 必须填写 license（用于举证与展示）");
        }
        displayName = (displayName == null || displayName.isBlank()) ? name : displayName;
        linkSelector = (linkSelector == null || linkSelector.isBlank()) ? "a[href]" : linkSelector;
        linkAttr = (linkAttr == null || linkAttr.isBlank()) ? "href" : linkAttr;
        imageSelector = (imageSelector == null || imageSelector.isBlank()) ? "img" : imageSelector;
        imageAttr = (imageAttr == null || imageAttr.isBlank()) ? "src" : imageAttr;
        detailImageAttr = (detailImageAttr == null || detailImageAttr.isBlank()) ? "src" : detailImageAttr;
        maxPages = maxPages <= 0 ? 1 : maxPages;
        userAgent = (userAgent == null || userAgent.isBlank()) ? DEFAULT_USER_AGENT : userAgent;
        headers = orderedStrings(headers, "headers", name);
        imageAttrs = normalizeAttrs(imageAttrs, "imageAttrs", name);
        detailImageAttrs = normalizeAttrs(detailImageAttrs, "detailImageAttrs", name);
        maxImages = maxImages == null || maxImages <= 0 ? 1 : Math.min(maxImages, MAX_IMAGES_CAP);
        loginDetectSelector = blankToNull(loginDetectSelector);
        loginError = blankToNull(loginError);
        extraFields = orderedStrings(extraFields, "extraFields", name);
        validatePagination(name, listUrlTemplate, pagination);
    }

    /** 是否要求署名：未显式配置时默认 true。 */
    public boolean requiresAttribution() {
        return attributionRequired == null || attributionRequired;
    }

    /** 两次请求的间隔；未配置默认 800ms，显式配 0 可用于测试。 */
    public long pauseMs() {
        return delayMs == null ? 800L : Math.max(0L, delayMs);
    }

    /** 列表页图片属性回退顺序：配置了 imageAttrs 用它，否则退化为单个 imageAttr。 */
    public List<String> imageAttrsOrDefault() {
        return imageAttrs.isEmpty() ? List.of(imageAttr) : imageAttrs;
    }

    /** 详情页图片属性回退顺序：配置了 detailImageAttrs 用它，否则退化为单个 detailImageAttr。 */
    public List<String> detailImageAttrsOrDefault() {
        return detailImageAttrs.isEmpty() ? List.of(detailImageAttr) : detailImageAttrs;
    }

    public String loginErrorOrDefault() {
        return loginError == null ? DEFAULT_LOGIN_ERROR : loginError;
    }

    public boolean multiImage() {
        return maxImages > 1;
    }

    private static void validatePagination(String name, String template, SitePagination pagination) {
        if (pagination == null) {
            if (template.contains("{offset}")) {
                throw IngestException.illegalArgument("站点 " + name + " 的 listUrlTemplate 使用了 {offset}，"
                        + "必须同时配置 pagination 块（mode: offset + step）");
            }
            return;
        }
        if (pagination.nextLink()) {
            return;
        }
        if (pagination.offset()) {
            if (pagination.step() == null) {
                throw IngestException.illegalArgument("站点 " + name + " 的 pagination.mode=offset 必须配置 step");
            }
            if (!template.contains("{offset}")) {
                throw IngestException.illegalArgument("站点 " + name + " 的 pagination.mode=offset 要求 listUrlTemplate 含 {offset}");
            }
            return;
        }
        if (!template.contains("{page}")) {
            throw IngestException.illegalArgument("站点 " + name + " 的 pagination.mode=page 要求 listUrlTemplate 含 {page}");
        }
    }

    private static Map<String, String> orderedStrings(Map<String, String> src, String label, String name) {
        if (src == null || src.isEmpty()) {
            return Map.of();
        }
        Map<String, String> out = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : src.entrySet()) {
            if (e.getKey() == null || e.getKey().isBlank() || e.getValue() == null) {
                throw IngestException.illegalArgument("站点 " + name + " 的 " + label + " 含空键或空值");
            }
            out.put(e.getKey(), e.getValue());
        }
        return Collections.unmodifiableMap(out);
    }

    private static List<String> normalizeAttrs(List<String> raw, String label, String name) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        Set<String> out = new LinkedHashSet<>();
        for (String a : raw) {
            if (a == null || a.isBlank()) {
                throw IngestException.illegalArgument("站点 " + name + " 的 " + label + " 含空属性名");
            }
            out.add(a.trim());
        }
        return List.copyOf(out);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
