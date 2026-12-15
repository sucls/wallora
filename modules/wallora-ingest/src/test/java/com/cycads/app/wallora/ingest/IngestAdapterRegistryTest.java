package com.cycads.app.wallora.ingest;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class IngestAdapterRegistryTest {

    /** 最小桩适配器：只用于验证注册表按 sourceKey 索引与按类型筛选。 */
    private static class StubAdapter implements IngestAdapter {
        private final String key;
        private final AdapterType type;

        StubAdapter(String key, AdapterType type) {
            this.key = key;
            this.type = type;
        }

        @Override
        public String sourceKey() {
            return key;
        }

        @Override
        public AdapterType adapterType() {
            return type;
        }

        @Override
        public List<Candidate> discover(DiscoverRequest request) {
            return List.of();
        }

        @Override
        public FetchedAsset acquire(Candidate candidate) {
            return new FetchedAsset(new byte[0], "image/jpeg", "{}");
        }

        @Override
        public NormalizedItem normalize(Candidate candidate, FetchedAsset asset) {
            return null;
        }
    }

    private final IngestAdapterRegistry registry = new IngestAdapterRegistry(List.of(
            new StubAdapter("met", AdapterType.API),
            new StubAdapter("cleveland", AdapterType.API),
            new StubAdapter("uploads", AdapterType.UPLOAD)));

    @Test
    void findsBySourceKey() {
        assertThat(registry.find("met")).isPresent();
        assertThat(registry.require("cleveland").adapterType()).isEqualTo(AdapterType.API);
        assertThat(registry.sourceKeys()).containsExactlyInAnyOrder("met", "cleveland", "uploads");
    }

    @Test
    void unknownSourceFailsFast() {
        assertThatThrownBy(() -> registry.require("nope"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("未注册的图源");
    }

    @Test
    void filtersByAdapterType() {
        assertThat(registry.byType(AdapterType.API)).hasSize(2);
        assertThat(registry.byType(AdapterType.GENERATE)).isEmpty();
    }
}
