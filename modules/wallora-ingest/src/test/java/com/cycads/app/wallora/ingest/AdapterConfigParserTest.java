package com.cycads.app.wallora.ingest;

import com.cycads.app.wallora.ingest.api.ApiProfile;
import com.cycads.app.wallora.ingest.site.SiteProfile;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AdapterConfigParserTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private final AdapterConfigParser parser = new AdapterConfigParser();

    private static Map<String, Object> map(String json) {
        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> value = JSON.readValue(json, Map.class);
            return value;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void parsesSiteConfigWithConservativeDefaults() {
        SiteProfile site = parser.site(map("""
                {
                  "name": "demo-site",
                  "list-url-template": "https://img.example.test/search?q={query}&page={page}",
                  "item-selector": "div.card",
                  "license": "Demo License"
                }
                """));

        assertThat(site.name()).isEqualTo("demo-site");
        assertThat(site.maxPages()).isEqualTo(1);
        assertThat(site.redistributable()).isFalse();
        assertThat(site.requiresAttribution()).isTrue();
        assertThat(site.pauseMs()).isEqualTo(800L);
        assertThat(site.linkSelector()).isEqualTo("a[href]");
        assertThat(site.imageAttr()).isEqualTo("src");
    }

    @Test
    void parsesApiConfigWithDefaults() {
        ApiProfile api = parser.api(map("""
                {
                  "name": "demo-api",
                  "base-url": "https://api.example.test/",
                  "items-path": "data",
                  "fields": {"external-id": "id", "image-url": ["images.full", "images.web"]},
                  "license": "CC0"
                }
                """));

        assertThat(api.baseUrl()).isEqualTo("https://api.example.test");
        assertThat(api.path()).isEmpty();
        assertThat(api.method()).isEqualTo("GET");
        assertThat(api.redistributable()).isFalse();
        assertThat(api.requiresAttribution()).isTrue();
        assertThat(api.pauseMs()).isEqualTo(500L);
        assertThat(api.pagination().paged()).isFalse();
        assertThat(api.pagination().maxPages()).isEqualTo(1);
        assertThat(api.fields().imageUrl()).containsExactly("images.full", "images.web");
    }

    @Test
    void unknownKeyIsRejectedInsteadOfSilentlyIgnored() {
        assertThatThrownBy(() -> parser.api(map("""
                {
                  "name": "typo-api",
                  "base-url": "https://api.example.test",
                  "items-paths": "data",
                  "items-path": "data",
                  "fields": {"external-id": "id", "image-url": ["url"]},
                  "license": "CC0"
                }
                """)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("items-paths");
    }

    @Test
    void emptyConfigIsRejected() {
        assertThatThrownBy(() -> parser.site(Map.of()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("不可为空");
    }
}
