package com.cycads.app.wallora.pipeline.service;

import com.cycads.app.wallora.pipeline.error.PipelineException;
import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.common.error.ErrorCode;
import com.cycads.app.wallora.content.query.ImageRepository;
import com.cycads.app.wallora.ingest.adapter.push.PushAdapter;
import com.cycads.app.wallora.ingest.support.ImageTypeDetector;
import com.cycads.app.wallora.pipeline.domain.IngestBatch;
import com.cycads.app.wallora.pipeline.domain.IngestItem;
import com.cycads.app.wallora.pipeline.domain.IngestPushInbox;
import com.cycads.app.wallora.pipeline.domain.SourceEntity;
import com.cycads.app.wallora.pipeline.query.IngestBatchRepository;
import com.cycads.app.wallora.pipeline.query.IngestItemRepository;
import com.cycads.app.wallora.pipeline.query.IngestPushInboxRepository;
import com.cycads.app.wallora.pipeline.query.SourceRepository;
import com.cycads.app.wallora.storage.StorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Push 通道入队与触发（ADR-009）：校验客户端推送条目 → 写 {@code ingest_push_inbox}
 * （bytes 模式同时暂存图片字节到对象存储）→ 触发一次 {@code chrome-push} 采集批次。
 *
 * <p>入队不包在外层事务里：即便后续批次因图源停用等失败，已入队条目仍保留为待处理，可在修复后继续采集。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PushIngestService {

    private final IngestProperties properties;

    /** 单条推送：bytes 非空为 bytes 模式（服务端暂存字节），否则为 URL 模式（由适配器下载 originalUrl）。 */
    public record PushItemCommand(
            String originalUrl, String pageUrl, String pageTitle, String alt,
            Integer naturalWidth, Integer naturalHeight, String referrer,
            String capturedAt, String extensionVersion, String contentType, byte[] bytes) {
    }

    /** 失败条目原因（供客户端展示，如「分辨率不足」「无法识别图片格式」）。 */
    public record Failure(String externalId, String error) {
    }

    public record PushResult(int received, int queued, int duplicates,
                             IngestPipeline.BatchSummary batch, List<Failure> failures) {
    }

    private final IngestPushInboxRepository repository;
    private final StorageService storageService;
    private final IngestPipeline pipeline;
    private final ImageRepository imageRepository;
    private final IngestItemRepository itemRepository;
    private final IngestBatchRepository batchRepository;
    private final SourceRepository sourceRepository;

    public PushResult push(List<PushItemCommand> items) {
        if (items == null || items.isEmpty()) {
            throw bad("items 不可为空");
        }
        if (items.size() > properties.maxPushingCount()) {
            throw bad("单次最多推送 " + properties.maxPushingCount() + " 张图片，当前 " + items.size());
        }
        log.info("Push 收到推送请求: received={}", items.size());
        int queued = 0;
        int duplicates = 0;
        for (int i = 0; i < items.size(); i++) {
            PushItemCommand item = items.get(i);
            if (item == null) {
                throw bad("items[" + i + "] 不可为空");
            }
            if (enqueue(item)) {
                queued++;
            } else {
                duplicates++;
            }
        }
        log.info("Push 推送入队完成: received={} queued={} duplicates={}", items.size(), queued, duplicates);
        IngestPipeline.BatchSummary batch;
        if (queued > 0) {
            // 队列里可能还有此前遗留的待处理条目：一次批次尽量全部处理，避免旧条目占住队首
            long pending = repository.countByStatus(IngestPushInbox.STATUS_PENDING);
            int runLimit = (int) Math.max(queued, Math.min(properties.maxPushingCount(), pending));
            log.info("Push 触发采集批次: queued={} pending={} limit={}", queued, pending, runLimit);
            batch = pipeline.run(PushAdapter.SOURCE_KEY, "", runLimit, "push");
        } else if (duplicates > 0) {
            // 全部为重复推送：也记一条「跳过」批次，便于在管理端采集任务里查到推送记录
            log.info("Push 全部为重复推送（图片此前已入库），记录跳过批次: received={} duplicates={}",
                    items.size(), duplicates);
            batch = recordDuplicateBatch(items.size(), duplicates);
        } else {
            batch = null;
        }
        List<Failure> failures = failuresOf(batch);
        if (batch != null) {
            log.info("Push 推送处理完成: batchId={} queued={} stored={} failed={}",
                    batch.batchId(), queued, batch.stored(), batch.failed());
        }
        if (!failures.isEmpty()) {
            failures.forEach(f -> log.warn("Push 推送条目失败: externalId={} 原因={}", f.externalId(), f.error()));
        }
        return new PushResult(items.size(), queued, duplicates, batch, failures);
    }

    private IngestPipeline.BatchSummary recordDuplicateBatch(int received, int duplicates) {
        SourceEntity source = sourceRepository.findByName(PushAdapter.SOURCE_KEY)
                .orElseGet(() -> sourceRepository.save(SourceEntity.declared(
                        PushAdapter.SOURCE_KEY, "push", PushAdapter.class.getName(), true, Map.of())));
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("query", "");
        params.put("limit", received);
        params.put("duplicatesOnly", true);
        IngestBatch batch = IngestBatch.start(source.getId(), "push", params);
        batch.recordDiscovered(duplicates);
        batch.finish(0, 0, duplicates, 0);
        IngestBatch saved = batchRepository.save(batch);
        long batchId = saved.getId() == null ? 0L : saved.getId();
        return new IngestPipeline.BatchSummary(batchId, PushAdapter.SOURCE_KEY, duplicates, 0, duplicates, 0);
    }

    private List<Failure> failuresOf(IngestPipeline.BatchSummary batch) {
        if (batch == null) {
            return List.of();
        }
        return itemRepository.findByBatchIdOrderByIdAsc(batch.batchId()).stream()
                .filter(item -> IngestItem.STATUS_FAILED.equals(item.getStatus()))
                .map(item -> new Failure(item.getExternalId(), item.getLastError()))
                .toList();
    }

    /** @return true 新入队；false 幂等键已存在（排队中或已成功入库）。 */
    private boolean enqueue(PushItemCommand item) {
        String originalUrl = trimToNull(item.originalUrl());
        String pageUrl = trimToNull(item.pageUrl());
        requireHttpUrl(originalUrl, "originalUrl");
        requireHttpUrl(pageUrl, "pageUrl");
        byte[] bytes = item.bytes() != null && item.bytes().length > 0 ? item.bytes() : null;
        if (bytes == null && originalUrl == null) {
            throw bad("每条推送必须上传图片字节或提供 originalUrl");
        }
        String externalId;
        String contentType;
        String mode;
        if (bytes != null) {
            externalId = sha256Hex(bytes);
            ImageTypeDetector.Detected detected = ImageTypeDetector.detect(bytes);
            String declared = trimToNull(item.contentType());
            contentType = detected.contentType() != null ? detected.contentType()
                    : (declared != null ? declared : "application/octet-stream");
            mode = "bytes";
        } else {
            externalId = sha256Hex(((pageUrl == null ? "" : pageUrl) + "\n" + originalUrl)
                    .getBytes(StandardCharsets.UTF_8));
            contentType = trimToNull(item.contentType());
            mode = "url";
        }
        Optional<IngestPushInbox> existing = repository.findByExternalId(externalId);
        String previousFailure = null;
        if (existing.isPresent()) {
            IngestPushInbox row = existing.get();
            if (IngestPushInbox.STATUS_PENDING.equals(row.getStatus())) {
                // 上次取图失败留下的待处理条目：再次推送视为客户端显式重试，覆盖参数/暂存字节后重新入队；
                // 尚在排队且未失败过的条目仍然按重复跳过，避免重复处理。
                if (row.getLastError() == null || row.getLastError().isBlank()) {
                    log.info("Push 重复跳过（已存在待处理条目）: externalId={} originalUrl={}",
                            externalId, originalUrl);
                    return false;
                }
                previousFailure = row.getLastError();
            } else if (imageRepository.existsBySourceAndExternalId(PushAdapter.SOURCE_KEY, externalId)) {
                // 已处理但图片落库失败（例如校验拒绝）时允许重新入队重试
                log.info("Push 重复跳过（图片此前已入库）: externalId={} originalUrl={} pageUrl={}",
                        externalId, originalUrl, pageUrl);
                return false;
            }
        }
        String stagedKey = null;
        if (bytes != null) {
            stagedKey = "push/staging/" + externalId;
            storageService.put(stagedKey, bytes, contentType);
        }
        Map<String, Object> payload = payload(item, originalUrl, pageUrl, mode);
        if (existing.isPresent()) {
            existing.get().reopen(originalUrl, contentType, stagedKey, payload);
            repository.save(existing.get());
            if (previousFailure != null) {
                log.info("Push 失败条目重新入队: externalId={} mode={} originalUrl={} 上次失败={}",
                        externalId, mode, originalUrl, previousFailure);
            } else {
                log.info("Push 重新入队: externalId={} mode={} originalUrl={}", externalId, mode, originalUrl);
            }
        } else {
            repository.save(IngestPushInbox.create(externalId, originalUrl, contentType, stagedKey, payload));
            log.info("Push 入队: externalId={} mode={} originalUrl={}", externalId, mode, originalUrl);
        }
        return true;
    }

    private static Map<String, Object> payload(PushItemCommand item, String originalUrl,
                                               String pageUrl, String mode) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("mode", mode);
        putIfPresent(p, "originalUrl", originalUrl);
        putIfPresent(p, "pageUrl", pageUrl);
        putIfPresent(p, "pageTitle", trimToNull(item.pageTitle()));
        putIfPresent(p, "alt", trimToNull(item.alt()));
        putIfPresent(p, "naturalWidth", item.naturalWidth());
        putIfPresent(p, "naturalHeight", item.naturalHeight());
        putIfPresent(p, "referrer", trimToNull(item.referrer()));
        putIfPresent(p, "capturedAt", trimToNull(item.capturedAt()));
        putIfPresent(p, "extensionVersion", trimToNull(item.extensionVersion()));
        return p;
    }

    private static void requireHttpUrl(String url, String field) {
        if (url == null) {
            return;
        }
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            throw bad(field + " 仅支持 http/https 地址: " + url);
        }
    }

    private static String sha256Hex(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String s = value.replaceAll("[\\u0000-\\u0008\\u000B\\u000C\\u000E-\\u001F]", "").trim();
        return s.isEmpty() ? null : s;
    }

    private static void putIfPresent(Map<String, Object> map, String key, Object value) {
        if (value != null) {
            map.put(key, value);
        }
    }

    private static BusinessException bad(String message) {
        return PipelineException.badRequest(message);
    }
}
