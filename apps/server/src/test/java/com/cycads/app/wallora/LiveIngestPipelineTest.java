package com.cycads.app.wallora;

import com.cycads.app.wallora.pipeline.service.IngestPipeline;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 真实库全链路冒烟：连本地 PostgreSQL（5432），跑一次 Cleveland 采集并验证落库。
 * 默认跳过，需显式开启：{@code WALLORA_LIVE=true mvn -pl apps/server test -Dtest=LiveIngestPipelineTest}
 *
 * <p>管道幂等，可重复执行：已入库条目会被计入 skipped 而非重复写入。
 */
@SpringBootTest(properties = "wallora.ingest.schedule.enabled=false")
@EnabledIfEnvironmentVariable(named = "WALLORA_LIVE", matches = "true")
class LiveIngestPipelineTest {

    @Autowired
    private IngestPipeline pipeline;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void clevelandIngestPersistsImagesAndItems() {
        IngestPipeline.BatchSummary summary = pipeline.run("cleveland", "landscape", 2);
        System.out.println("[LIVE pipeline] " + summary);

        assertThat(summary.discovered()).isEqualTo(2);
        assertThat(summary.stored() + summary.skipped()).isPositive();
        assertThat(summary.failed()).isLessThanOrEqualTo(summary.discovered());

        Integer images = jdbc.queryForObject(
                "select count(*) from cms_images where source = 'cleveland'", Integer.class);
        Integer batches = jdbc.queryForObject(
                "select count(*) from ingest_batches", Integer.class);
        Integer sources = jdbc.queryForObject(
                "select count(*) from ingest_sources where name = 'cleveland'", Integer.class);
        System.out.println("[LIVE pipeline] images=" + images + " batches=" + batches + " sources=" + sources);

        assertThat(images).isPositive();
        assertThat(batches).isPositive();
        assertThat(sources).isEqualTo(1);

        String origKey = jdbc.queryForObject(
                "select original_key from cms_images where source = 'cleveland' order by id limit 1", String.class);
        assertThat(origKey).startsWith("images/cleveland/").endsWith("/original.jpg");
        String rights = jdbc.queryForObject(
                "select rights_flags::text from cms_images where source = 'cleveland' order by id limit 1", String.class);
        System.out.println("[LIVE pipeline] origKey=" + origKey + " rights=" + rights);
        assertThat(rights).contains("canRedistribute").contains("true");
    }
}
