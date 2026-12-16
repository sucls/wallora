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

        when(pipeline.run("synced", "art", 10, "schedule"))
                .thenReturn(new IngestPipeline.BatchSummary(1L, "synced", 5, 4, 1, 0));
        when(pipeline.run(eq("broken"), anyString(), anyInt(), eq("schedule")))
                .thenThrow(new IllegalStateException("HTTP 503"));

        IngestScheduler.RoundResult result = new IngestScheduler(registry, pipeline).runScheduledSources();

        assertThat(result).isEqualTo(new IngestScheduler.RoundResult(2, 2, 1));
        verify(pipeline).run("synced", "art", 10, "schedule");
        verify(pipeline).run("broken", "space", 5, "schedule");
        verify(pipeline, never()).run(eq("disabled"), anyString(), anyInt(), anyString());
        verify(pipeline, never()).run(eq("manual-only"), anyString(), anyInt(), anyString());
    }

    @Test
    void emptyTickRunsNothing() {
        IngestAdapterRegistry registry = mock(IngestAdapterRegistry.class);
        IngestPipeline pipeline = mock(IngestPipeline.class);
        when(registry.sourceKeys()).thenReturn(List.of("manual-only"));
        when(registry.find("manual-only")).thenReturn(Optional.of(new StubAdapter("manual-only", null)));

        IngestScheduler.RoundResult result = new IngestScheduler(registry, pipeline).runScheduledSources();

        assertThat(result).isEqualTo(new IngestScheduler.RoundResult(0, 1, 0));
        verify(pipeline, never()).run(anyString(), anyString(), anyInt(), anyString());
    }
}
