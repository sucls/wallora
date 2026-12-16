package com.cycads.app.wallora.ingest.adapter.site;

import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 按配置生成站点适配器：YAML 配置与数据库 {@code sources.config} 共用同一工厂。
 *
 * <p>按 UA 复用 {@code HtmlFetcher} 与 {@code RobotsGuard}（robots 规则按 origin 缓存），
 * 避免每次刷新注册表都重建缓存。新增站点只加配置，不写 Java 类。
 */
@Component
public class SiteAdapterFactory {

    private final Map<String, HtmlFetcher> fetchersByUa = new ConcurrentHashMap<>();
    private final Map<String, RobotsGuard> robotsByUa = new ConcurrentHashMap<>();

    public SiteAdapter create(SiteProfile profile) {
        String ua = profile.userAgent();
        HtmlFetcher fetcher = fetchersByUa.computeIfAbsent(ua, JsoupHtmlFetcher::new);
        RobotsGuard robots = robotsByUa.computeIfAbsent(ua, k -> new RobotsGuard(fetcher));
        return new SiteAdapter(profile, fetcher, robots);
    }

    public List<SiteAdapter> createAll(List<SiteProfile> profiles) {
        return profiles.stream().map(this::create).toList();
    }
}
