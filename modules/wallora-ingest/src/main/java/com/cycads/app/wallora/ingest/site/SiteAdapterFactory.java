package com.cycads.app.wallora.ingest.site;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 按配置批量生成站点适配器。新增站点只加一段 YAML，不写 Java 类。
 */
@Component
@RequiredArgsConstructor
public class SiteAdapterFactory {

    private final SiteProfiles profiles;

    public List<SiteAdapter> create() {
        if (profiles.sites().isEmpty()) {
            return List.of();
        }
        Map<String, HtmlFetcher> fetchersByUa = new ConcurrentHashMap<>();
        Map<String, RobotsGuard> robotsByUa = new ConcurrentHashMap<>();
        List<SiteAdapter> adapters = new ArrayList<>();
        for (SiteProfile profile : profiles.sites()) {
            String ua = profile.userAgent();
            HtmlFetcher fetcher = fetchersByUa.computeIfAbsent(ua, JsoupHtmlFetcher::new);
            RobotsGuard robots = robotsByUa.computeIfAbsent(ua, k -> new RobotsGuard(fetcher));
            adapters.add(new SiteAdapter(profile, fetcher, robots));
        }
        return adapters;
    }
}
