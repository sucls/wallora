package com.cycads.app.wallora.ingest.adapter.api.builtin;

import com.cycads.app.wallora.ingest.model.Candidate;
import com.cycads.app.wallora.ingest.model.DiscoverRequest;
import com.cycads.app.wallora.ingest.model.FetchedAsset;
import com.cycads.app.wallora.ingest.model.NormalizedItem;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 真实接口冒烟测试。默认跳过（不消耗来源配额），需要时显式执行：
 * {@code WALLORA_LIVE=true mvn -pl modules/wallora-ingest test -Dtest=LiveApiSmokeTest}
 *
 * <p>每个源只做「检索 1–2 条 + 取回 1 张图」，用于验证字段映射与 CDN 连通性。
 */
@EnabledIfEnvironmentVariable(named = "WALLORA_LIVE", matches = "true")
class LiveApiSmokeTest {

    @Test
    void clevelandLive() {
        ClevelandAdapter adapter = new ClevelandAdapter();
        List<Candidate> candidates = adapter.discover(DiscoverRequest.of("landscape", 2));
        assertThat(candidates).isNotEmpty();
        Candidate c = candidates.get(0);
        FetchedAsset asset = adapter.acquire(c);
        NormalizedItem item = adapter.normalize(c, asset);
        System.out.println("[LIVE cleveland] " + item.externalId() + " | " + item.title()
                + " | " + item.width() + "x" + item.height() + " | " + item.license());
        assertThat(asset.bytes().length).isGreaterThan(10_000);
        assertThat(item.width()).isPositive();
        assertThat(item.rightsFlags().canRedistribute()).isTrue();
    }

    @Test
    void nasaLive() {
        NasaAdapter adapter = new NasaAdapter();
        List<Candidate> candidates = adapter.discover(DiscoverRequest.of("nebula", 2));
        assertThat(candidates).isNotEmpty();
        Candidate c = candidates.get(0);
        FetchedAsset asset = adapter.acquire(c);
        NormalizedItem item = adapter.normalize(c, asset);
        System.out.println("[LIVE nasa] " + item.externalId() + " | " + item.title()
                + " | " + item.width() + "x" + item.height() + " | " + item.license());
        assertThat(asset.bytes().length).isGreaterThan(10_000);
        assertThat(item.width()).isPositive();
        assertThat(item.rightsFlags().attributionRequired()).isTrue();
    }

    @Test
    void metLive() {
        MetAdapter adapter = new MetAdapter();
        List<Candidate> candidates = adapter.discover(DiscoverRequest.of("landscape", 2));
        assertThat(candidates).isNotEmpty();
        Candidate c = candidates.get(0);
        FetchedAsset asset = adapter.acquire(c);
        NormalizedItem item = adapter.normalize(c, asset);
        System.out.println("[LIVE met] " + item.externalId() + " | " + item.title()
                + " | " + item.width() + "x" + item.height() + " | " + item.license());
        assertThat(asset.bytes().length).isGreaterThan(10_000);
        assertThat(item.width()).isPositive();
        assertThat(item.rightsFlags().canRedistribute()).isTrue();
    }
}
