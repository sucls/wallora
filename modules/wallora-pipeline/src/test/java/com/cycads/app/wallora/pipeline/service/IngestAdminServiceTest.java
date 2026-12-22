package com.cycads.app.wallora.pipeline.service;

import com.cycads.app.wallora.content.query.ImageRepository;
import com.cycads.app.wallora.pipeline.domain.IngestBatch;
import com.cycads.app.wallora.pipeline.domain.IngestItem;
import com.cycads.app.wallora.pipeline.domain.IngestTask;
import com.cycads.app.wallora.pipeline.query.IngestBatchRepository;
import com.cycads.app.wallora.pipeline.query.IngestItemRepository;
import com.cycads.app.wallora.pipeline.query.IngestTaskRepository;
import com.cycads.app.wallora.pipeline.query.SourceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class IngestAdminServiceTest {

    private IngestTaskService taskService;
    private IngestTaskRepository taskRepository;
    private IngestBatchRepository batchRepository;
    private IngestItemRepository itemRepository;
    private IngestAdminService service;

    @BeforeEach
    void setUp() {
        taskService = mock(IngestTaskService.class);
        taskRepository = mock(IngestTaskRepository.class);
        batchRepository = mock(IngestBatchRepository.class);
        itemRepository = mock(IngestItemRepository.class);
        service = new IngestAdminService(taskService, taskRepository, batchRepository, itemRepository,
                mock(SourceRepository.class), mock(ImageRepository.class));
    }

    @Test
    void triggerDelegatesToQuickRunWhichAutoCreatesTask() {
        when(taskService.runQuick("demo", "q", 5, "anime", null))
                .thenReturn(new IngestPipeline.BatchSummary(3L, "demo", 1, 1, 0, 0));

        IngestPipeline.BatchSummary summary = service.trigger("demo", "q", 5, "anime");

        assertThat(summary.batchId()).isEqualTo(3L);
        verify(taskService).runQuick("demo", "q", 5, "anime", null);
    }

    @Test
    void recentBatchesResolvesTaskNameAndLeavesNoTaskBatchEmpty() {
        IngestBatch withTask = IngestBatch.start(1L, "manual", Map.of("query", "q"), 7L);
        ReflectionTestUtils.setField(withTask, "id", 11L);
        IngestBatch withoutTask = IngestBatch.start(1L, "schedule", Map.of());
        ReflectionTestUtils.setField(withoutTask, "id", 10L);
        IngestTask task = IngestTask.create("风景任务", 1L, "q", null, 5, true);
        ReflectionTestUtils.setField(task, "id", 7L);

        when(batchRepository.findTop50ByOrderByIdDesc()).thenReturn(List.of(withTask, withoutTask));
        when(taskRepository.findAllById(any())).thenReturn(List.of(task));

        List<IngestAdminService.BatchView> views = service.recentBatches();

        assertThat(views).hasSize(2);
        assertThat(views.get(0).taskId()).isEqualTo(7L);
        assertThat(views.get(0).taskName()).isEqualTo("风景任务");
        assertThat(views.get(1).taskId()).isNull();
        assertThat(views.get(1).taskName()).isNull();
    }

    @Test
    void mapsBatchItemsToViews() {
        IngestItem item = IngestItem.start(5L, 1L, "ext-1");
        item.advance(com.cycads.app.wallora.ingest.spi.IngestStage.FETCHED);
        when(itemRepository.findByBatchIdOrderByIdAsc(5L)).thenReturn(List.of(item));

        List<IngestAdminService.ItemView> views = service.batchItems(5L);

        assertThat(views).singleElement().satisfies(v -> {
            assertThat(v.batchId()).isEqualTo(5L);
            assertThat(v.externalId()).isEqualTo("ext-1");
            assertThat(v.stage()).isEqualTo("FETCHED");
            assertThat(v.status()).isEqualTo(IngestItem.STATUS_RUNNING);
            assertThat(v.attempts()).isEqualTo(1);
        });
    }
}
