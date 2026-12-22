package com.cycads.app.wallora.ingest.spi;

import com.cycads.app.wallora.ingest.model.Candidate;
import com.cycads.app.wallora.ingest.model.DiscoverRequest;
import com.cycads.app.wallora.ingest.model.FetchedAsset;
import com.cycads.app.wallora.ingest.model.NormalizedItem;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ProviderOrderTest {

    private static IngestAdapter stub(String key, AdapterType type) {
        return new IngestAdapter() {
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
                throw new UnsupportedOperationException();
            }

            @Override
            public NormalizedItem normalize(Candidate candidate, FetchedAsset asset) {
                throw new UnsupportedOperationException();
            }
        };
    }

    private static AdapterDefinitionProvider provider(String name, boolean overrides, int order,
                                                      IngestAdapter... adapters) {
        return new AdapterDefinitionProvider() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public boolean overrides() {
                return overrides;
            }

            @Override
            public int order() {
                return order;
            }

            @Override
            public List<IngestAdapter> adapters() {
                return List.of(adapters);
            }
        };
    }

    @Test
    void overlaysApplyByOrderRegardlessOfProviderListOrder() {
        IngestAdapter bean = stub("x", AdapterType.API);
        IngestAdapter external = stub("x", AdapterType.SITE);
        IngestAdapter db = stub("x", AdapterType.DIRECTORY);
        IngestAdapter strict = stub("y", AdapterType.API);

        IngestAdapterRegistry registry = new IngestAdapterRegistry(
                List.of(bean),
                List.of(
                        provider("db", true, 100, db),
                        provider("yaml", false, 20, strict),
                        provider("presets", true, 50, external)));

        assertThat(registry.require("x").adapterType()).isEqualTo(AdapterType.DIRECTORY);
        assertThat(registry.require("y").adapterType()).isEqualTo(AdapterType.API);
    }
}
