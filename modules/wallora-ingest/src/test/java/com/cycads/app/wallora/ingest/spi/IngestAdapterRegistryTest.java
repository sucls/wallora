package com.cycads.app.wallora.ingest.spi;

import com.cycads.app.wallora.common.error.BusinessException;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import com.cycads.app.wallora.ingest.model.Candidate;
import com.cycads.app.wallora.ingest.model.DiscoverRequest;
import com.cycads.app.wallora.ingest.model.FetchedAsset;
import com.cycads.app.wallora.ingest.model.NormalizedItem;

class IngestAdapterRegistryTest {

    /** 最小桩适配器：只用于验证注册表按 sourceKey 索引、覆盖与刷新。 */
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

    /** 可切换内容的来源桩：overrides=false 走严格模式，true 覆盖已有。 */
    private static class StubProvider implements AdapterDefinitionProvider {
        private final String name;
        private final boolean overrides;
        final AtomicReference<List<IngestAdapter>> definitions;

        StubProvider(String name, boolean overrides, List<IngestAdapter> initial) {
            this.name = name;
            this.overrides = overrides;
            this.definitions = new AtomicReference<>(initial);
        }

        @Override
        public String name() {
            return name;
        }

        @Override
        public boolean overrides() {
            return overrides;
        }

        @Override
        public List<IngestAdapter> adapters() {
            return definitions.get();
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
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("未注册的图源");
    }

    @Test
    void filtersByAdapterType() {
        assertThat(registry.byType(AdapterType.API)).hasSize(2);
        assertThat(registry.byType(AdapterType.GENERATE)).isEmpty();
    }

    @Test
    void strictProviderDuplicateIsConfigurationError() {
        StubProvider yaml = new StubProvider("yaml", false,
                List.of(new StubAdapter("met", AdapterType.API)));
        IngestAdapterRegistry strict = new IngestAdapterRegistry(List.of(new StubAdapter("met", AdapterType.API)),
                List.of(yaml));

        assertThatThrownBy(strict::sourceKeys)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("重复的 sourceKey: met");
    }

    @Test
    void overrideProviderReplacesSameKeyAndAddsNewOnes() {
        StubProvider db = new StubProvider("db", true, List.of(
                new StubAdapter("met", AdapterType.SITE),
                new StubAdapter("db-only", AdapterType.API)));
        IngestAdapterRegistry layered = new IngestAdapterRegistry(
                List.of(new StubAdapter("met", AdapterType.API)), List.of(db));

        assertThat(layered.sourceKeys()).containsExactly("met", "db-only");
        assertThat(layered.require("met").adapterType()).isEqualTo(AdapterType.SITE);
        assertThat(layered.require("db-only").adapterType()).isEqualTo(AdapterType.API);
    }

    @Test
    void reloadPicksUpProviderChanges() {
        StubProvider db = new StubProvider("db", true, List.of(new StubAdapter("first", AdapterType.API)));
        IngestAdapterRegistry layered = new IngestAdapterRegistry(List.of(), List.of(db));
        assertThat(layered.find("first")).isPresent();
        assertThat(layered.find("second")).isEmpty();

        db.definitions.set(List.of(new StubAdapter("second", AdapterType.API)));
        layered.reload();

        assertThat(layered.find("first")).isEmpty();
        assertThat(layered.find("second")).isPresent();
    }
}
