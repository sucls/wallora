package com.cycads.app.wallora.ingest.config;

import com.cycads.app.wallora.ingest.adapter.api.ApiAdapterFactory;
import com.cycads.app.wallora.ingest.adapter.api.ApiProfile;
import com.cycads.app.wallora.ingest.adapter.site.SiteAdapterFactory;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import com.cycads.app.wallora.ingest.spi.AdapterDefinitionProvider;
import com.cycads.app.wallora.ingest.spi.IngestAdapter;

/**
 * YAML 声明式适配器来源：站点源与 API 源都来自 {@code wallora.ingest.*}。
 *
 * <p>严格模式：与代码 Bean 或其他声明式源重名时由注册表直接报错（配置错误应当在启动期暴露）。
 */
@Component
@RequiredArgsConstructor
public class DeclarativeAdapterProvider implements AdapterDefinitionProvider {

    private final DeclarativeSources sources;
    private final SiteAdapterFactory siteAdapterFactory;
    private final ApiAdapterFactory apiAdapterFactory;

    @Override
    public String name() {
        return "yaml";
    }

    @Override
    public List<IngestAdapter> adapters() {
        List<IngestAdapter> out = new ArrayList<>(siteAdapterFactory.createAll(sources.sites()));
        for (ApiProfile profile : sources.apis()) {
            out.add(apiAdapterFactory.create(profile));
        }
        return out;
    }
}
