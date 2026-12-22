package com.cycads.app.wallora.ingest.config;

import com.cycads.app.wallora.ingest.adapter.api.ApiProfile;
import com.cycads.app.wallora.ingest.adapter.site.SiteProfile;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

/**
 * 声明式适配器配置：承载 YAML 中的站点源（{@code wallora.ingest.sites}）与 API 源
 * （{@code wallora.ingest.apis}）。
 *
 * <p>前缀取 {@code wallora.ingest} 而不是 {@code wallora.ingest.sites}：
 * 后者会让列表被绑定到 {@code wallora.ingest.sites.sites} 这一层，与 YAML 的书写形态不一致。
 * 同一前缀下 {@code min-long-side} 等门槛字段由 pipeline 的 {@code IngestProperties} 绑定，
 * Spring 默认忽略未知字段，两者可共存。
 */
@ConfigurationProperties(prefix = "wallora.ingest")
public record DeclarativeSources(List<SiteProfile> sites, List<ApiProfile> apis,
                                 List<String> presetDirs) {

    public DeclarativeSources {
        sites = sites == null ? List.of() : List.copyOf(sites);
        apis = apis == null ? List.of() : List.copyOf(apis);
        presetDirs = presetDirs == null ? List.of()
                : presetDirs.stream().filter(d -> d != null && !d.isBlank()).map(String::trim).toList();
    }
}
