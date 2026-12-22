package com.cycads.app.wallora.api.content;

import com.cycads.app.wallora.account.security.RequirePermission;
import com.cycads.app.wallora.common.api.ApiResponse;
import com.cycads.app.wallora.pipeline.service.ImageDerivativeService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 管理端 · 图片派生文件维护：为历史图片补齐缩略图 / 预览图 / 模糊占位（幂等；`force=true` 按最新规格强制重生成）。
 */
@RestController
@RequestMapping("/api/admin/images/derivatives")
@RequiredArgsConstructor
public class AdminImageDerivativeController {

    private final ImageDerivativeService imageDerivativeService;

    @PostMapping("/backfill")
    @RequirePermission("images:write")
    public ApiResponse<ImageDerivativeService.BackfillResult> backfill(
            @RequestParam(defaultValue = "false") boolean force) {
        return ApiResponse.ok(imageDerivativeService.backfillAll(force));
    }
}
