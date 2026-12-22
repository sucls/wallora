package com.cycads.app.wallora.ingest.adapter.site;

import lombok.extern.slf4j.Slf4j;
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
import com.cycads.app.wallora.ingest.support.Selectors;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

/**
 * 站点型适配器：按 {@link SiteProfile} 的声明式选择器提取 HTML，一套代码适配所有无 API 的站点。
 *
 * <p>三条硬约束：
 * <ol>
 *   <li>抓取前过 {@link RobotsGuard}，Disallow 命中直接失败/跳过；</li>
 *   <li>每次请求之间按 {@code pauseMs} 间隔，避免压垮对方站点；</li>
 *   <li>权利位默认不可分发（{@code redistributable=false}），入库即 PRIVATE，不对外发布。</li>
 * </ol>
 *
 * <p>ADR-009 能力：选择器支持 {@code xpath:} 前缀；{@code headers}（Cookie / Referer，${ENV} 注入）
 * 应用于列表、详情与图片请求；{@code pagination} 支持 page / offset / next-link；属性回退取原始 src；
 * {@code maxImages > 1} 时详情页多图展开为多个候选；{@code loginDetectSelector} 命中即报登录态失效。
 *
 * <p>不支持的场景：需要 JavaScript 渲染的页面（列表由前端异步加载）。这种情况解析结果为空会自然失败，
 * 不要用「猜接口」的方式绕过；可在浏览器登录后通过 Push 通道收集。
 */
@Slf4j
public class SiteAdapter implements IngestAdapter {

    private static final String HINTS_IMAGE = "image";
    private static final String HINTS_EXTRA_PREFIX = "extra:";

    private final SiteProfile profile;
    private final HtmlFetcher fetcher;
    private final RobotsGuard robots;
    private final Map<String, String> headers;

    public SiteAdapter(SiteProfile profile, HtmlFetcher fetcher, RobotsGuard robots) {
        this(profile, fetcher, robots, System::getenv);
    }

    /** 测试/定制用：注入环境变量来源以解析 headers 中的 ${ENV}。 */
    public SiteAdapter(SiteProfile profile, HtmlFetcher fetcher, RobotsGuard robots,
                       Function<String, String> env) {
        this.profile = profile;
        this.fetcher = fetcher;
        this.robots = robots;
        this.headers = EnvResolver.resolve(profile.headers(), "headers", profile.name(), env);
    }

    @Override
    public String sourceKey() {
        return profile.name();
    }

    @Override
    public AdapterType adapterType() {
        return AdapterType.SITE;
    }

    @Override
    public Optional<SyncPolicy> syncPolicy() {
        return Optional.ofNullable(profile.sync());
    }

    @Override
    public List<Candidate> discover(DiscoverRequest request) {
        int max = request.maxResults() <= 0 ? 20 : request.maxResults();
        String query = request.query() == null ? "" : request.query();
        List<Candidate> out = new ArrayList<>();
        Set<String> seenLinks = new LinkedHashSet<>();
        log.trace("站点发现开始: source={} hasQuery={} max={} nextLink={}",
                profile.name(), !query.isBlank(), max,
                profile.pagination() != null && profile.pagination().nextLink());
        if (profile.pagination() != null && profile.pagination().nextLink()) {
            discoverByNextLink(query, max, seenLinks, out);
        } else {
            discoverByPages(query, max, seenLinks, out);
        }
        log.trace("站点发现完成: source={} 候选数={}", profile.name(), out.size());
        return out;
    }

    private void discoverByPages(String query, int max, Set<String> seenLinks, List<Candidate> out) {
        SiteProfile.SitePagination pg = profile.pagination();
        boolean offsetPaging = pg != null && pg.offset();
        boolean supportsPaging = offsetPaging || profile.listUrlTemplate().contains("{page}");
        int start = startValue(pg, offsetPaging);
        int step = stepValue(pg);
        for (int idx = 0; idx < profile.maxPages() && out.size() < max; idx++) {
            if (idx > 0) {
                pause();
            }
            String listUrl = buildListUrl(query, start + idx * step);
            Document doc = loadListPage(listUrl);
            collectCandidates(Selectors.select(doc, profile.itemSelector()), listUrl, max, seenLinks, out);
            if (!supportsPaging) {
                break;
            }
        }
    }

    private void discoverByNextLink(String query, int max, Set<String> seenLinks, List<Candidate> out) {
        SiteProfile.SitePagination pg = profile.pagination();
        String url = buildListUrl(query, startValue(pg, false));
        for (int idx = 0; idx < profile.maxPages() && out.size() < max && url != null; idx++) {
            if (idx > 0) {
                pause();
            }
            Document doc = loadListPage(url);
            collectCandidates(Selectors.select(doc, profile.itemSelector()), url, max, seenLinks, out);
            Element next = Selectors.selectFirst(doc, pg.nextSelector());
            String nextHref = next == null ? null : next.attr(pg.nextAttr());
            url = absolute(nextHref, url);
        }
    }

    private static int startValue(SiteProfile.SitePagination pg, boolean offset) {
        if (pg == null) {
            return 1;
        }
        if (pg.start() != null) {
            return pg.start();
        }
        return offset ? 0 : 1;
    }

    private static int stepValue(SiteProfile.SitePagination pg) {
        if (pg == null || pg.step() == null) {
            return 1;
        }
        return pg.step();
    }

    @Override
    public FetchedAsset acquire(Candidate candidate) {
        String imageUrl = resolveImageUrl(candidate);
        if (imageUrl == null || imageUrl.isBlank()) {
            throw new IngestFetchException("未解析到图片地址: " + candidate.ref());
        }
        pause();
        byte[] bytes = fetcher.getBytes(imageUrl, headers);
        return new FetchedAsset(bytes, contentType(imageUrl), imageUrl);
    }

    @Override
    public NormalizedItem normalize(Candidate candidate, FetchedAsset asset) {
        ImageDimensions.Size size = ImageDimensions.of(asset.bytes());
        boolean redistributable = profile.redistributable();
        // 站点来源默认权利受限：不填 redistributable=true 就永远是 PRIVATE（入库管道据权利位决定可见性）
        RightsFlags flags = new RightsFlags(redistributable, redistributable, redistributable,
                profile.requiresAttribution(), null, null, null);
        String title = candidate.hints().get("title");
        if (title == null || title.isBlank()) {
            title = candidate.ref();
        }
        return NormalizedItem.builder()
                .source(profile.name())
                .externalId(candidate.externalId())
                .title(title)
                .author(candidate.hints().get("author"))
                .sourcePage(candidate.ref())
                .width(size.width())
                .height(size.height())
                .mediaType("image")
                .license(profile.license())
                .licenseUrl(profile.licenseUrl())
                .rightsFlags(flags)
                .originalUrl(originalUrl(candidate, asset))
                .extra(extraOf(candidate))
                .provenance("{\"via\":\"site-html\",\"profile\":\"" + profile.name() + "\"}")
                .build();
    }

    /** 原图地址：列表页提取到时在 hints.image；详情页解析时 acquire 把它写进 rawMeta。 */
    private static String originalUrl(Candidate candidate, FetchedAsset asset) {
        String hinted = candidate.hints().get(HINTS_IMAGE);
        if (hinted != null && hinted.startsWith("http")) {
            return hinted;
        }
        String raw = asset.rawMeta();
        return raw != null && raw.startsWith("http") ? raw : null;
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

    // ------------------------------------------------------------------ page loading

    /** 列表页：先过 robots 再抓取；被 Disallow 直接失败，不静默跳过整批。 */
    private Document loadListPage(String listUrl) {
        if (!robots.isAllowed(listUrl, profile.userAgent())) {
            throw new IngestFetchException("robots.txt 禁止抓取: " + listUrl);
        }
        String html = fetcher.getText(listUrl, headers);
        log.trace("站点列表页抓取: source={} url={} htmlBytes={}",
                profile.name(), listUrl, html == null ? 0 : html.length());
        return parsePage(html, listUrl);
    }

    private Document parsePage(String html, String url) {
        Document doc = Jsoup.parse(html, url);
        checkLogin(doc, url);
        return doc;
    }

    /** 登录页特征检测：命中即明确报错，避免 200 登录页被静默解析成 0 条。 */
    private void checkLogin(Document doc, String url) {
        if (profile.loginDetectSelector() == null) {
            return;
        }
        if (Selectors.selectFirst(doc, profile.loginDetectSelector()) != null) {
            throw new IngestFetchException(profile.loginErrorOrDefault() + ": " + url);
        }
    }

    private void collectCandidates(Elements items, String listUrl, int max,
                                   Set<String> seenLinks, List<Candidate> out) {
        for (Element item : items) {
            if (out.size() >= max) {
                break;
            }
            for (Candidate candidate : toCandidates(item, listUrl, seenLinks)) {
                if (out.size() >= max) {
                    break;
                }
                out.add(candidate);
            }
        }
    }

    private List<Candidate> toCandidates(Element item, String listUrl, Set<String> seenLinks) {
        Element linkEl = Selectors.selectFirst(item, profile.linkSelector());
        if (linkEl == null) {
            return List.of();
        }
        String link = absolute(linkEl.attr(profile.linkAttr()), listUrl);
        if (link == null || !seenLinks.add(link) || !robots.isAllowed(link, profile.userAgent())) {
            return List.of();
        }
        Map<String, String> hints = baseHints(item, link);
        List<String> images = resolveImages(item, link, listUrl);
        if (images.isEmpty()) {
            // 单图模式保持旧行为：生成无图候选，由 acquire 阶段明确报「未解析到图片地址」；
            // 多图模式没有图就不产出候选。
            return profile.multiImage() ? List.of() : List.of(new Candidate(externalId(link), link, hints));
        }
        if (!profile.multiImage()) {
            hints.put(HINTS_IMAGE, images.get(0));
            return List.of(new Candidate(externalId(link), link, hints));
        }
        return expandImages(link, hints, images);
    }

    private List<Candidate> expandImages(String link, Map<String, String> baseHints, List<String> images) {
        String base = externalId(link);
        int limit = Math.min(images.size(), profile.maxImages());
        List<Candidate> out = new ArrayList<>(limit);
        for (int i = 0; i < limit; i++) {
            Map<String, String> hints = new LinkedHashMap<>(baseHints);
            hints.put(HINTS_IMAGE, images.get(i));
            out.add(new Candidate(base + "#" + (i + 1), link, hints));
        }
        return out;
    }

    /**
     * 解析条目图片地址：
     * 列表无图且配置了详情选择器时——单图模式返回空（acquire 阶段进详情页取图，保持旧行为）；
     * 多图模式在 discover 阶段进详情页取全部图片。
     */
    private List<String> resolveImages(Element item, String link, String listUrl) {
        if (usesDetailPage()) {
            return profile.multiImage() ? detailImages(link) : List.of();
        }
        Elements imgEls = Selectors.select(item, profile.imageSelector());
        int limit = profile.multiImage() ? profile.maxImages() : 1;
        return extractImages(imgEls, profile.imageAttrsOrDefault(), listUrl, limit);
    }

    private List<String> detailImages(String detailUrl) {
        if (!robots.isAllowed(detailUrl, profile.userAgent())) {
            return List.of();
        }
        pause();
        Document detail = parsePage(fetcher.getText(detailUrl, headers), detailUrl);
        Elements imgs = Selectors.select(detail, profile.detailImageSelector());
        return extractImages(imgs, profile.detailImageAttrsOrDefault(), detailUrl, profile.maxImages());
    }

    /** 单图模式旧路径：列表页无图时进详情页取第一张图。 */
    private String resolveImageUrl(Candidate candidate) {
        String hinted = candidate.hints().get(HINTS_IMAGE);
        if (!usesDetailPage() || hinted != null) {
            return hinted;
        }
        String detailUrl = candidate.ref();
        if (!robots.isAllowed(detailUrl, profile.userAgent())) {
            throw new IngestFetchException("robots.txt 禁止抓取详情页: " + detailUrl);
        }
        pause();
        Document detail = parsePage(fetcher.getText(detailUrl, headers), detailUrl);
        Elements imgs = Selectors.select(detail, profile.detailImageSelector());
        List<String> urls = extractImages(imgs, profile.detailImageAttrsOrDefault(), detailUrl, 1);
        return urls.isEmpty() ? null : urls.get(0);
    }

    private boolean usesDetailPage() {
        return profile.detailImageSelector() != null && !profile.detailImageSelector().isBlank();
    }

    private Map<String, String> baseHints(Element item, String link) {
        Map<String, String> hints = new LinkedHashMap<>();
        hints.put("link", link);
        putIfPresent(hints, "title", text(item, profile.titleSelector()));
        putIfPresent(hints, "author", text(item, profile.authorSelector()));
        for (Map.Entry<String, String> e : profile.extraFields().entrySet()) {
            putIfPresent(hints, HINTS_EXTRA_PREFIX + e.getKey(), text(item, e.getValue()));
        }
        return hints;
    }

    private String buildListUrl(String query, int value) {
        String encoded = URLEncoder.encode(query, StandardCharsets.UTF_8).replace("+", "%20");
        return profile.listUrlTemplate()
                .replace("{query}", encoded)
                .replace("{page}", String.valueOf(value))
                .replace("{offset}", String.valueOf(value));
    }

    private List<String> extractImages(Elements elements, List<String> attrs, String baseUrl, int limit) {
        Set<String> urls = new LinkedHashSet<>();
        for (Element el : elements) {
            if (urls.size() >= limit) {
                break;
            }
            for (String attr : attrs) {
                String resolved = absolute(el.attr(attr), baseUrl);
                if (resolved != null) {
                    urls.add(resolved);
                    break;
                }
            }
        }
        return List.copyOf(urls);
    }

    private String text(Element scope, String selector) {
        if (selector == null || selector.isBlank()) {
            return null;
        }
        Element el = Selectors.selectFirst(scope, selector);
        if (el == null) {
            return null;
        }
        String t = el.text();
        if (t == null || t.isBlank()) {
            t = el.attr("title");
        }
        t = t == null ? "" : t.trim();
        return t.isEmpty() ? null : t;
    }

    /** 相对地址转绝对；srcset 只取第一个候选。 */
    private static String absolute(String value, String baseUrl) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String first = value.split(",")[0].trim().split("\\s+")[0];
        try {
            return URI.create(baseUrl).resolve(first).toString();
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** externalId 用链接的 sha256 前 32 位，避免长 URL 超出 128 列，同时稳定可复现。 */
    static String externalId(String link) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(link.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest).substring(0, 32);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String contentType(String url) {
        String lower = url.toLowerCase();
        if (lower.contains(".png")) {
            return "image/png";
        }
        if (lower.contains(".webp")) {
            return "image/webp";
        }
        if (lower.contains(".gif")) {
            return "image/gif";
        }
        return "image/jpeg";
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

    private static void putIfPresent(Map<String, String> hints, String key, String value) {
        if (value != null && !value.isBlank()) {
            hints.put(key, value);
        }
    }
}
