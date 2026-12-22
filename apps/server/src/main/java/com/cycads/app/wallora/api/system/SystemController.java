package com.cycads.app.wallora.api.system;

import com.cycads.app.wallora.pipeline.error.PipelineException;
import com.cycads.app.wallora.common.api.ApiResponse;
import com.cycads.app.wallora.common.error.ErrorCode;
import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.quota.EntitlementService;
import com.cycads.app.wallora.storage.StorageService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 装配自检：确认各模块被正确装配、配置项已绑定。
 * 阶段 0 用它作为 W1 验收点，之后可移除或收敛到 actuator。
 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class SystemController {

    private final StorageService storageService;
    private final EntitlementService entitlementService;

    @GetMapping("/ping")
    public ApiResponse<Map<String, Object>> ping() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("app", "wallora");
        body.put("storageProvider", storageService.provider());
        body.put("guestEntitlement", entitlementService.check(null));
        return ApiResponse.ok(body);
    }

    /** 错误码链路自检：应返回 code=43002。 */
    @GetMapping("/ping/error")
    public ApiResponse<Void> errorSample() {
        throw PipelineException.adapterFailed("示例异常");
    }
}
