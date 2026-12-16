package com.cycads.app.wallora.pipeline.service;

import com.cycads.app.wallora.ingest.config.AdapterConfigParser;
import com.cycads.app.wallora.ingest.spi.AdapterType;
import com.cycads.app.wallora.ingest.spi.IngestAdapter;
import com.cycads.app.wallora.ingest.adapter.api.ApiAdapterFactory;
import com.cycads.app.wallora.ingest.adapter.directory.DirectoryAdapterFactory;
import com.cycads.app.wallora.ingest.adapter.site.SiteAdapterFactory;
import com.cycads.app.wallora.pipeline.domain.SourceEntity;
import com.cycads.app.wallora.pipeline.query.SourceRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DbAdapterDefinitionProviderTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String API_CONFIG = """
            {
              "name": "db-api",
              "base-url": "https://api.example.test",
              "path": "/search",
              "params": {"q": "{query}", "limit": "{maxResults}"},
              "items-path": "data",
              "fields": {"external-id": "id", "image-url": ["url"]},
              "license": "CC0 1.0",
              "redistributable": true
            }
            """;
    private static final String SITE_CONFIG = """
            {
              "name": "db-site",
              "list-url-template": "https://img.example.test/search?q={query}&page={page}",
              "item-selector": "div.card",
              "license": "Demo License"
            }
            """;

    private SourceRepository sourceRepository;
    private DbAdapterDefinitionProvider provider;

    @BeforeEach
    void setUp() {
        sourceRepository = mock(SourceRepository.class);
        provider = new DbAdapterDefinitionProvider(sourceRepository, new AdapterConfigParser(),
                new SiteAdapterFactory(), new ApiAdapterFactory(), new DirectoryAdapterFactory());
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(String json) {
        try {
            return JSON.readValue(json, Map.class);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void readsApiDefinitionFromSourcesConfig() {
        when(sourceRepository.findByEnabledTrue()).thenReturn(List.of(
                SourceEntity.declared("db-api", "api", "x", true, map(API_CONFIG))));

        List<IngestAdapter> adapters = provider.adapters();

        assertThat(adapters).singleElement().satisfies(adapter -> {
            assertThat(adapter.sourceKey()).isEqualTo("db-api");
            assertThat(adapter.adapterType()).isEqualTo(AdapterType.API);
        });
    }

    @Test
    void readsSiteDefinitionFromSourcesConfig() {
        when(sourceRepository.findByEnabledTrue()).thenReturn(List.of(
                SourceEntity.declared("db-site", "site", "x", true, map(SITE_CONFIG))));

        assertThat(provider.adapters()).singleElement().satisfies(adapter -> {
            assertThat(adapter.sourceKey()).isEqualTo("db-site");
            assertThat(adapter.adapterType()).isEqualTo(AdapterType.SITE);
        });
    }

    @Test
    void readsDirectoryDefinitionFromSourcesConfig(@TempDir Path dir) {
        Map<String, Object> config = new HashMap<>();
        config.put("name", "local-dir");
        config.put("path", dir.toString());
        config.put("sync", Map.of("enabled", true, "limit", 5));
        when(sourceRepository.findByEnabledTrue()).thenReturn(List.of(
                SourceEntity.declared("local-dir", "directory", "x", true, config)));

        List<IngestAdapter> adapters = provider.adapters();

        assertThat(adapters).singleElement().satisfies(adapter -> {
            assertThat(adapter.sourceKey()).isEqualTo("local-dir");
            assertThat(adapter.adapterType()).isEqualTo(AdapterType.DIRECTORY);
            assertThat(adapter.syncPolicy()).isPresent();
            assertThat(adapter.autoPublish()).isTrue();
        });
    }

    @Test
    void skipsEmptyInvalidAndMismatchedRowsWithoutBreakingOthers() {
        Map<String, Object> leading = map(API_CONFIG);
        // 缺 license 的非法 API 配置
        leading.remove("license");
        Map<String, Object> mismatched = map(API_CONFIG);
        mismatched.put("name", "other-name");
        Map<String, Object> site = map(SITE_CONFIG);

        when(sourceRepository.findByEnabledTrue()).thenReturn(List.of(
                SourceEntity.declared("mirror-only", "api", "x", true, Map.of()),
                SourceEntity.declared("broken-api", "api", "x", true, leading),
                SourceEntity.declared("misnamed", "api", "x", true, mismatched),
                SourceEntity.declared("db-site", "site", "x", true, site)));

        List<IngestAdapter> adapters = provider.adapters();

        assertThat(adapters).extracting(IngestAdapter::sourceKey).containsExactly("db-site");
    }

    @Test
    void isAnOverridingProvider() {
        assertThat(provider.name()).isEqualTo("db");
        assertThat(provider.overrides()).isTrue();
    }
}
