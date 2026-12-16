package com.cycads.app.wallora.api.ingest;

import com.cycads.app.wallora.account.security.RequirePermission;
import com.cycads.app.wallora.common.api.ApiResponse;
import com.cycads.app.wallora.pipeline.service.SourceAdminService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 管理端 · 图源管理。
 *
 * <p>用于维护库内声明式图源（{@code sources.config}）；YAML 与代码 Bean 源同样出现在列表里，
 * 在此为其写入非空 config 即启用库内覆盖。鉴权（管理员角色）在阶段 2 账号模块落地后接入，
 * 当前仅内网开发环境使用。
 */
@RestController
@RequestMapping("/api/admin/sources")
@RequiredArgsConstructor
public class AdminSourceController {

    private final SourceAdminService sourceAdminService;

    @GetMapping
    @RequirePermission({"sources:manage", "ingest:read", "ingest:run", "dashboard:view"})
    public ApiResponse<List<SourceAdminService.SourceView>> list() {
        return ApiResponse.ok(sourceAdminService.list());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @RequirePermission("sources:manage")
    public ApiResponse<SourceAdminService.SourceView> create(@RequestBody SourceAdminService.CreateSource request) {
        return ApiResponse.ok(sourceAdminService.create(request));
    }

    @PutMapping("/{id}")
    @RequirePermission("sources:manage")
    public ApiResponse<SourceAdminService.SourceView> update(@PathVariable Long id,
                                                             @RequestBody SourceAdminService.UpdateSource request) {
        return ApiResponse.ok(sourceAdminService.update(id, request));
    }
}
