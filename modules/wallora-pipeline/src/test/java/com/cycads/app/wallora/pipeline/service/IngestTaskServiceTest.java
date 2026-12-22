package com.cycads.app.wallora.pipeline.service;

import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.common.error.ErrorCode;
import com.cycads.app.wallora.content.domain.Category;
import com.cycads.app.wallora.content.query.CategoryRepository;
import com.cycads.app.wallora.ingest.spi.IngestAdapter;
import com.cycads.app.wallora.ingest.spi.IngestAdapterRegistry;
import com.cycads.app.wallora.pipeline.domain.IngestBatch;
import com.cycads.app.wallora.pipeline.domain.IngestTask;
import com.cycads.app.wallora.pipeline.domain.SourceEntity;
import com.cycads.app.wallora.pipeline.query.IngestBatchRepository;
import com.cycads.app.wallora.pipeline.query.IngestTaskRepository;
import com.cycads.app.wallora.pipeline.query.SourceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class IngestTaskServiceTest {

    private IngestPipeline pipeline;
    private IngestAdapterRegistry registry;
    private IngestTaskRepository taskRepository;
    private IngestBatchRepository batchRepository;
    private SourceRepository sourceRepository;
    private CategoryRepository categoryRepository;
    private IngestTaskService service;
    private final List<IngestTask> savedTasks = new ArrayList<>();

    @BeforeEach
    void setUp() {
        pipeline = mock(IngestPipeline.class);
        registry = mock(IngestAdapterRegistry.class);
        taskRepository = mock(IngestTaskRepository.class);
        batchRepository = mock(IngestBatchRepository.class);
        sourceRepository = mock(SourceRepository.class);
        categoryRepository = mock(CategoryRepository.class);
        savedTasks.clear();
        service = new IngestTaskService(pipeline, registry, taskRepository, batchRepository,
                sourceRepository, categoryRepository);

        when(registry.find("demo")).thenReturn(Optional.of(mock(IngestAdapter.class)));
        when(taskRepository.save(any(IngestTask.class))).thenAnswer(inv -> {
            IngestTask task = inv.getArgument(0);
            if (task.getId() == null) {
                ReflectionTestUtils.setField(task, "id", 1L);
            }
            savedTasks.add(task);
            return task;
        });
    }

    @Test
    void createStoresTaskWithResolvedSourceAndCategory() {
        SourceEntity source = source(10L, "demo", true);
        when(sourceRepository.findByName("demo")).thenReturn(Optional.of(source));
        Category category = category(5L, "anime", "动漫", "anime");
        when(categoryRepository.findBySlug("anime")).thenReturn(Optional.of(category));

        IngestTaskService.TaskView view = service.create(
                new IngestTaskService.CreateTaskCommand("动漫采集", "demo", " landscape ", "anime", 30, null));

        assertThat(view.id()).isEqualTo(1L);
        assertThat(view.name()).isEqualTo("动漫采集");
        assertThat(view.sourceId()).isEqualTo(10L);
        assertThat(view.sourceName()).isEqualTo("demo");
        assertThat(view.query()).isEqualTo("landscape");
        assertThat(view.categoryId()).isEqualTo(5L);
        assertThat(view.categorySlug()).isEqualTo("anime");
        assertThat(view.categoryName()).isEqualTo("动漫");
        assertThat(view.maxItems()).isEqualTo(30);
        assertThat(view.enabled()).isTrue();
    }

    @Test
    void createRejectsBlankName() {
        assertThatThrownBy(() -> service.create(
                new IngestTaskService.CreateTaskCommand("  ", "demo", "", null, 20, true)))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).errorCode()).isEqualTo(ErrorCode.BAD_REQUEST))
                .hasMessageContaining("任务名称");
    }

    @Test
    void createRejectsUnknownSource() {
        when(registry.find("nope")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.create(
                new IngestTaskService.CreateTaskCommand("任务", "nope", "", null, 20, true)))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).errorCode()).isEqualTo(ErrorCode.BAD_REQUEST))
                .hasMessageContaining("未注册的图源");
    }

    @Test
    void createRejectsDisabledSourceWithConflict() {
        when(sourceRepository.findByName("demo")).thenReturn(Optional.of(source(10L, "demo", false)));

        assertThatThrownBy(() -> service.create(
                new IngestTaskService.CreateTaskCommand("任务", "demo", "", null, 20, true)))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).errorCode())
                        .isEqualTo(ErrorCode.INGEST_SOURCE_DISABLED));
    }

    @Test
    void createRejectsUnknownCategory() {
        when(sourceRepository.findByName("demo")).thenReturn(Optional.of(source(10L, "demo", true)));
        when(categoryRepository.findBySlug("nope")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.create(
                new IngestTaskService.CreateTaskCommand("任务", "demo", "", "nope", 20, true)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("分类不存在");
    }

    @Test
    void createClampsMaxItemsIntoAllowedRange() {
        when(sourceRepository.findByName("demo")).thenReturn(Optional.of(source(10L, "demo", true)));

        IngestTaskService.TaskView upper = service.create(
                new IngestTaskService.CreateTaskCommand("上限", "demo", "", null, 500, true));
        IngestTaskService.TaskView lower = service.create(
                new IngestTaskService.CreateTaskCommand("下限", "demo", "", null, -3, true));

        assertThat(upper.maxItems()).isEqualTo(100);
        assertThat(lower.maxItems()).isEqualTo(1);
    }

    @Test
    void updateKeepsUnchangedFieldsAndClearsCategoryWithEmptySlug() {
        IngestTask task = task(1L, "旧任务", 10L, "q", 5L, 20, true);
        SourceEntity source = source(10L, "demo", true);
        when(taskRepository.findById(1L)).thenReturn(Optional.of(task));
        when(sourceRepository.findById(10L)).thenReturn(Optional.of(source));

        IngestTaskService.TaskView view = service.update(1L,
                new IngestTaskService.UpdateTaskCommand(" 新任务 ", null, null, "", null, false));

        assertThat(view.name()).isEqualTo("新任务");
        assertThat(view.sourceId()).isEqualTo(10L);
        assertThat(view.query()).isEqualTo("q");
        assertThat(view.categoryId()).isNull();
        assertThat(view.categorySlug()).isNull();
        assertThat(view.maxItems()).isEqualTo(20);
        assertThat(view.enabled()).isFalse();
    }

    @Test
    void updateMissingTaskIsNotFound() {
        when(taskRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.update(99L,
                new IngestTaskService.UpdateTaskCommand("x", null, null, null, null, null)))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).errorCode()).isEqualTo(ErrorCode.NOT_FOUND));
    }

    @Test
    void deleteMissingTaskIsNotFound() {
        when(taskRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.delete(99L))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).errorCode()).isEqualTo(ErrorCode.NOT_FOUND));
    }

    @Test
    void runExecutesPipelineWithTaskIdFallsBackToCategoryKeywordAndRecordsLastRun() {
        IngestTask task = task(1L, "动漫任务", 10L, "", 5L, 20, true);
        SourceEntity source = source(10L, "demo", true);
        Category category = category(5L, "anime", "动漫", "anime");
        when(taskRepository.findById(1L)).thenReturn(Optional.of(task));
        when(sourceRepository.findById(10L)).thenReturn(Optional.of(source));
        when(categoryRepository.findById(5L)).thenReturn(Optional.of(category));
        when(pipeline.run("demo", "anime", 20, "manual", 5L, 1L))
                .thenReturn(new IngestPipeline.BatchSummary(9L, "demo", 3, 2, 1, 0));

        IngestPipeline.BatchSummary summary = service.run(1L);

        assertThat(summary.batchId()).isEqualTo(9L);
        assertThat(task.getLastBatchId()).isEqualTo(9L);
        assertThat(task.getLastRunAt()).isNotNull();
        verify(pipeline).run("demo", "anime", 20, "manual", 5L, 1L);
    }

    @Test
    void runRejectsDisabledTask() {
        IngestTask task = task(1L, "停用任务", 10L, "q", null, 20, false);
        when(taskRepository.findById(1L)).thenReturn(Optional.of(task));

        assertThatThrownBy(() -> service.run(1L))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).errorCode()).isEqualTo(ErrorCode.BAD_REQUEST))
                .hasMessageContaining("任务已停用");
        verifyNoInteractions(pipeline);
    }

    @Test
    void runRejectsDisabledSourceWithConflict() {
        IngestTask task = task(1L, "任务", 10L, "q", null, 20, true);
        when(taskRepository.findById(1L)).thenReturn(Optional.of(task));
        when(sourceRepository.findById(10L)).thenReturn(Optional.of(source(10L, "demo", false)));

        assertThatThrownBy(() -> service.run(1L))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).errorCode())
                        .isEqualTo(ErrorCode.INGEST_SOURCE_DISABLED));
        verifyNoInteractions(pipeline);
    }

    @Test
    void runMapsIllegalArgumentToBadRequest() {
        IngestTask task = task(1L, "任务", 10L, "q", null, 20, true);
        when(taskRepository.findById(1L)).thenReturn(Optional.of(task));
        when(sourceRepository.findById(10L)).thenReturn(Optional.of(source(10L, "demo", true)));
        when(pipeline.run("demo", "q", 20, "manual", null, 1L))
                .thenThrow(new IllegalArgumentException("未注册的图源: demo"));

        assertThatThrownBy(() -> service.run(1L))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).errorCode()).isEqualTo(ErrorCode.BAD_REQUEST))
                .hasMessageContaining("未注册的图源");
        assertThat(task.getLastRunAt()).isNull();
    }

    @Test
    void runMapsRuntimeFailureToBadGateway() {
        IngestTask task = task(1L, "任务", 10L, "q", null, 20, true);
        when(taskRepository.findById(1L)).thenReturn(Optional.of(task));
        when(sourceRepository.findById(10L)).thenReturn(Optional.of(source(10L, "demo", true)));
        when(pipeline.run("demo", "q", 20, "manual", null, 1L))
                .thenThrow(new IllegalStateException("HTTP 503: upstream"));

        assertThatThrownBy(() -> service.run(1L))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).errorCode())
                        .isEqualTo(ErrorCode.INGEST_ADAPTER_FAILED))
                .hasMessageContaining("采集失败");
    }

    @Test
    void runQuickCreatesTaskAutomaticallyAndExecutesIt() {
        SourceEntity source = source(10L, "demo", true);
        when(sourceRepository.findByName("demo")).thenReturn(Optional.of(source));
        when(sourceRepository.findById(10L)).thenReturn(Optional.of(source));
        when(pipeline.run(eq("demo"), eq(""), eq(5), eq("manual"), isNull(), anyLong()))
                .thenReturn(new IngestPipeline.BatchSummary(9L, "demo", 2, 1, 1, 0));

        IngestPipeline.BatchSummary summary = service.runQuick("demo", "", 5, null, null);

        assertThat(summary.batchId()).isEqualTo(9L);
        assertThat(savedTasks).isNotEmpty();
        IngestTask created = savedTasks.get(0);
        assertThat(created.getName()).startsWith("demo · 全量 · ");
        assertThat(created.getSourceId()).isEqualTo(10L);
        assertThat(created.getQuery()).isEmpty();
        assertThat(created.getMaxItems()).isEqualTo(5);
        assertThat(created.isEnabled()).isTrue();
        assertThat(created.getLastBatchId()).isEqualTo(9L);
        assertThat(created.getLastRunAt()).isNotNull();
        verify(pipeline).run("demo", "", 5, "manual", null, 1L);
    }

    @Test
    void runQuickUsesProvidedTaskName() {
        SourceEntity source = source(10L, "demo", true);
        when(sourceRepository.findByName("demo")).thenReturn(Optional.of(source));
        when(sourceRepository.findById(10L)).thenReturn(Optional.of(source));
        when(pipeline.run(eq("demo"), eq("q"), eq(2), eq("manual"), isNull(), anyLong()))
                .thenReturn(new IngestPipeline.BatchSummary(8L, "demo", 1, 1, 0, 0));

        service.runQuick("demo", "q", 2, null, "  手填任务  ");

        assertThat(savedTasks.get(0).getName()).isEqualTo("手填任务");
    }

    @Test
    void listReturnsTaskViewsWithLastRunSummary() {
        IngestTask task = task(1L, "风景", 10L, "landscape", 5L, 30, true);
        task.markRun(OffsetDateTime.parse("2026-12-22T10:00:00+08:00"), 11L);
        IngestBatch batch = IngestBatch.start(10L, "manual", Map.of(), 1L);
        ReflectionTestUtils.setField(batch, "id", 11L);
        batch.recordDiscovered(3);
        batch.finish(2, 0, 1, 0);

        when(taskRepository.findAllByOrderByIdDesc()).thenReturn(List.of(task));
        SourceEntity source = source(10L, "demo", true);
        Category category = category(5L, "anime", "动漫", "anime");
        when(sourceRepository.findAllById(any())).thenReturn(List.of(source));
        when(categoryRepository.findAllById(any())).thenReturn(List.of(category));
        when(batchRepository.findAllById(any())).thenReturn(List.of(batch));

        List<IngestTaskService.TaskView> views = service.list();

        assertThat(views).singleElement().satisfies(v -> {
            assertThat(v.id()).isEqualTo(1L);
            assertThat(v.sourceName()).isEqualTo("demo");
            assertThat(v.categorySlug()).isEqualTo("anime");
            assertThat(v.categoryName()).isEqualTo("动漫");
            assertThat(v.lastRunAt()).isEqualTo(OffsetDateTime.parse("2026-12-22T10:00:00+08:00"));
            assertThat(v.lastBatchId()).isEqualTo(11L);
            assertThat(v.lastRun()).isNotNull();
            assertThat(v.lastRun().batchId()).isEqualTo(11L);
            assertThat(v.lastRun().discovered()).isEqualTo(3);
            assertThat(v.lastRun().stored()).isEqualTo(2);
            assertThat(v.lastRun().skipped()).isEqualTo(1);
            assertThat(v.lastRun().failed()).isEqualTo(0);
        });
        verify(taskRepository, never()).delete(any());
    }

    @Test
    void listWithTasksWithoutCategoryOrLastRunDoesNotThrow() {
        IngestTask task = task(2L, "仅图源", 10L, "", null, 20, true);
        SourceEntity source = source(10L, "demo", true);
        when(taskRepository.findAllByOrderByIdDesc()).thenReturn(List.of(task));
        when(sourceRepository.findAllById(any())).thenReturn(List.of(source));

        List<IngestTaskService.TaskView> views = service.list();

        assertThat(views).singleElement().satisfies(v -> {
            assertThat(v.name()).isEqualTo("仅图源");
            assertThat(v.sourceName()).isEqualTo("demo");
            assertThat(v.categoryId()).isNull();
            assertThat(v.categorySlug()).isNull();
            assertThat(v.categoryName()).isNull();
            assertThat(v.lastRunAt()).isNull();
            assertThat(v.lastBatchId()).isNull();
            assertThat(v.lastRun()).isNull();
        });
    }

    private SourceEntity source(Long id, String name, boolean enabled) {
        SourceEntity source = SourceEntity.declared(name, "api", "bean", enabled, Map.of("path", "/x"));
        ReflectionTestUtils.setField(source, "id", id);
        return source;
    }

    private Category category(Long id, String slug, String name, String keyword) {
        Category category = mock(Category.class);
        when(category.getId()).thenReturn(id);
        when(category.getSlug()).thenReturn(slug);
        when(category.getName()).thenReturn(name);
        when(category.getStatus()).thenReturn("active");
        when(category.getSearchKeyword()).thenReturn(keyword);
        return category;
    }

    private IngestTask task(Long id, String name, Long sourceId, String query, Long categoryId,
                            int maxItems, boolean enabled) {
        IngestTask task = IngestTask.create(name, sourceId, query, categoryId, maxItems, enabled);
        ReflectionTestUtils.setField(task, "id", id);
        return task;
    }
}
