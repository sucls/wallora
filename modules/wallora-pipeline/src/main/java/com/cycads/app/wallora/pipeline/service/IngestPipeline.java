package com.cycads.app.wallora.pipeline.service;

import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.common.error.ErrorCode;
import com.cycads.app.wallora.content.domain.Category;
import com.cycads.app.wallora.content.domain.Image;
import com.cycads.app.wallora.content.query.ImageRepository;
import com.cycads.app.wallora.content.service.CategoryService;
import com.cycads.app.wallora.content.service.TagService;
import com.cycads.app.wallora.ingest.model.Candidate;
import com.cycads.app.wallora.ingest.model.DiscoverRequest;
import com.cycads.app.wallora.ingest.model.FetchedAsset;
import com.cycads.app.wallora.ingest.spi.IngestAdapter;
import com.cycads.app.wallora.ingest.spi.IngestAdapterRegistry;
import com.cycads.app.wallora.ingest.spi.IngestStage;
import com.cycads.app.wallora.ingest.model.NormalizedItem;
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
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * 入库管道（方案 6.2）：编排 {@code discover → acquire → normalize → verify → 存原图 → 落库}，
 * 并维护 {@code ingest_batches} / {@code ingest_items} 状态机。
 *
 * <p>职责边界：适配器只负责前三段；校验、存储、幂等与落库对所有来源一致；
 * 字段映射交给 {@link ImageDraftMapper}，对象 key 规则交给 {@link IngestObjectKeys}。
 *
 * <p>归类（category）优先用触发方传入的目标分类；未指定时按适配器的 {@code categoryHint}
 * 解析已存在的启用分类（slug），仍未命中则留空。
 * 适配器声明 {@code autoPublish=true} 且权利位可分发时（如本地目录源）入库即上架，
 * 其余来源保持待审/私有。派生图（derive）与 CLIP 自动打标属于 worker 管线，暂不在此实现。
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
    private final TagService tagService;
    private final CategoryService categoryService;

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
        return run(sourceKey, query, limit, trigger, null);
    }

    /**
     * 跑一次采集批次，并把新入库图片归到指定分类（按分类采集时使用）。
     *
     * @param categoryId 目标分类 id；为空时不归类
     */
    @Transactional
    public BatchSummary run(String sourceKey, String query, int limit, String trigger, Long categoryId) {
        IngestAdapter adapter = registry.require(sourceKey);
        SourceEntity source = sourceRepository.findByName(sourceKey)
                .orElseGet(() -> sourceRepository.save(SourceEntity.forAdapter(adapter)));
        if (!source.isEnabled()) {
            throw new BusinessException(ErrorCode.INGEST_SOURCE_DISABLED, "图源已停用: " + sourceKey);
        }
        int effectiveLimit = clampLimit(limit);
        IngestBatch batch = batchRepository.save(IngestBatch.start(
                source.getId(), trigger, batchParams(query, effectiveLimit, categoryId)));

        List<Candidate> candidates = adapter.discover(new DiscoverRequest(query, effectiveLimit, null));

        // limit 约束的是「本次真正尝试处理的新条目」：已成功的重复条目只计入 skipped，
        // 不占配额，这样目录扫描等全量枚举型图源重复跑批次时能持续推进到新文件。
        int examined = 0;
        int attempted = 0;
        int stored = 0;
        int skipped = 0;
        int failed = 0;
        for (Candidate candidate : candidates) {
            if (attempted >= effectiveLimit) {
                break;
            }
            examined++;
            Outcome outcome = process(adapter, source, batch, candidate, categoryId);
            if (outcome == Outcome.SKIPPED) {
                skipped++;
                continue;
            }
            attempted++;
            if (outcome == Outcome.STORED) {
                stored++;
            } else {
                failed++;
            }
        }

        batch.recordDiscovered(examined);
        batch.finish(stored, 0, skipped, failed);
        batchRepository.save(batch);
        source.markSynced(OffsetDateTime.now());
        sourceRepository.save(source);

        long batchId = batch.getId() == null ? 0L : batch.getId();
        return new BatchSummary(batchId, sourceKey, examined, stored, skipped, failed);
    }

    private Outcome process(IngestAdapter adapter, SourceEntity source, IngestBatch batch,
                            Candidate candidate, Long categoryId) {
        Optional<IngestItem> existing =
                itemRepository.findBySourceIdAndExternalId(source.getId(), candidate.externalId());
        if (alreadyIngested(adapter, candidate, existing)) {
            return Outcome.SKIPPED;
        }
        IngestItem item = startOrRetry(existing, batch, source, candidate);
        try {
            return ingest(adapter, candidate, item, categoryId);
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

    private Outcome ingest(IngestAdapter adapter, Candidate candidate, IngestItem item, Long categoryId) {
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
        return storeAndPersist(adapter, candidate, item, normalized, asset, categoryId);
    }

    private Outcome storeAndPersist(IngestAdapter adapter, Candidate candidate, IngestItem item,
                                    NormalizedItem normalized, FetchedAsset asset, Long categoryId) {
        String rawKey = storeRaw(adapter.sourceKey(), candidate.externalId(), asset.rawMeta());
        String key = IngestObjectKeys.original(adapter.sourceKey(), candidate.externalId(), asset.contentType());
        storageService.put(key, asset.bytes(), asset.contentType());

        Long effectiveCategoryId = categoryId != null ? categoryId : resolveCategoryHint(normalized.categoryHint());
        Image image = Image.create(draftMapper.toDraft(normalized, key, OffsetDateTime.now(), effectiveCategoryId));
        if (adapter.autoPublish() && image.isDistributable()) {
            image.publish(null);
        }
        Image saved = imageRepository.save(image);
        tagService.attachAuto(saved.getId(), normalized.tags());

        item.succeed(IngestStage.STORED, rawKey, draftMapper.snapshot(normalized));
        itemRepository.save(item);
        return Outcome.STORED;
    }

    private void advance(IngestItem item, IngestStage stage) {
        item.advance(stage);
        itemRepository.save(item);
    }

    /** 适配器给出的分类 slug 线索：仅当分类存在且启用时采用，未命中保持未归类。 */
    private Long resolveCategoryHint(String hint) {
        if (hint == null || hint.isBlank()) {
            return null;
        }
        return categoryService.findBySlug(hint.trim().toLowerCase(Locale.ROOT))
                .filter(category -> "active".equals(category.getStatus()))
                .map(Category::getId)
                .orElse(null);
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

    private static Map<String, Object> batchParams(String query, int limit, Long categoryId) {
        Map<String, Object> params = new java.util.LinkedHashMap<>();
        params.put("query", query == null ? "" : query);
        params.put("limit", limit);
        if (categoryId != null) {
            params.put("categoryId", categoryId);
        }
        return params;
    }
}
