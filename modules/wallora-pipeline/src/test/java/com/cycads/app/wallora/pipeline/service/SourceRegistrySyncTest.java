package com.cycads.app.wallora.pipeline.service;

import com.cycads.app.wallora.ingest.model.Candidate;
import com.cycads.app.wallora.ingest.model.DiscoverRequest;
import com.cycads.app.wallora.ingest.model.FetchedAsset;
import com.cycads.app.wallora.ingest.model.NormalizedItem;
import com.cycads.app.wallora.ingest.spi.AdapterType;
import com.cycads.app.wallora.ingest.spi.IngestAdapter;
import com.cycads.app.wallora.ingest.spi.IngestAdapterRegistry;
import com.cycads.app.wallora.pipeline.domain.SourceEntity;
import com.cycads.app.wallora.pipeline.query.SourceRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SourceRegistrySyncTest {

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

    @Test
    void registersMissingAdaptersAsMirrorRowsWithoutOverwritingExisting() {
        IngestAdapterRegistry registry = mock(IngestAdapterRegistry.class);
        SourceRepository repository = mock(SourceRepository.class);
        when(registry.sourceKeys()).thenReturn(List.of("cleveland", "tieba"));
        when(repository.existsByName("cleveland")).thenReturn(true);
        when(repository.existsByName("tieba")).thenReturn(false);
        when(registry.require("tieba")).thenReturn(stub("tieba", AdapterType.SITE));
        when(repository.save(any(SourceEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        new SourceRegistrySync(registry, repository).syncRegisteredAdapters();

        verify(repository, never()).save(org.mockito.ArgumentMatchers.argThat(
                s -> s != null && "cleveland".equals(((SourceEntity) s).getName())));
        ArgumentCaptor<SourceEntity> captor = ArgumentCaptor.forClass(SourceEntity.class);
        verify(repository).save(captor.capture());
        SourceEntity saved = captor.getValue();
        assertThat(saved.getName()).isEqualTo("tieba");
        assertThat(saved.getAdapterType()).isEqualTo("site");
        assertThat(saved.isEnabled()).isTrue();
        assertThat(saved.getConfig()).isEmpty();
        assertThat(saved.getHomepageUrl()).isEqualTo("https://tieba.baidu.com/");
    }
}
