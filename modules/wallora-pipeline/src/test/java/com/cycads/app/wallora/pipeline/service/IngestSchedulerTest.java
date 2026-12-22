package com.cycads.app.wallora.pipeline.service;

import com.cycads.app.wallora.ingest.spi.AdapterType;
import com.cycads.app.wallora.ingest.model.Candidate;
import com.cycads.app.wallora.ingest.model.DiscoverRequest;
import com.cycads.app.wallora.ingest.model.FetchedAsset;
import com.cycads.app.wallora.ingest.spi.IngestAdapter;
import com.cycads.app.wallora.ingest.spi.IngestAdapterRegistry;
import com.cycads.app.wallora.ingest.model.NormalizedItem;
import com.cycads.app.wallora.ingest.model.SyncPolicy;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class IngestSchedulerTest {

    private static final class StubAdapter implements IngestAdapter {
        private final String key;
        private final SyncPolicy sync;

        StubAdapter(String key, SyncPolicy sync) {
            this.key = key;
            this.sync = sync;
        }

        @Override
        public String sourceKey() {
            return key;
        }

        @Override
        public AdapterType adapterType() {
            return AdapterType.API;
        }

        @Override
        public List<Candidate> discover(DiscoverRequest request) {
            return List.of();
        }

        @Override
        public FetchedAsset acquire(Candidate candidate) {
            return null;
        }

        @Override
        public NormalizedItem normalize(Candidate candidate, FetchedAsset asset) {
            return null;
        }

        @Override
        public Optional<SyncPolicy> syncPolicy() {
            return Optional.ofNullable(sync);
        }
    }

    @Test
    void runsOnlyEnabledSyncSourcesAndIsolatesFailures() {
        IngestAdapterRegistry registry = mock(IngestAdapterRegistry.class);
        IngestPipeline pipeline = mock(IngestPipeline.class);
        when(registry.sourceKeys()).thenReturn(List.of("synced", "broken", "disabled", "manual-only"));
        when(registry.find("synced")).thenReturn(Optional.of(new StubAdapter("synced", new SyncPolicy(null, " art ", 10))));
        when(registry.find("broken")).thenReturn(Optional.of(new StubAdapter("broken", new SyncPolicy(true, "space", 5))));
        when(registry.find("disabled")).thenReturn(Optional.of(new StubAdapter("disabled", new SyncPolicy(false, "art", 5))));
        when(registry.find("manual-only")).thenReturn(Optional.of(new StubAdapter("manual-only", null)));

        when(pipeline.runScheduled("synced", "art", 10))
                .thenReturn(new IngestPipeline.BatchSummary(1L, "synced", 5, 4, 1, 0));
        when(pipeline.runScheduled(eq("broken"), anyString(), anyInt()))
                .thenThrow(new IllegalStateException("HTTP 503"));

        IngestScheduler.RoundResult result = new IngestScheduler(registry, pipeline).runScheduledSources();

        assertThat(result).isEqualTo(new IngestScheduler.RoundResult(2, 2, 1));
        verify(pipeline).runScheduled("synced", "art", 10);
        verify(pipeline).runScheduled("broken", "space", 5);
        verify(pipeline, never()).runScheduled(eq("disabled"), anyString(), anyInt());
        verify(pipeline, never()).runScheduled(eq("manual-only"), anyString(), anyInt());
    }

    @Test
    void emptyTickRunsNothing() {
        IngestAdapterRegistry registry = mock(IngestAdapterRegistry.class);
        IngestPipeline pipeline = mock(IngestPipeline.class);
        when(registry.sourceKeys()).thenReturn(List.of("manual-only"));
        when(registry.find("manual-only")).thenReturn(Optional.of(new StubAdapter("manual-only", null)));

        IngestScheduler.RoundResult result = new IngestScheduler(registry, pipeline).runScheduledSources();

        assertThat(result).isEqualTo(new IngestScheduler.RoundResult(0, 1, 0));
        verify(pipeline, never()).runScheduled(anyString(), anyString(), anyInt());
    }

    @Test
    void noNewCandidatesStillCountsAsRanWithoutFailing() {
        IngestAdapterRegistry registry = mock(IngestAdapterRegistry.class);
        IngestPipeline pipeline = mock(IngestPipeline.class);
        when(registry.sourceKeys()).thenReturn(List.of("dir"));
        when(registry.find("dir")).thenReturn(Optional.of(new StubAdapter("dir", new SyncPolicy(true, "", 20))));
        when(pipeline.runScheduled("dir", "", 20)).thenReturn(null);

        IngestScheduler.RoundResult result = new IngestScheduler(registry, pipeline).runScheduledSources();

        assertThat(result).isEqualTo(new IngestScheduler.RoundResult(1, 0, 0));
        verify(pipeline).runScheduled("dir", "", 20);
    }
}
