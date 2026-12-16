package com.cycads.app.wallora.ingest.adapter.site;

import com.cycads.app.wallora.ingest.spi.AdapterType;
import com.cycads.app.wallora.ingest.model.Candidate;
import com.cycads.app.wallora.ingest.model.DiscoverRequest;
import com.cycads.app.wallora.ingest.model.FetchedAsset;
import com.cycads.app.wallora.ingest.spi.IngestAdapter;
import com.cycads.app.wallora.ingest.model.NormalizedItem;
import com.cycads.app.wallora.ingest.model.RightsFlags;
import com.cycads.app.wallora.ingest.model.SyncPolicy;
import lombok.RequiredArgsConstructor;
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
import com.cycads.app.wallora.ingest.support.ImageDimensions;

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
 * <p>不支持的场景：需要 JavaScript 渲染的页面（列表由前端异步加载）、需要登录才能看到的页面。
 * 这两种情况解析结果为空会自然失败，不要用「猜接口」的方式绕过。
 */
@RequiredArgsConstructor
public class SiteAdapter implements IngestAdapter {

    private final SiteProfile profile;
    private final HtmlFetcher fetcher;
    private final RobotsGuard robots;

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
        boolean supportsPaging = profile.listUrlTemplate().contains("{page}");

        List<Candidate> out = new ArrayList<>();
        Set<String> seenLinks = new LinkedHashSet<>();
        for (int page = 1; page <= profile.maxPages() && out.size() < max; page++) {
            if (page > 1) {
                pause();
            }
            String listUrl = buildListUrl(query, page);
            Document doc = loadListPage(listUrl);
            Elements items = doc.select(profile.itemSelector());
            if (items.isEmpty()) {
                break;
            }
            collectCandidates(items, listUrl, max, seenLinks, out);
            if (!supportsPaging) {
                break;
            }
        }
        return out;
    }

    @Override
    public FetchedAsset acquire(Candidate candidate) {
        String imageUrl = resolveImageUrl(candidate);
        if (imageUrl == null || imageUrl.isBlank()) {
            throw new IngestFetchException("未解析到图片地址: " + candidate.ref());
        }
        pause();
        byte[] bytes = fetcher.getBytes(imageUrl);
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
                .provenance("{\"via\":\"site-html\",\"profile\":\"" + profile.name() + "\"}")
                .build();
    }

    /** 列表页：先过 robots 再抓取；被 Disallow 直接失败，不静默跳过整批。 */
    private Document loadListPage(String listUrl) {
        if (!robots.isAllowed(listUrl, profile.userAgent())) {
            throw new IngestFetchException("robots.txt 禁止抓取: " + listUrl);
        }
        return Jsoup.parse(fetcher.getText(listUrl), listUrl);
    }

    private void collectCandidates(Elements items, String listUrl, int max,
                                   Set<String> seenLinks, List<Candidate> out) {
        for (Element item : items) {
            if (out.size() >= max) {
                break;
            }
            Candidate candidate = toCandidate(item, listUrl, seenLinks);
            if (candidate != null) {
                out.add(candidate);
            }
        }
    }

    private Candidate toCandidate(Element item, String listUrl, Set<String> seenLinks) {
        Element linkEl = item.selectFirst(profile.linkSelector());
        if (linkEl == null) {
            return null;
        }
        String link = absolute(linkEl.attr(profile.linkAttr()), listUrl);
        if (link == null || !seenLinks.add(link) || !robots.isAllowed(link, profile.userAgent())) {
            return null;
        }
        Map<String, String> hints = new LinkedHashMap<>();
        hints.put("link", link);
        if (!usesDetailPage()) {
            putIfPresent(hints, "image", imageFrom(item, link));
        }
        putIfPresent(hints, "title", text(item, profile.titleSelector()));
        putIfPresent(hints, "author", text(item, profile.authorSelector()));
        return new Candidate(externalId(link), link, hints);
    }

    /** 列表页无图时（图片只在详情页）返回 null，由 acquire 段进详情页解析。 */
    private String resolveImageUrl(Candidate candidate) {
        if (!usesDetailPage()) {
            return candidate.hints().get("image");
        }
        String detailUrl = candidate.ref();
        if (!robots.isAllowed(detailUrl, profile.userAgent())) {
            throw new IngestFetchException("robots.txt 禁止抓取详情页: " + detailUrl);
        }
        pause();
        Document detail = Jsoup.parse(fetcher.getText(detailUrl), detailUrl);
        Element img = detail.selectFirst(profile.detailImageSelector());
        return img == null ? null : absolute(img.attr(profile.detailImageAttr()), detailUrl);
    }

    private boolean usesDetailPage() {
        return profile.detailImageSelector() != null && !profile.detailImageSelector().isBlank();
    }

    private String buildListUrl(String query, int page) {
        String encoded = URLEncoder.encode(query, StandardCharsets.UTF_8).replace("+", "%20");
        return profile.listUrlTemplate()
                .replace("{query}", encoded)
                .replace("{page}", String.valueOf(page));
    }

    private String imageFrom(Element item, String baseUrl) {
        Element img = item.selectFirst(profile.imageSelector());
        return img == null ? null : absolute(img.attr(profile.imageAttr()), baseUrl);
    }

    private String text(Element item, String selector) {
        if (selector == null || selector.isBlank()) {
            return null;
        }
        Element el = item.selectFirst(selector);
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
