package com.cycads.app.wallora.pipeline.service;

import com.cycads.app.wallora.ingest.config.DeclarativeSources;
import com.cycads.app.wallora.ingest.adapter.api.ApiProfile;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 绑定回归：{@code wallora.ingest.sites / apis} 必须按 YAML 的自然书写形态绑定，
 * 且与 pipeline 的 {@code min-long-side / min-aspect-ratio} 共用 {@code wallora.ingest} 前缀互不干扰。
 */
class DeclarativeSourcesBindingTest {

    @Configuration
    @EnableConfigurationProperties({DeclarativeSources.class, IngestProperties.class})
    static class Config {
    }

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(Config.class);

    @Test
    void bindsSitesAndApisUnderIngestPrefixAlongsideThresholds() {
        runner.withPropertyValues(
                        "wallora.ingest.min-long-side=1000",
                        "wallora.ingest.min-aspect-ratio=0.6",
                        "wallora.ingest.sites[0].name=demo-site",
                        "wallora.ingest.sites[0].list-url-template=https://img.example.test/search?q={query}&page={page}",
                        "wallora.ingest.sites[0].item-selector=div.card",
                        "wallora.ingest.sites[0].license=Demo License",
                        "wallora.ingest.apis[0].name=demo-api",
                        "wallora.ingest.apis[0].base-url=https://api.example.test",
                        "wallora.ingest.apis[0].path=/search",
                        "wallora.ingest.apis[0].params.q={query}",
                        "wallora.ingest.apis[0].params.limit={maxResults}",
                        "wallora.ingest.apis[0].items-path=data",
                        "wallora.ingest.apis[0].fields.external-id=id",
                        "wallora.ingest.apis[0].fields.image-url[0]=images.full",
                        "wallora.ingest.apis[0].fields.image-url[1]=images.web",
                        "wallora.ingest.apis[0].license=CC0 1.0",
                        "wallora.ingest.apis[0].redistributable=true",
                        "wallora.ingest.apis[0].sync.query=landscape",
                        "wallora.ingest.apis[0].sync.limit=7")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    DeclarativeSources sources = context.getBean(DeclarativeSources.class);
                    assertThat(sources.sites()).singleElement().satisfies(site -> {
                        assertThat(site.name()).isEqualTo("demo-site");
                        assertThat(site.redistributable()).isFalse();
                        assertThat(site.requiresAttribution()).isTrue();
                    });
                    assertThat(sources.apis()).singleElement().satisfies(api -> {
                        assertThat(api.name()).isEqualTo("demo-api");
                        assertThat(api.method()).isEqualTo("GET");
                        assertThat(api.params()).containsEntry("q", "{query}");
                        assertThat(api.fields().imageUrl()).containsExactly("images.full", "images.web");
                        assertThat(api.redistributable()).isTrue();
                        assertThat(api.sync()).isNotNull();
                        assertThat(api.sync().isEnabled()).isTrue();
                        assertThat(api.sync().query()).isEqualTo("landscape");
                        assertThat(api.sync().limit()).isEqualTo(7);
                        assertThat(api).extracting(ApiProfile::baseUrl).isEqualTo("https://api.example.test");
                    });
                    IngestProperties thresholds = context.getBean(IngestProperties.class);
                    assertThat(thresholds.minLongSide()).isEqualTo(1000);
                    assertThat(thresholds.minAspectRatio()).isEqualTo(0.6);
                });
    }
}
