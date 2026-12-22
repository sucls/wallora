package com.cycads.app.wallora.ingest.config;

import com.cycads.app.wallora.ingest.adapter.api.ApiAdapterFactory;
import com.cycads.app.wallora.ingest.adapter.directory.DirectoryAdapterFactory;
import com.cycads.app.wallora.ingest.adapter.site.SiteAdapterFactory;
import com.cycads.app.wallora.ingest.spi.AdapterType;
import com.cycads.app.wallora.ingest.spi.IngestAdapter;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PresetAdapterProviderTest {

    private static PresetAdapterProvider provider(List<String> dirs) {
        return new PresetAdapterProvider(
                new DeclarativeSources(List.of(), List.of(), dirs),
                new AdapterConfigParser(),
                new SiteAdapterFactory(),
                new ApiAdapterFactory(),
                new DirectoryAdapterFactory());
    }

    private static Map<String, IngestAdapter> byKey(List<IngestAdapter> adapters) {
        return adapters.stream().collect(Collectors.toMap(IngestAdapter::sourceKey, Function.identity()));
    }

    @Test
    void loadsBuiltinTiebaPresetFromClasspath() {
        Map<String, IngestAdapter> adapters = byKey(provider(List.of()).adapters());

        assertThat(adapters).containsKey("tieba");
        assertThat(adapters.get("tieba").adapterType()).isEqualTo(AdapterType.SITE);
        assertThat(adapters.get("tieba").syncPolicy()).isEmpty();
    }

    @Test
    void loadsExternalApiHtmlAndDirectoryPresetsRecursively(@TempDir Path dir) throws IOException {
        write(dir.resolve("api.yaml"), """
                type: api
                name: ext-api
                base-url: https://api.example.test
                items-path: data
                fields:
                  external-id: id
                  image-url: [url]
                license: CC0
                delay-ms: 0
                """);
        write(dir.resolve("html.yml"), """
                type: html
                name: ext-html
                list-url-template: "https://img.example.test/search?q={query}"
                item-selector: "div.card"
                license: Demo License
                """);
        Path nested = Files.createDirectories(dir.resolve("nested"));
        String dirJson = new ObjectMapper().writeValueAsString(dir.toString());
        write(nested.resolve("directory.json"),
                "{\"type\":\"directory\",\"name\":\"ext-dir\",\"path\":" + dirJson
                        + ",\"redistributable\":false,\"auto-publish\":false}");

        Map<String, IngestAdapter> adapters = byKey(provider(List.of(dir.toString())).adapters());

        assertThat(adapters).containsKeys("tieba", "ext-api", "ext-html", "ext-dir");
        assertThat(adapters.get("ext-api").adapterType()).isEqualTo(AdapterType.API);
        assertThat(adapters.get("ext-html").adapterType()).isEqualTo(AdapterType.SITE);
        assertThat(adapters.get("ext-dir").adapterType()).isEqualTo(AdapterType.DIRECTORY);
        assertThat(adapters.get("ext-dir").autoPublish()).isFalse();
    }

    @Test
    void externalPresetWithSameNameOverridesBuiltin(@TempDir Path dir) throws IOException {
        write(dir.resolve("tieba.yaml"), """
                type: site
                name: tieba
                list-url-template: "https://override.example.test/search?q={query}"
                item-selector: "div.card"
                license: Override License
                sync:
                  enabled: true
                  query: override-query
                """);

        List<IngestAdapter> adapters = provider(List.of(dir.toString())).adapters();

        List<IngestAdapter> tieba = adapters.stream().filter(a -> a.sourceKey().equals("tieba")).toList();
        assertThat(tieba).singleElement().satisfies(a -> assertThat(a.syncPolicy()).isPresent());
    }

    @Test
    void duplicateNamesAndInvalidFilesFailFast(@TempDir Path dir) throws IOException {
        write(dir.resolve("a.yaml"), """
                type: html
                name: dup-site
                list-url-template: "https://img.example.test/?q={query}"
                item-selector: "div.card"
                license: L
                """);
        write(dir.resolve("b.yaml"), """
                type: html
                name: dup-site
                list-url-template: "https://img.example.test/?q={query}"
                item-selector: "div.card"
                license: L
                """);
        assertThatThrownBy(() -> provider(List.of(dir.toString())).adapters())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("预设名称重复");

        Files.delete(dir.resolve("b.yaml"));
        write(dir.resolve("c.yaml"), """
                type: html
                name: bad-key
                list-url-template: "https://img.example.test/?q={query}"
                item-selector: "div.card"
                license: L
                unknown-key: boom
                """);
        assertThatThrownBy(() -> provider(List.of(dir.toString())).adapters())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("配置不合法");

        Files.delete(dir.resolve("c.yaml"));
        write(dir.resolve("d.yaml"), """
                type: rss
                name: bad-type
                """);
        assertThatThrownBy(() -> provider(List.of(dir.toString())).adapters())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("未知预设 type");
    }

    @Test
    void missingPresetDirAndMissingEnvVarFailFast(@TempDir Path dir) throws IOException {
        Path missing = dir.resolve("does-not-exist");
        assertThatThrownBy(() -> provider(List.of(missing.toString())).adapters())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("预设目录不存在");

        write(dir.resolve("needs-env.yaml"), """
                type: html
                name: env-site
                list-url-template: "https://img.example.test/?q={query}"
                item-selector: "div.card"
                headers:
                  Cookie: "${WALLORA_TEST_UNSET_COOKIE_9f3}"
                license: L
                """);
        assertThatThrownBy(() -> provider(List.of(dir.toString())).adapters())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("WALLORA_TEST_UNSET_COOKIE_9f3");
    }

    private static void write(Path file, String content) throws IOException {
        Files.writeString(file, content);
    }
}
