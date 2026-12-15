package com.cycads.app.wallora.pipeline.service;

import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.common.error.ErrorCode;
import com.cycads.app.wallora.pipeline.domain.IngestBatch;
import com.cycads.app.wallora.pipeline.domain.IngestItem;
import com.cycads.app.wallora.pipeline.query.IngestBatchRepository;
import com.cycads.app.wallora.pipeline.query.IngestItemRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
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
            OffsetDateTime updatedAt
    ) {
        static ItemView of(IngestItem i) {
            return new ItemView(i.getId(), i.getBatchId(), i.getExternalId(),
                    i.getStage() == null ? null : i.getStage().name(), i.getStatus(),
                    i.getAttempts(), i.getLastError(), i.getRawKey(), i.getUpdatedAt());
        }
    }

    private final IngestPipeline pipeline;
    private final IngestBatchRepository batchRepository;
    private final IngestItemRepository itemRepository;

    /** 手工触发一次采集（同步执行）。 */
    public IngestPipeline.BatchSummary trigger(String source, String query, int limit) {
        if (source == null || source.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "source 不可为空");
        }
        try {
            return pipeline.run(source.trim(), query == null ? "" : query, limit, "manual");
        } catch (BusinessException e) {
            throw e;
        } catch (IllegalArgumentException e) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, e.getMessage());
        } catch (RuntimeException e) {
            log.warn("手工触发采集失败: source={}", source, e);
            throw new BusinessException(ErrorCode.INGEST_ADAPTER_FAILED, "采集失败: " + e.getMessage());
        }
    }

    @Transactional(readOnly = true)
    public List<BatchView> recentBatches() {
        return batchRepository.findTop50ByOrderByIdDesc().stream().map(BatchView::of).toList();
    }

    @Transactional(readOnly = true)
    public List<ItemView> batchItems(Long batchId) {
        return itemRepository.findByBatchIdOrderByIdAsc(batchId).stream().map(ItemView::of).toList();
    }
}
