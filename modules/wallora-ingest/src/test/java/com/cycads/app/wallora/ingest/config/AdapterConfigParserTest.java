package com.cycads.app.wallora.ingest.config;

import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.ingest.adapter.api.ApiProfile;
import com.cycads.app.wallora.ingest.adapter.api.DeclarativeApiAdapter;
import com.cycads.app.wallora.ingest.adapter.api.http.HttpTransport;
import com.cycads.app.wallora.ingest.adapter.site.SiteProfile;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import com.cycads.app.wallora.ingest.model.SyncPolicy;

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
    void parsesSyncPolicyAndExposesItOnAdapter() {
        ApiProfile api = parser.api(map("""
                {
                  "name": "synced-api",
                  "base-url": "https://api.example.test",
                  "items-path": "data",
                  "fields": {"external-id": "id", "image-url": ["url"]},
                  "license": "CC0",
                  "sync": {"query": " landscape ", "limit": 5}
                }
                """));
        assertThat(api.sync()).isNotNull();
        assertThat(api.sync().isEnabled()).isTrue();
        assertThat(api.sync().query()).isEqualTo("landscape");
        assertThat(api.sync().limit()).isEqualTo(5);
        HttpTransport noop = url -> new HttpTransport.Response(200, new byte[0], null);
        assertThat(new DeclarativeApiAdapter(api, noop, var -> null).syncPolicy()).isPresent();

        ApiProfile disabled = parser.api(map("""
                {
                  "name": "unsynced-api",
                  "base-url": "https://api.example.test",
                  "items-path": "data",
                  "fields": {"external-id": "id", "image-url": ["url"]},
                  "license": "CC0",
                  "sync": {"enabled": false}
                }
                """));
        assertThat(disabled.sync().isEnabled()).isFalse();
        assertThat(disabled.sync().limit()).isEqualTo(20);

        SiteProfile site = parser.site(map("""
                {
                  "name": "synced-site",
                  "list-url-template": "https://img.example.test/search?q={query}&page={page}",
                  "item-selector": "div.card",
                  "license": "Demo License",
                  "sync": {"query": "star"}
                }
                """));
        assertThat(site.sync().isEnabled()).isTrue();
        assertThat(site.sync().query()).isEqualTo("star");

        SiteProfile plain = parser.site(map("""
                {
                  "name": "plain-site",
                  "list-url-template": "https://img.example.test/search?q={query}&page={page}",
                  "item-selector": "div.card",
                  "license": "Demo License"
                }
                """));
        assertThat(plain.sync()).isNull();
        SyncPolicy clamped = new SyncPolicy(null, null, 500);
        assertThat(clamped.isEnabled()).isTrue();
        assertThat(clamped.query()).isEmpty();
        assertThat(clamped.limit()).isEqualTo(100);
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
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("items-paths");
    }

    @Test
    void emptyConfigIsRejected() {
        assertThatThrownBy(() -> parser.site(Map.of()))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("不可为空");
    }
}
