package com.cycads.app.wallora.pipeline.service;

import com.cycads.app.wallora.content.domain.Image;
import com.cycads.app.wallora.content.query.ImageRepository;
import com.cycads.app.wallora.pipeline.domain.IngestBatch;
import com.cycads.app.wallora.pipeline.domain.IngestItem;
import com.cycads.app.wallora.pipeline.domain.IngestTask;
import com.cycads.app.wallora.pipeline.query.IngestBatchRepository;
import com.cycads.app.wallora.pipeline.query.IngestItemRepository;
import com.cycads.app.wallora.pipeline.query.IngestTaskRepository;
import com.cycads.app.wallora.pipeline.query.SourceRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 采集运营入口的查询编排：查看执行日志（批次）与逐条状态；手工触发委托 {@link IngestTaskService}。
 *
 * <p>控制器只依赖本服务的返回视图，不直接接触实体与仓储（ArchUnit 的 api 边界规则）。
 * 触发失败按错误码区分：图源未注册 / 参数不合法 → 400；图源停用 → 409；发现或取图失败 → 502。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class IngestAdminService {

    /**
     * 执行日志（批次）视图。{@code taskId}/{@code taskName} 仅在由采集任务执行（含「运行采集」自动建任务）
     * 时非空；定时、推送等无任务批次为空。
     */
    public record BatchView(
            Long id,
            Long taskId,
            String taskName,
            Long sourceId,
            String trigger,
            Map<String, Object> params,
            OffsetDateTime startedAt,
            OffsetDateTime finishedAt,
            int discovered,
            int fetched,
            int published,
            int skipped,
            int failed
    ) {
        static BatchView of(IngestBatch b, String taskName) {
            return new BatchView(b.getId(), b.getTaskId(), taskName, b.getSourceId(), b.getTrigger(), b.getParams(),
                    b.getStartedAt(), b.getFinishedAt(), b.getNDiscovered(), b.getNFetched(),
                    b.getNPublished(), b.getNSkipped(), b.getNFailed());
        }
    }

    public record ItemView(
            Long id,
            Long batchId,
            String externalId,
            String stage,
            String status,
            int attempts,
            String lastError,
            String rawKey,
            OffsetDateTime updatedAt,
            String title,
            Long imageId,
            String imageKey
    ) {
        static ItemView of(IngestItem i, String title, Long imageId, String imageKey) {
            return new ItemView(i.getId(), i.getBatchId(), i.getExternalId(),
                    i.getStage() == null ? null : i.getStage().name(), i.getStatus(),
                    i.getAttempts(), i.getLastError(), i.getRawKey(), i.getUpdatedAt(),
                    title, imageId, imageKey);
        }
    }

    private final IngestTaskService taskService;
    private final IngestTaskRepository taskRepository;
    private final IngestBatchRepository batchRepository;
    private final IngestItemRepository itemRepository;
    private final SourceRepository sourceRepository;
    private final ImageRepository imageRepository;

    /** 手工触发一次采集（同步执行）：自动创建任务并执行，返回批次摘要。 */
    public IngestPipeline.BatchSummary trigger(String source, String query, int limit) {
        return trigger(source, query, limit, null);
    }

    /**
     * 按分类触发采集：自动创建任务后执行；检索词为空时由任务服务回退分类的 {@code searchKeyword}
     * （为空回退 slug），新入库图片归入该分类。
     */
    public IngestPipeline.BatchSummary trigger(String source, String query, int limit, String categorySlug) {
        log.info("手工触发采集: source={} query={} limit={} categorySlug={}", source, query, limit, categorySlug);
        return taskService.runQuick(source, query, limit, categorySlug, null);
    }

    @Transactional(readOnly = true)
    public List<BatchView> recentBatches() {
        log.trace("查询最近采集批次");
        List<IngestBatch> batches = batchRepository.findTop50ByOrderByIdDesc();
        Set<Long> taskIds = batches.stream().map(IngestBatch::getTaskId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, String> taskNames = taskIds.isEmpty() ? Map.of()
                : taskRepository.findAllById(taskIds).stream()
                        .collect(Collectors.toMap(IngestTask::getId, IngestTask::getName));
        return batches.stream()
                .map(batch -> BatchView.of(batch,
                        batch.getTaskId() == null ? null : taskNames.get(batch.getTaskId())))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<ItemView> batchItems(Long batchId) {
        log.trace("查询采集批次条目: batchId={}", batchId);
        List<IngestItem> items = itemRepository.findByBatchIdOrderByIdAsc(batchId);
        Map<Long, String> sourceNames = new HashMap<>();
        List<ItemView> views = new ArrayList<>(items.size());
        for (IngestItem item : items) {
            String sourceName = sourceNames.computeIfAbsent(item.getSourceId(), sourceId ->
                    sourceRepository.findById(sourceId).map(s -> s.getName()).orElse(null));
            Image image = sourceName == null ? null
                    : imageRepository.findBySourceAndExternalId(sourceName, item.getExternalId()).orElse(null);
            String title = image != null ? image.getTitle() : normalizedTitle(item.getNormalized(), item.getExternalId());
            views.add(ItemView.of(item, title,
                    image == null ? null : image.getId(),
                    image == null ? null : image.getOriginalKey()));
        }
        return views;
    }

    private static String normalizedTitle(Map<String, Object> normalized, String fallback) {
        if (normalized != null) {
            Object raw = normalized.get("title");
            if (raw instanceof String text && !text.isBlank()) {
                return text.trim();
            }
        }
        return fallback;
    }
}
