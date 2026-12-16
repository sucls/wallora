package com.cycads.app.wallora.api.ingest;

import com.cycads.app.wallora.account.security.RequirePermission;
import com.cycads.app.wallora.common.api.ApiResponse;
import com.cycads.app.wallora.storage.StorageService;
import com.cycads.app.wallora.pipeline.service.IngestAdminService;
import com.cycads.app.wallora.pipeline.service.IngestPipeline;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 管理端 · 采集任务：手工触发批次、查看批次与逐条状态。
 *
 * <p>手工触发同步执行（便于运营当场看到对账结果）；定时增量同步与鉴权在后续迭代接入。
 */
@RestController
@RequestMapping("/api/admin/ingest")
@RequiredArgsConstructor
public class AdminIngestController {

    private static final long THUMBNAIL_TTL_SECONDS = 21_600L;

    private final IngestAdminService ingestAdminService;
    private final StorageService storageService;

    public record RunRequest(String source, String query, Integer limit, String categorySlug) {
    }

    public record ItemRowView(
            Long id,
            Long batchId,
            String externalId,
            String stage,
            String status,
            int attempts,
            String lastError,
            String rawKey,
            java.time.OffsetDateTime updatedAt,
            String title,
            Long imageId,
            String thumbnailUrl
    ) {
    }

    @PostMapping("/runs")
    @RequirePermission("ingest:run")
    public ApiResponse<IngestPipeline.BatchSummary> run(@RequestBody RunRequest request) {
        int limit = request.limit() == null ? 20 : request.limit();
        return ApiResponse.ok(ingestAdminService.trigger(
                request.source(), request.query(), limit, request.categorySlug()));
    }

    @GetMapping("/batches")
    @RequirePermission({"ingest:read", "ingest:run", "dashboard:view"})
    public ApiResponse<List<IngestAdminService.BatchView>> batches() {
        return ApiResponse.ok(ingestAdminService.recentBatches());
    }

    @GetMapping("/batches/{id}/items")
    @RequirePermission({"ingest:read", "ingest:run", "dashboard:view"})
    public ApiResponse<List<ItemRowView>> items(@PathVariable Long id) {
        List<ItemRowView> rows = ingestAdminService.batchItems(id).stream()
                .map(item -> new ItemRowView(
                        item.id(), item.batchId(), item.externalId(), item.stage(), item.status(),
                        item.attempts(), item.lastError(), item.rawKey(), item.updatedAt(),
                        item.title(), item.imageId(),
                        item.imageKey() == null ? null : storageService.signedUrl(item.imageKey(), THUMBNAIL_TTL_SECONDS)))
                .toList();
        return ApiResponse.ok(rows);
    }
}
