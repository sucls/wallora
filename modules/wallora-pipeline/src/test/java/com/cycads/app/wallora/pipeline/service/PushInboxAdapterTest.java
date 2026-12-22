package com.cycads.app.wallora.pipeline.service;

import com.cycads.app.wallora.pipeline.domain.IngestPushInbox;
import com.cycads.app.wallora.pipeline.query.IngestPushInboxRepository;
import com.cycads.app.wallora.storage.StorageService;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PushInboxAdapterTest {

    @Test
    void findPendingMapsRowsToPortItems() {
        IngestPushInboxRepository repository = mock(IngestPushInboxRepository.class);
        StorageService storage = mock(StorageService.class);
        IngestPushInbox row = IngestPushInbox.create("ext-1", "https://img.test/a.png",
                "image/png", "push/staging/ext-1", Map.of("pageTitle", "T"));
        ReflectionTestUtils.setField(row, "id", 4L);
        when(repository.findByStatusOrderByIdAsc(eq(IngestPushInbox.STATUS_PENDING), any(Pageable.class)))
                .thenReturn(List.of(row));
        when(storage.exists("push/staging/ext-1")).thenReturn(true);

        var items = new PushInboxAdapter(repository, storage).findPending(20);

        assertThat(items).singleElement().satisfies(item -> {
            assertThat(item.id()).isEqualTo(4L);
            assertThat(item.externalId()).isEqualTo("ext-1");
            assertThat(item.originalUrl()).isEqualTo("https://img.test/a.png");
            assertThat(item.stagedKey()).isEqualTo("push/staging/ext-1");
            assertThat(item.payload()).containsEntry("pageTitle", "T");
        });
    }

    @Test
    void findPendingSkipsAndMarksRowsWhoseStagedFileIsMissing() {
        IngestPushInboxRepository repository = mock(IngestPushInboxRepository.class);
        StorageService storage = mock(StorageService.class);
        IngestPushInbox stale = IngestPushInbox.create("ext-stale", "https://img.test/a.png",
                "image/png", "push/staging/ext-stale", Map.of());
        ReflectionTestUtils.setField(stale, "id", 5L);
        IngestPushInbox good = IngestPushInbox.create("ext-good", null, "image/png",
                "push/staging/ext-good", Map.of());
        ReflectionTestUtils.setField(good, "id", 6L);
        when(repository.findByStatusOrderByIdAsc(eq(IngestPushInbox.STATUS_PENDING), any(Pageable.class)))
                .thenReturn(List.of(stale, good));
        when(storage.exists("push/staging/ext-stale")).thenReturn(false);
        when(storage.exists("push/staging/ext-good")).thenReturn(true);

        var items = new PushInboxAdapter(repository, storage).findPending(20);

        assertThat(items).extracting(item -> item.externalId()).containsExactly("ext-good");
        assertThat(stale.getStatus()).isEqualTo(IngestPushInbox.STATUS_PROCESSED);
        assertThat(stale.getLastError()).contains("暂存文件缺失");
        verify(repository).save(stale);
    }

    @Test
    void markProcessedUpdatesStatusAndDeletesStagedObject() {
        IngestPushInboxRepository repository = mock(IngestPushInboxRepository.class);
        StorageService storage = mock(StorageService.class);
        IngestPushInbox row = IngestPushInbox.create("ext-1", null, "image/png", "push/staging/ext-1", Map.of());
        ReflectionTestUtils.setField(row, "id", 4L);
        when(repository.findById(4L)).thenReturn(Optional.of(row));

        new PushInboxAdapter(repository, storage).markProcessed(4L, "push/staging/ext-1");

        assertThat(row.getStatus()).isEqualTo(IngestPushInbox.STATUS_PROCESSED);
        verify(repository).save(row);
        verify(storage).delete("push/staging/ext-1");
    }

    @Test
    void markProcessedWithoutStagedKeyDoesNotDelete() {
        IngestPushInboxRepository repository = mock(IngestPushInboxRepository.class);
        StorageService storage = mock(StorageService.class);
        when(repository.findById(4L)).thenReturn(Optional.empty());

        new PushInboxAdapter(repository, storage).markProcessed(4L, null);

        verify(repository, never()).save(any());
        verify(storage, never()).delete(any());
    }

    @Test
    void markFailedKeepsPendingAndTruncatesError() {
        IngestPushInboxRepository repository = mock(IngestPushInboxRepository.class);
        StorageService storage = mock(StorageService.class);
        IngestPushInbox row = IngestPushInbox.create("ext-1", null, null, null, Map.of());
        ReflectionTestUtils.setField(row, "id", 4L);
        when(repository.findById(4L)).thenReturn(Optional.of(row));

        new PushInboxAdapter(repository, storage).markFailed(4L, "x".repeat(700));

        assertThat(row.getStatus()).isEqualTo(IngestPushInbox.STATUS_PENDING);
        assertThat(row.getLastError()).hasSize(500);
        verify(repository).save(row);
    }

    @Test
    void loadStagedBytesDelegatesToStorageAndHandlesBlankKey() {
        IngestPushInboxRepository repository = mock(IngestPushInboxRepository.class);
        StorageService storage = mock(StorageService.class);
        when(storage.read("push/staging/ext-1")).thenReturn(new byte[]{1, 2});
        PushInboxAdapter adapter = new PushInboxAdapter(repository, storage);

        assertThat(adapter.loadStagedBytes("push/staging/ext-1")).containsExactly(1, 2);
        assertThat(adapter.loadStagedBytes(null)).isNull();
    }
}
