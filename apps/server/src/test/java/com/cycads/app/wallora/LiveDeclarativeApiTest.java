package com.cycads.app.wallora;

import com.cycads.app.wallora.pipeline.service.IngestPipeline;
import com.cycads.app.wallora.pipeline.service.SourceAdminService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 真实库冒烟（库内声明式 API 图源）：把 Cleveland 接口用 {@code ApiProfile} 配置写入
 * {@code sources.config}，经管理服务保存 → 注册表刷新 → 管道跑通 → 原图与权利位落库。
 *
 * <p>默认跳过，显式开启：{@code WALLORA_LIVE=true mvn -pl apps/server test -Dtest=LiveDeclarativeApiTest}
 * 需要本地 PostgreSQL（5433）已启动且 Flyway 已迁移。可重复执行：已入库条目计入 skipped。
 */
@SpringBootTest(properties = "wallora.ingest.schedule.enabled=false")
@EnabledIfEnvironmentVariable(named = "WALLORA_LIVE", matches = "true")
class LiveDeclarativeApiTest {

    private static final String SOURCE = "cleveland-decl";

    private static final String CONFIG = """
            {
              "display-name": "Cleveland Museum of Art (DB declarative)",
              "base-url": "https://openaccess-api.clevelandart.org/api",
              "path": "/artworks",
              "params": {"q": "{query}", "cc0": "1", "has_image": "1", "limit": "{maxResults}"},
              "items-path": "data",
              "fields": {
                "external-id": "id",
                "image-url": ["images.print.url", "images.web.url", "images.full.url"],
                "title": "title",
                "author": "creators[0].description",
                "source-page": "url"
              },
              "license-field": "share_license_status",
              "license-allowed": ["CC0"],
              "license": "CC0 1.0 Universal (Cleveland Museum of Art Open Access)",
              "license-url": "https://creativecommons.org/publicdomain/zero/1.0/",
              "redistributable": true,
              "attribution-required": false,
              "category-hint": "art"
            }
            """;

    @Autowired
    private SourceAdminService sourceAdminService;

    @Autowired
    private IngestPipeline pipeline;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    @SuppressWarnings("unchecked")
    void databaseDefinedApiSourceRunsThroughPipeline() throws Exception {
        ensureSource();

        IngestPipeline.BatchSummary summary = pipeline.run(SOURCE, "landscape", 2);
        System.out.println("[LIVE decl] " + summary);

        assertThat(summary.discovered()).isEqualTo(2);
        assertThat(summary.stored() + summary.skipped()).isPositive();
        assertThat(summary.failed()).isLessThanOrEqualTo(summary.discovered());

        Integer images = jdbc.queryForObject(
                "select count(*) from cms_images where source = ?", Integer.class, SOURCE);
        Integer sources = jdbc.queryForObject(
                "select count(*) from ingest_sources where name = ? and config <> '{}'::jsonb", Integer.class, SOURCE);
        System.out.println("[LIVE decl] images=" + images + " dbConfiguredSources=" + sources);
        assertThat(images).isPositive();
        assertThat(sources).isEqualTo(1);

        String rights = jdbc.queryForObject(
                "select rights_flags::text from cms_images where source = ? order by id limit 1", String.class, SOURCE);
        assertThat(rights).contains("canRedistribute").contains("true");
    }

    private void ensureSource() throws Exception {
        boolean exists = sourceAdminService.list().stream().anyMatch(s -> SOURCE.equals(s.name()));
        if (exists) {
            return;
        }
        Map<String, Object> config = new ObjectMapper().readValue(CONFIG, Map.class);
        sourceAdminService.create(new SourceAdminService.CreateSource(SOURCE, "api", config, true));
    }
}
