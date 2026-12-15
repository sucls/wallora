package com.cycads.app.wallora.pipeline.service;

import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.common.error.ErrorCode;
import com.cycads.app.wallora.content.domain.Image;
import com.cycads.app.wallora.content.query.ImageRepository;
import com.cycads.app.wallora.ingest.Candidate;
import com.cycads.app.wallora.ingest.DiscoverRequest;
import com.cycads.app.wallora.ingest.FetchedAsset;
import com.cycads.app.wallora.ingest.IngestAdapter;
import com.cycads.app.wallora.ingest.IngestAdapterRegistry;
import com.cycads.app.wallora.ingest.IngestStage;
import com.cycads.app.wallora.ingest.NormalizedItem;
import com.cycads.app.wallora.pipeline.domain.IngestBatch;
import com.cycads.app.wallora.pipeline.domain.IngestItem;
import com.cycads.app.wallora.pipeline.domain.SourceEntity;
import com.cycads.app.wallora.pipeline.query.IngestBatchRepository;
import com.cycads.app.wallora.pipeline.query.IngestItemRepository;
import com.cycads.app.wallora.pipeline.query.SourceRepository;
import com.cycads.app.wallora.pipeline.service.mapping.ImageDraftMapper;
import com.cycads.app.wallora.storage.StorageService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 入库管道（方案 6.2）：编排 {@code discover → acquire → normalize → verify → 存原图 → 落库}，
 * 并维护 {@code ingest_batches} / {@code ingest_items} 状态机。
 *
 * <p>职责边界：适配器只负责前三段；校验、存储、幂等与落库对所有来源一致；
 * 字段映射交给 {@link ImageDraftMapper}，对象 key 规则交给 {@link IngestObjectKeys}。
 *
 * <p>归类（category）与派生图（derive）暂不在此实现：前者由归档规则统一决定，后者属于 worker 管线。
 *
 * <p>幂等与重试：
 * <ul>
 *   <li>{@code ingest_items} 成功过的条目再次出现直接跳过；</li>
 *   <li>{@code images} 已存在同 {@code (source, external_id)} 时不再重复取图；</li>
 *   <li>失败条目重跑时复用同一行，{@code attempts} 递增，错误原因写入 {@code last_error}。</li>
 * </ul>
 *
 * <p>权利位不允许分发的素材不会被拒绝入库，而是由 {@link Image#create} 强制置为 {@code PRIVATE}。
 */
@Service
@RequiredArgsConstructor
public class IngestPipeline {

    /** 一次批次的汇总，供调用方与对账使用。 */
    public record BatchSummary(
            long batchId,
            String source,
            int discovered,
            int stored,
            int skipped,
            int failed
    ) {
    }

    private enum Outcome {STORED, SKIPPED, FAILED}

    private static final int MAX_LIMIT = 100;
    private static final int MAX_ERROR_LENGTH = 500;

    private final IngestAdapterRegistry registry;
    private final SourceRepository sourceRepository;
    private final IngestBatchRepository batchRepository;
    private final IngestItemRepository itemRepository;
    private final ImageRepository imageRepository;
    private final StorageService storageService;
    private final IngestProperties properties;
    private final ImageDraftMapper draftMapper;

    @Transactional
    public BatchSummary run(String sourceKey, String query, int limit) {
        return run(sourceKey, query, limit, "manual");
    }

    /**
     * 跑一次采集批次。
     *
     * @param sourceKey 适配器 sourceKey
     * @param query     检索词
     * @param limit     本次最多处理多少条候选（钳制到 [1, 100]）
     * @param trigger   批次触发方式：manual|schedule|rescan
     */
    @Transactional
    public BatchSummary run(String sourceKey, String query, int limit, String trigger) {
        IngestAdapter adapter = registry.require(sourceKey);
        SourceEntity source = sourceRepository.findByName(sourceKey)
                .orElseGet(() -> sourceRepository.save(SourceEntity.forAdapter(adapter)));
        if (!source.isEnabled()) {
            throw new BusinessException(ErrorCode.INGEST_SOURCE_DISABLED, "图源已停用: " + sourceKey);
        }
        int effectiveLimit = clampLimit(limit);
        IngestBatch batch = batchRepository.save(IngestBatch.start(
                source.getId(), trigger, batchParams(query, effectiveLimit)));

        List<Candidate> candidates = adapter.discover(new DiscoverRequest(query, effectiveLimit, null));
        batch.recordDiscovered(candidates.size());

        int stored = 0;
        int skipped = 0;
        int failed = 0;
        for (Candidate candidate : candidates) {
            Outcome outcome = process(adapter, source, batch, candidate);
            if (outcome == Outcome.STORED) {
                stored++;
            } else if (outcome == Outcome.SKIPPED) {
                skipped++;
            } else {
                failed++;
            }
        }

        batch.finish(stored, 0, skipped, failed);
        batchRepository.save(batch);
        source.markSynced(OffsetDateTime.now());
        sourceRepository.save(source);

        long batchId = batch.getId() == null ? 0L : batch.getId();
        return new BatchSummary(batchId, sourceKey, candidates.size(), stored, skipped, failed);
    }

    private Outcome process(IngestAdapter adapter, SourceEntity source, IngestBatch batch, Candidate candidate) {
        Optional<IngestItem> existing =
                itemRepository.findBySourceIdAndExternalId(source.getId(), candidate.externalId());
        if (alreadyIngested(adapter, candidate, existing)) {
            return Outcome.SKIPPED;
        }
        IngestItem item = startOrRetry(existing, batch, source, candidate);
        try {
            return ingest(adapter, candidate, item);
        } catch (RuntimeException e) {
            failItem(item, e);
            return Outcome.FAILED;
        }
    }

    private boolean alreadyIngested(IngestAdapter adapter, Candidate candidate, Optional<IngestItem> existing) {
        if (existing.isPresent() && existing.get().isSuccess()) {
            return true;
        }
        if (!imageRepository.existsBySourceAndExternalId(adapter.sourceKey(), candidate.externalId())) {
            return false;
        }
        existing.ifPresent(item -> {
            item.skip();
            itemRepository.save(item);
        });
        return true;
    }

    private IngestItem startOrRetry(Optional<IngestItem> existing, IngestBatch batch,
                                    SourceEntity source, Candidate candidate) {
        IngestItem item;
        if (existing.isPresent()) {
            item = existing.get();
            item.retry(batch.getId());
        } else {
            item = IngestItem.start(batch.getId(), source.getId(), candidate.externalId());
        }
        item.advance(IngestStage.DISCOVERED);
        return itemRepository.save(item);
    }

    private Outcome ingest(IngestAdapter adapter, Candidate candidate, IngestItem item) {
        FetchedAsset asset = adapter.acquire(candidate);
        advance(item, IngestStage.FETCHED);

        NormalizedItem normalized = adapter.normalize(candidate, asset);
        advance(item, IngestStage.NORMALIZED);

        String rejection = verify(normalized);
        if (rejection != null) {
            item.fail(rejection);
            itemRepository.save(item);
            return Outcome.FAILED;
        }
        return storeAndPersist(adapter, candidate, item, normalized, asset);
    }

    private Outcome storeAndPersist(IngestAdapter adapter, Candidate candidate, IngestItem item,
                                    NormalizedItem normalized, FetchedAsset asset) {
        String rawKey = storeRaw(adapter.sourceKey(), candidate.externalId(), asset.rawMeta());
        String key = IngestObjectKeys.original(adapter.sourceKey(), candidate.externalId(), asset.contentType());
        storageService.put(key, asset.bytes(), asset.contentType());

        Image image = Image.create(draftMapper.toDraft(normalized, key, OffsetDateTime.now()));
        imageRepository.save(image);

        item.succeed(IngestStage.STORED, rawKey, draftMapper.snapshot(normalized));
        itemRepository.save(item);
        return Outcome.STORED;
    }

    private void advance(IngestItem item, IngestStage stage) {
        item.advance(stage);
        itemRepository.save(item);
    }

    /** 入库门槛校验；返回 null 表示通过，否则为拒绝原因。 */
    private String verify(NormalizedItem item) {
        if (item.rightsFlags() == null) {
            return "缺少权利位：无法判断能否分发";
        }
        if (item.width() <= 0 || item.height() <= 0) {
            return "尺寸非法: " + item.width() + "x" + item.height();
        }
        if (item.longSide() < properties.minLongSide()) {
            return "分辨率不足: 长边 " + item.longSide() + " < " + properties.minLongSide();
        }
        double ratio = item.aspectRatio();
        if (ratio < properties.minAspectRatio()) {
            return String.format("比例不符: h/w=%.2f < %.2f", ratio, properties.minAspectRatio());
        }
        return null;
    }

    private String storeRaw(String source, String externalId, String rawMeta) {
        if (rawMeta == null || rawMeta.isBlank()) {
            return null;
        }
        String key = IngestObjectKeys.raw(source, externalId);
        try {
            storageService.put(key, rawMeta.getBytes(StandardCharsets.UTF_8), "application/json");
            return key;
        } catch (RuntimeException e) {
            // 原始响应留档失败不阻塞入库：主图与许可快照仍可落库，raw_key 留空
            return null;
        }
    }

    private void failItem(IngestItem item, RuntimeException e) {
        String message = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        item.fail(message.length() <= MAX_ERROR_LENGTH ? message : message.substring(0, MAX_ERROR_LENGTH));
        itemRepository.save(item);
    }

    private static int clampLimit(int limit) {
        return Math.max(1, Math.min(limit, MAX_LIMIT));
    }

    private static Map<String, Object> batchParams(String query, int limit) {
        return Map.of("query", query == null ? "" : query, "limit", limit);
    }
}
