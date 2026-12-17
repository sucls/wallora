package com.cycads.app.wallora.api.ingest;

import com.cycads.app.wallora.account.security.RequirePermission;
import com.cycads.app.wallora.common.api.ApiResponse;
import com.cycads.app.wallora.pipeline.service.IngestCheckConfigService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 管理端 · 入库校验组件。元数据由代码注册表下发，启停与参数写入 ingest_check_configs，
 * 保存即生效（管道下次批次读取新值）。
 */
@RestController
@RequestMapping("/api/admin/ingest/checks")
@RequiredArgsConstructor
public class AdminIngestCheckController {

    private final IngestCheckConfigService checkConfigService;

    @GetMapping
    @RequirePermission("ingest:checks-manage")
    public ApiResponse<List<IngestCheckConfigService.CheckView>> list() {
        return ApiResponse.ok(checkConfigService.list());
    }

    @PutMapping("/{key}")
    @RequirePermission("ingest:checks-manage")
    public ApiResponse<IngestCheckConfigService.CheckView> update(
            @PathVariable String key, @RequestBody UpdateCheckRequest request) {
        return ApiResponse.ok(checkConfigService.update(key, request.enabled(), request.params()));
    }

    /** 修改组件：字段为 null 表示保持不变；params 提供时整体替换并全量校验。 */
    public record UpdateCheckRequest(Boolean enabled, Map<String, Object> params) {
    }
}
