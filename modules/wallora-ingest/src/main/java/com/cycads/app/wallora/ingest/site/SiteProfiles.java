package com.cycads.app.wallora.ingest.site;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

/**
 * 站点配置列表，绑定 {@code wallora.ingest.sites}。
 *
 * <p>YAML 只用声明式配置，不写 Java 类；需要 JS 渲染或复杂登录态的站点不要走这里，
 * 应单独评估（见方案 6.2.1）。
 */
@ConfigurationProperties(prefix = "wallora.ingest.sites")
public record SiteProfiles(List<SiteProfile> sites) {

    public SiteProfiles {
        sites = sites == null ? List.of() : List.copyOf(sites);
    }
}
