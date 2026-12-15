package com.cycads.app.wallora.api;

import com.cycads.app.wallora.common.api.ApiResponse;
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

    private final IngestAdminService ingestAdminService;

    public record RunRequest(String source, String query, Integer limit) {
    }

    @PostMapping("/runs")
    public ApiResponse<IngestPipeline.BatchSummary> run(@RequestBody RunRequest request) {
        int limit = request.limit() == null ? 20 : request.limit();
        return ApiResponse.ok(ingestAdminService.trigger(request.source(), request.query(), limit));
    }

    @GetMapping("/batches")
    public ApiResponse<List<IngestAdminService.BatchView>> batches() {
        return ApiResponse.ok(ingestAdminService.recentBatches());
    }

    @GetMapping("/batches/{id}/items")
    public ApiResponse<List<IngestAdminService.ItemView>> items(@PathVariable Long id) {
        return ApiResponse.ok(ingestAdminService.batchItems(id));
    }
}
