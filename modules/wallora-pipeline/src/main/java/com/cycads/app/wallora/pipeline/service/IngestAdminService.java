package com.cycads.app.wallora.pipeline.service;

import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.common.error.ErrorCode;
import com.cycads.app.wallora.content.domain.Category;
import com.cycads.app.wallora.content.domain.Image;
import com.cycads.app.wallora.content.query.CategoryRepository;
import com.cycads.app.wallora.content.query.ImageRepository;
import com.cycads.app.wallora.pipeline.domain.IngestBatch;
import com.cycads.app.wallora.pipeline.domain.IngestItem;
import com.cycads.app.wallora.pipeline.query.IngestBatchRepository;
import com.cycads.app.wallora.pipeline.query.IngestItemRepository;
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

/**
 * 采集运营入口的编排层：手工触发批次、查看批次与条目状态。
 *
 * <p>控制器只依赖本服务的返回视图，不直接接触实体与仓储（ArchUnit 的 api 边界规则）。
 * 触发失败按错误码区分：图源未注册 / 参数不合法 → 400；图源停用 → 409；发现或取图失败 → 502。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class IngestAdminService {

    public record BatchView(
            Long id,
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
        static BatchView of(IngestBatch b) {
            return new BatchView(b.getId(), b.getSourceId(), b.getTrigger(), b.getParams(),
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

    private final IngestPipeline pipeline;
    private final IngestBatchRepository batchRepository;
    private final IngestItemRepository itemRepository;
    private final CategoryRepository categoryRepository;
    private final ImageRepository imageRepository;
    private final SourceRepository sourceRepository;

    /** 手工触发一次采集（同步执行）。 */
    public IngestPipeline.BatchSummary trigger(String source, String query, int limit) {
        return trigger(source, query, limit, null);
    }

    /**
     * 按分类触发采集：传入 {@code categorySlug} 时，若请求没给 query，则用分类配置的
     * {@code searchKeyword}（为空回退 slug）填入适配器模板；新入库图片归入该分类。
     */
    public IngestPipeline.BatchSummary trigger(String source, String query, int limit, String categorySlug) {
        if (source == null || source.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "source 不可为空");
        }
        Category category = resolveCategory(categorySlug);
        String effectiveQuery = query == null ? "" : query.trim();
        if (effectiveQuery.isEmpty() && category != null) {
            String kw = category.getSearchKeyword();
            effectiveQuery = (kw == null || kw.isBlank()) ? category.getSlug() : kw.trim();
        }
        try {
            return pipeline.run(source.trim(), effectiveQuery, limit, "manual",
                    category == null ? null : category.getId());
        } catch (BusinessException e) {
            throw e;
        } catch (IllegalArgumentException e) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, e.getMessage());
        } catch (RuntimeException e) {
            log.warn("手工触发采集失败: source={}", source, e);
            throw new BusinessException(ErrorCode.INGEST_ADAPTER_FAILED, "采集失败: " + e.getMessage());
        }
    }

    private Category resolveCategory(String categorySlug) {
        if (categorySlug == null || categorySlug.isBlank()) {
            return null;
        }
        String slug = categorySlug.trim();
        return categoryRepository.findBySlug(slug)
                .filter(c -> "active".equals(c.getStatus()))
                .orElseThrow(() -> new BusinessException(ErrorCode.BAD_REQUEST, "分类不存在: " + slug));
    }

    @Transactional(readOnly = true)
    public List<BatchView> recentBatches() {
        return batchRepository.findTop50ByOrderByIdDesc().stream().map(BatchView::of).toList();
    }

    @Transactional(readOnly = true)
    public List<ItemView> batchItems(Long batchId) {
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
