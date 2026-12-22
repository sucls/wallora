package com.cycads.app.wallora.pipeline.service;

import com.cycads.app.wallora.pipeline.error.PipelineException;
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
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 采集任务（ingest_tasks）的定义、执行与执行日志关联。
 *
 * <p>任务是一份可复用的采集配置：图源 + 检索词 + 归入分类 + 最多处理条数。执行任务会同步跑一次
 * {@link IngestPipeline}，生成一条关联 {@code task_id} 的执行日志（{@code ingest_batches}），
 * 并把最近执行时间 / 批次回写到任务行。管理端「运行采集」快速触发也会先自动建一条任务再执行，
 * 因此每次运行都能在任务列表与执行日志中回溯。
 *
 * <p>错误映射：参数 / 未注册图源 / 不存在的分类 → 400；图源停用 → 409；上游发现或取图失败 → 502。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class IngestTaskService {

    private static final int MAX_NAME_LENGTH = 120;
    private static final int MAX_QUERY_LENGTH = 255;
    private static final DateTimeFormatter AUTO_NAME_TIME = DateTimeFormatter.ofPattern("MM-dd HH:mm");

    /** 任务视图：附带图源 / 分类名称与最近一次执行摘要，供管理端任务列表直接展示。 */
    public record TaskView(
            Long id,
            String name,
            Long sourceId,
            String sourceName,
            String query,
            Long categoryId,
            String categorySlug,
            String categoryName,
            int maxItems,
            boolean enabled,
            OffsetDateTime lastRunAt,
            Long lastBatchId,
            IngestPipeline.BatchSummary lastRun,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt
    ) {
    }

    /** 新建任务：name 必填；source 为图源名（含预设 / 代码适配器）；categorySlug 可空。 */
    public record CreateTaskCommand(
            String name, String source, String query, String categorySlug, Integer maxItems, Boolean enabled) {
    }

    /** 修改任务：字段为 null 表示保持不变；categorySlug 传空串表示清空归入分类。 */
    public record UpdateTaskCommand(
            String name, String source, String query, String categorySlug, Integer maxItems, Boolean enabled) {
    }

    private final IngestPipeline pipeline;
    private final IngestAdapterRegistry registry;
    private final IngestTaskRepository taskRepository;
    private final IngestBatchRepository batchRepository;
    private final SourceRepository sourceRepository;
    private final CategoryRepository categoryRepository;

    @Transactional(readOnly = true)
    public List<TaskView> list() {
        List<IngestTask> tasks = taskRepository.findAllByOrderByIdDesc();
        log.trace("查询采集任务列表: 任务数={}", tasks.size());
        if (tasks.isEmpty()) {
            return List.of();
        }
        Set<Long> sourceIds = tasks.stream().map(IngestTask::getSourceId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, SourceEntity> sources = sourceIds.isEmpty() ? Map.of()
                : sourceRepository.findAllById(sourceIds).stream()
                        .collect(Collectors.toMap(SourceEntity::getId, Function.identity()));
        Set<Long> categoryIds = tasks.stream().map(IngestTask::getCategoryId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, Category> categories = categoryIds.isEmpty() ? Map.of()
                : categoryRepository.findAllById(categoryIds).stream()
                        .collect(Collectors.toMap(Category::getId, Function.identity()));
        Set<Long> batchIds = tasks.stream().map(IngestTask::getLastBatchId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, IngestBatch> lastBatches = batchIds.isEmpty() ? Map.of()
                : batchRepository.findAllById(batchIds).stream()
                        .collect(Collectors.toMap(IngestBatch::getId, Function.identity()));
        return tasks.stream()
                .map(task -> {
                    // 注意：categoryId / lastBatchId 可为空，Map.of() 的 get(null) 会抛 NPE，必须先判空
                    SourceEntity source = task.getSourceId() == null ? null : sources.get(task.getSourceId());
                    Category category = task.getCategoryId() == null ? null : categories.get(task.getCategoryId());
                    IngestBatch lastBatch = task.getLastBatchId() == null
                            ? null : lastBatches.get(task.getLastBatchId());
                    return toView(task, source, category, lastBatch);
                })
                .toList();
    }

    public TaskView create(CreateTaskCommand command) {
        if (command == null) {
            throw bad("请求体不可为空");
        }
        String name = normalizeName(command.name());
        SourceEntity source = resolveSource(command.source());
        Category category = resolveCategory(command.categorySlug());
        String query = normalizeQuery(command.query());
        int maxItems = normalizeMaxItems(command.maxItems());
        boolean enabled = command.enabled() == null || command.enabled();
        IngestTask saved = taskRepository.save(IngestTask.create(name, source.getId(), query,
                category == null ? null : category.getId(), maxItems, enabled));
        log.info("新建采集任务: id={} name={} source={} query={} categoryId={} maxItems={} enabled={}",
                saved.getId(), name, source.getName(), query,
                category == null ? null : category.getId(), maxItems, enabled);
        return toView(saved, source, category, null);
    }

    public TaskView update(Long id, UpdateTaskCommand command) {
        if (command == null) {
            throw bad("请求体不可为空");
        }
        IngestTask task = requireTask(id);
        String name = command.name() == null ? task.getName() : normalizeName(command.name());
        SourceEntity source = command.source() == null ? requireSource(task.getSourceId()) : resolveSource(command.source());
        String query = command.query() == null ? task.getQuery() : normalizeQuery(command.query());
        int maxItems = command.maxItems() == null ? task.getMaxItems() : normalizeMaxItems(command.maxItems());
        boolean enabled = command.enabled() == null ? task.isEnabled() : command.enabled();
        Long categoryId;
        Category category;
        if (command.categorySlug() == null) {
            categoryId = task.getCategoryId();
            category = categoryId == null ? null : categoryRepository.findById(categoryId).orElse(null);
        } else {
            category = resolveCategory(command.categorySlug());
            categoryId = category == null ? null : category.getId();
        }
        task.update(name, source.getId(), query, categoryId, maxItems, enabled);
        IngestTask saved = taskRepository.save(task);
        IngestBatch lastBatch = saved.getLastBatchId() == null
                ? null : batchRepository.findById(saved.getLastBatchId()).orElse(null);
        log.info("修改采集任务: id={} name={} source={} enabled={}", saved.getId(), saved.getName(),
                source.getName(), saved.isEnabled());
        return toView(saved, source, category, lastBatch);
    }

    public void delete(Long id) {
        IngestTask task = requireTask(id);
        taskRepository.delete(task);
        log.info("删除采集任务: id={} name={}（历史执行日志保留）", task.getId(), task.getName());
    }

    /** 执行任务：同步跑一次采集并生成关联该任务的执行日志。 */
    public IngestPipeline.BatchSummary run(Long id) {
        return execute(requireTask(id));
    }

    /**
     * 快速触发一次采集：自动创建一条任务（名称缺省时按「图源 · 检索词 · 时间」生成）并立即执行，
     * 保证「运行采集」也会生成任务与关联的执行日志。
     */
    public IngestPipeline.BatchSummary runQuick(String source, String query, int limit,
                                                String categorySlug, String taskName) {
        SourceEntity sourceEntity = resolveSource(source);
        Category category = resolveCategory(categorySlug);
        String queryText = normalizeQuery(query);
        int maxItems = normalizeMaxItems(limit);
        String name = taskName == null || taskName.isBlank()
                ? autoTaskName(sourceEntity.getName(), effectiveQuery(queryText, category))
                : normalizeName(taskName);
        IngestTask task = taskRepository.save(IngestTask.create(name, sourceEntity.getId(), queryText,
                category == null ? null : category.getId(), maxItems, true));
        log.trace("快速运行自动创建任务: taskId={} name={} source={}", task.getId(), name, sourceEntity.getName());
        return execute(task);
    }

    private IngestPipeline.BatchSummary execute(IngestTask task) {
        if (!task.isEnabled()) {
            throw bad("任务已停用: " + task.getName());
        }
        SourceEntity source = sourceRepository.findById(task.getSourceId())
                .orElseThrow(() -> bad("任务关联的图源不存在: #" + task.getSourceId()));
        if (!source.isEnabled()) {
            throw PipelineException.sourceDisabled("图源已停用: " + source.getName());
        }
        if (registry.find(source.getName()).isEmpty()) {
            throw bad("未注册的图源: " + source.getName());
        }
        Category category = null;
        if (task.getCategoryId() != null) {
            category = categoryRepository.findById(task.getCategoryId())
                    .filter(c -> "active".equals(c.getStatus()))
                    .orElseThrow(() -> bad("任务关联的分类不存在或已停用: #" + task.getCategoryId()));
        }
        String effectiveQuery = effectiveQuery(task.getQuery(), category);
        log.info("执行采集任务: taskId={} name={} source={} query={} maxItems={}",
                task.getId(), task.getName(), source.getName(), effectiveQuery, task.getMaxItems());
        IngestPipeline.BatchSummary summary;
        try {
            summary = pipeline.run(source.getName(), effectiveQuery, task.getMaxItems(), "manual",
                    task.getCategoryId(), task.getId());
        } catch (BusinessException e) {
            throw e;
        } catch (IllegalArgumentException e) {
            throw bad(e.getMessage());
        } catch (RuntimeException e) {
            log.warn("执行采集任务失败: taskId={} source={}", task.getId(), source.getName(), e);
            throw PipelineException.adapterFailed("采集失败: " + e.getMessage());
        }
        task.markRun(OffsetDateTime.now(), summary.batchId() > 0 ? summary.batchId() : null);
        taskRepository.save(task);
        log.trace("采集任务执行完成: taskId={} batchId={} stored={} skipped={} failed={}",
                task.getId(), summary.batchId(), summary.stored(), summary.skipped(), summary.failed());
        return summary;
    }

    private IngestTask requireTask(Long id) {
        if (id == null) {
            throw bad("任务 ID 不可为空");
        }
        return taskRepository.findById(id)
                .orElseThrow(() -> PipelineException.notFound("采集任务不存在: " + id));
    }

    private SourceEntity requireSource(Long sourceId) {
        return sourceRepository.findById(sourceId)
                .orElseThrow(() -> bad("图源不存在: #" + sourceId));
    }

    /** 解析并校验图源：必须已注册适配器且启用；运行镜像行不存在时按原管道规则补齐。 */
    private SourceEntity resolveSource(String rawSource) {
        String key = rawSource == null ? "" : rawSource.trim();
        if (key.isEmpty()) {
            throw bad("source 不可为空");
        }
        IngestAdapter adapter = registry.find(key)
                .orElseThrow(() -> bad("未注册的图源: " + key));
        SourceEntity source = sourceRepository.findByName(key)
                .orElseGet(() -> sourceRepository.save(SourceEntity.forAdapter(adapter)));
        if (!source.isEnabled()) {
            throw PipelineException.sourceDisabled("图源已停用: " + key);
        }
        return source;
    }

    private Category resolveCategory(String categorySlug) {
        if (categorySlug == null || categorySlug.isBlank()) {
            return null;
        }
        String slug = categorySlug.trim();
        return categoryRepository.findBySlug(slug)
                .filter(c -> "active".equals(c.getStatus()))
                .orElseThrow(() -> bad("分类不存在: " + slug));
    }

    /** 检索词为空且指定分类时，回退分类的 searchKeyword（为空回退 slug），与按分类采集保持一致。 */
    private static String effectiveQuery(String query, Category category) {
        String text = query == null ? "" : query.trim();
        if (text.isEmpty() && category != null) {
            String keyword = category.getSearchKeyword();
            text = (keyword == null || keyword.isBlank()) ? category.getSlug() : keyword.trim();
        }
        return text;
    }

    private static String normalizeName(String raw) {
        String name = raw == null ? "" : raw.trim();
        if (name.isEmpty()) {
            throw bad("任务名称不可为空");
        }
        if (name.length() > MAX_NAME_LENGTH) {
            throw bad("任务名称过长（最多 " + MAX_NAME_LENGTH + " 字符）");
        }
        return name;
    }

    private static String normalizeQuery(String raw) {
        String query = raw == null ? "" : raw.trim();
        if (query.length() > MAX_QUERY_LENGTH) {
            throw bad("检索词过长（最多 " + MAX_QUERY_LENGTH + " 字符）");
        }
        return query;
    }

    private static int normalizeMaxItems(Integer raw) {
        return raw == null ? IngestTask.DEFAULT_MAX_ITEMS
                : Math.max(1, Math.min(raw, IngestTask.MAX_ITEMS_LIMIT));
    }

    private static String autoTaskName(String sourceName, String effectiveQuery) {
        String scope = effectiveQuery == null || effectiveQuery.isBlank() ? "全量" : effectiveQuery;
        String name = sourceName + " · " + scope + " · " + OffsetDateTime.now().format(AUTO_NAME_TIME);
        return name.length() <= MAX_NAME_LENGTH ? name : name.substring(0, MAX_NAME_LENGTH);
    }

    private static TaskView toView(IngestTask task, SourceEntity source, Category category, IngestBatch lastBatch) {
        IngestPipeline.BatchSummary lastRun = lastBatch == null ? null
                : new IngestPipeline.BatchSummary(lastBatch.getId(),
                        source == null ? null : source.getName(),
                        lastBatch.getNDiscovered(), lastBatch.getNFetched(),
                        lastBatch.getNSkipped(), lastBatch.getNFailed());
        return new TaskView(task.getId(), task.getName(),
                task.getSourceId(), source == null ? null : source.getName(),
                task.getQuery(),
                task.getCategoryId(),
                category == null ? null : category.getSlug(),
                category == null ? null : category.getName(),
                task.getMaxItems(), task.isEnabled(),
                task.getLastRunAt(), task.getLastBatchId(), lastRun,
                task.getCreatedAt(), task.getUpdatedAt());
    }

    private static BusinessException bad(String message) {
        return PipelineException.badRequest(message);
    }
}
