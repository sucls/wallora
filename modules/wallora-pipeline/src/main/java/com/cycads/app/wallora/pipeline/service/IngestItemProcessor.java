package com.cycads.app.wallora.pipeline.service;

import com.cycads.app.wallora.content.domain.Image;
import com.cycads.app.wallora.content.query.ImageRepository;
import com.cycads.app.wallora.content.service.CategoryService;
import com.cycads.app.wallora.content.service.TagService;
import com.cycads.app.wallora.ingest.model.Candidate;
import com.cycads.app.wallora.ingest.model.FetchedAsset;
import com.cycads.app.wallora.ingest.model.NormalizedItem;
import com.cycads.app.wallora.ingest.spi.IngestAdapter;
import com.cycads.app.wallora.ingest.spi.IngestStage;
import com.cycads.app.wallora.ingest.support.ImageMetadataExtractor;
import com.cycads.app.wallora.pipeline.domain.IngestItem;
import com.cycads.app.wallora.pipeline.query.IngestItemRepository;
import com.cycads.app.wallora.pipeline.service.checks.CheckContext;
import com.cycads.app.wallora.pipeline.service.checks.IngestCheckRegistry;
import com.cycads.app.wallora.pipeline.service.mapping.ImageDraftMapper;
import com.cycads.app.wallora.storage.StorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * 单条候选的入库处理：取回 → 归一化 → 校验 → 存原图与派生图 → 落库 → 条目状态。
 *
 * <p>每条候选在独立事务中处理（{@link IngestTransactions}），可被多个工作线程并行调用；
 * 单条失败只回滚该条并把失败原因写入 {@code ingest_items.last_error}，不拖垮整批。
 * 派生图在事务提交后交给 {@link ImageDerivativeScheduler} 后台生成；自动标签在提交后串行关联
 * （标签表存在 {@code (name, type)} 唯一键，串行执行避免并发冲突）。
 *
 * <p>字段映射交给 {@link ImageDraftMapper}，对象 key 规则交给 {@link IngestObjectKeys}；
 * 权利位不允许分发的素材不会被拒绝入库，而是由 {@link Image#create} 强制置为 {@code PRIVATE}。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class IngestItemProcessor {

    public enum Outcome {STORED, SKIPPED, FAILED}

    private static final int MAX_ERROR_LENGTH = 500;

    /** 自动标签串行化锁：避免并行入库时同时创建同名同类型标签触发唯一约束冲突。 */
    private static final Object TAG_ATTACH_LOCK = new Object();

    private record ItemResult(Outcome outcome, Long imageId, Image image, List<String> tags) {
        static ItemResult skipped() {
            return new ItemResult(Outcome.SKIPPED, null, null, List.of());
        }

        static ItemResult failed() {
            return new ItemResult(Outcome.FAILED, null, null, List.of());
        }
    }

    private final IngestItemRepository itemRepository;
    private final ImageRepository imageRepository;
    private final StorageService storageService;
    private final IngestProperties properties;
    private final ImageDraftMapper draftMapper;
    private final TagService tagService;
    private final CategoryService categoryService;
    private final IngestCheckRegistry checkRegistry;
    private final IngestCheckConfigService checkConfigService;
    private final ImageDerivativeScheduler derivativeScheduler;
    private final IngestTransactions transactions;

    /**
     * 处理单条候选。
     *
     * @return {@link Outcome#STORED} 入库成功、{@link Outcome#SKIPPED} 幂等跳过、{@link Outcome#FAILED} 失败
     */
    public Outcome process(IngestAdapter adapter, Long sourceId, Long batchId,
                           Candidate candidate, Long categoryId) {
        ItemResult result = transactions.requiredNew(
                () -> processInTransaction(adapter, sourceId, batchId, candidate, categoryId));
        if (result.outcome() == Outcome.STORED) {
            // 图片事务已提交：派生图转入后台生成，避免请求被整图解压/缩放阻塞
            derivativeScheduler.schedule(result.image());
            if (result.imageId() != null && result.tags() != null && !result.tags().isEmpty()) {
                attachTagsQuietly(result.imageId(), result.tags());
            }
        }
        return result.outcome();
    }

    private ItemResult processInTransaction(IngestAdapter adapter, Long sourceId, Long batchId,
                                            Candidate candidate, Long categoryId) {
        Optional<IngestItem> existing =
                itemRepository.findBySourceIdAndExternalId(sourceId, candidate.externalId());
        if (alreadyIngested(adapter, candidate, existing)) {
            log.trace("跳过重复候选: source={} externalId={}", adapter.sourceKey(), candidate.externalId());
            return ItemResult.skipped();
        }
        IngestItem item = startOrRetry(existing, batchId, sourceId, candidate);
        try {
            return ingest(adapter, candidate, item, categoryId);
        } catch (RuntimeException e) {
            failItem(adapter.sourceKey(), candidate.externalId(), item, e);
            return ItemResult.failed();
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

    private IngestItem startOrRetry(Optional<IngestItem> existing, Long batchId, Long sourceId,
                                    Candidate candidate) {
        IngestItem item;
        if (existing.isPresent()) {
            item = existing.get();
            item.retry(batchId);
        } else {
            item = IngestItem.start(batchId, sourceId, candidate.externalId());
        }
        item.advance(IngestStage.DISCOVERED);
        return itemRepository.save(item);
    }

    private ItemResult ingest(IngestAdapter adapter, Candidate candidate, IngestItem item, Long categoryId) {
        FetchedAsset asset = adapter.acquire(candidate);
        advance(item, IngestStage.FETCHED);

        NormalizedItem normalized = adapter.normalize(candidate, asset);
        advance(item, IngestStage.NORMALIZED);

        String rejection = checkRegistry.evaluate(
                new CheckContext(normalized, asset), checkConfigService.effectiveConfigs());
        if (rejection != null) {
            log.warn("入库校验拒绝: source={} externalId={} 原因={}",
                    adapter.sourceKey(), candidate.externalId(), rejection);
            item.fail(rejection);
            itemRepository.save(item);
            return ItemResult.failed();
        }
        return storeAndPersist(adapter, candidate, item, normalized, asset, categoryId);
    }

    private ItemResult storeAndPersist(IngestAdapter adapter, Candidate candidate, IngestItem item,
                                       NormalizedItem normalized, FetchedAsset asset, Long categoryId) {
        String rawKey = storeRaw(adapter.sourceKey(), candidate.externalId(), asset.rawMeta());
        String key = IngestObjectKeys.original(adapter.sourceKey(), candidate.externalId(), asset.contentType());
        storageService.put(key, asset.bytes(), asset.contentType());

        Long effectiveCategoryId = categoryId != null ? categoryId : resolveCategoryHint(normalized.categoryHint());
        // 元信息富化（ADR-009）：真实 MIME / 字节数 / SHA-256 / EXIF 等；解析失败不阻塞入库
        ImageMetadataExtractor.AssetInfo meta = ImageMetadataExtractor.extract(
                asset.bytes(), asset.contentType(), Boolean.TRUE.equals(properties.extractGps()));
        Image image = Image.create(draftMapper.toDraft(
                normalized, key, OffsetDateTime.now(), effectiveCategoryId, meta));
        if (adapter.autoPublish() && image.isDistributable()) {
            image.publish(null);
        }
        Image saved = imageRepository.save(image);
        log.info("入库成功: source={} externalId={} imageId={} categoryId={}",
                adapter.sourceKey(), candidate.externalId(), saved.getId(), effectiveCategoryId);

        item.succeed(IngestStage.STORED, rawKey, draftMapper.snapshot(normalized));
        itemRepository.save(item);
        return new ItemResult(Outcome.STORED, saved.getId(), saved,
                normalized.tags() == null ? List.of() : List.copyOf(normalized.tags()));
    }

    /** 自动标签关联：串行执行并在独立事务中提交，失败只告警（不影响已入库图片）。 */
    private void attachTagsQuietly(Long imageId, List<String> tags) {
        synchronized (TAG_ATTACH_LOCK) {
            try {
                tagService.attachAuto(imageId, tags);
            } catch (RuntimeException e) {
                log.warn("写入自动标签失败（不影响入库）: imageId={} 原因={}", imageId, e.getMessage());
            }
        }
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
                .map(category -> category.getId())
                .orElse(null);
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
            log.warn("原始响应留档失败（不阻塞入库）: source={} externalId={} key={} 原因={}",
                    source, externalId, key, e.getMessage());
            return null;
        }
    }

    private void failItem(String source, String externalId, IngestItem item, RuntimeException e) {
        String message = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        log.warn("入库失败: source={} externalId={} 原因={}", source, externalId, message);
        item.fail(message.length() <= MAX_ERROR_LENGTH ? message : message.substring(0, MAX_ERROR_LENGTH));
        itemRepository.save(item);
    }
}
