package com.cycads.app.wallora.ingest.adapter.site;

import java.net.URI;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * robots.txt 守卫：按 origin 缓存规则，抓取前逐 URL 校验。
 *
 * <p>站点型适配器必须经过本守卫，任何 Disallow 命中的 URL 都不允许抓取。
 * 这是「基于 HTML 提取」的合规底线，不是可选优化。
 */
public class RobotsGuard {

    private final HtmlFetcher fetcher;
    private final ConcurrentMap<String, RobotsRules> cache = new ConcurrentHashMap<>();

    public RobotsGuard(HtmlFetcher fetcher) {
        this.fetcher = fetcher;
    }

    public boolean isAllowed(String url, String userAgent) {
        URI uri;
        try {
            uri = URI.create(url);
        } catch (IllegalArgumentException e) {
            return false;
        }
        if (uri.getScheme() == null || uri.getHost() == null) {
            return false;
        }
        String key = uri.getScheme() + "://" + uri.getHost();
        RobotsRules rules = cache.computeIfAbsent(key, k -> {
            Optional<String> text = fetcher.getTextIfPresent(k + "/robots.txt");
            return text.map(RobotsRules::parse).orElseGet(RobotsRules::allowAll);
        });
        String path = uri.getRawPath() == null || uri.getRawPath().isEmpty() ? "/" : uri.getRawPath();
        if (uri.getRawQuery() != null) {
            path = path + "?" + uri.getRawQuery();
        }
        return rules.isAllowed(userAgent, path);
    }
}
