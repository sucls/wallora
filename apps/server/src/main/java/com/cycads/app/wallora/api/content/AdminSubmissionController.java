package com.cycads.app.wallora.api.content;

import com.cycads.app.wallora.account.security.AuthContext;
import com.cycads.app.wallora.account.security.RequirePermission;
import com.cycads.app.wallora.common.api.ApiResponse;
import com.cycads.app.wallora.pipeline.service.UgcSubmissionService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 管理端 · 投稿审核队列（复用图片库写入权限 {@code images:write}）。
 */
@RestController
@RequestMapping("/api/admin/submissions")
@RequiredArgsConstructor
public class AdminSubmissionController {

    private final UgcSubmissionService submissionService;

    public record ApproveRequest(Long categoryId, String title) {
    }

    public record ReasonRequest(String reason) {
    }

    @GetMapping
    @RequirePermission("images:write")
    public ApiResponse<List<UgcSubmissionService.SubmissionView>> list(
            @RequestParam(required = false) String status) {
        return ApiResponse.ok(submissionService.listForReview(status));
    }

    @PostMapping("/{id}/approve")
    @RequirePermission("images:write")
    public ApiResponse<UgcSubmissionService.SubmissionView> approve(
            @PathVariable Long id, @RequestBody(required = false) ApproveRequest request) {
        Long reviewerId = AuthContext.current().map(p -> p.userId()).orElse(null);
        var view = submissionService.approve(id, reviewerId,
                request == null ? null : request.categoryId(),
                request == null ? null : request.title());
        submissionService.scheduleDerivatives(id);
        return ApiResponse.ok(view);
    }

    @PostMapping("/{id}/reject")
    @RequirePermission("images:write")
    public ApiResponse<UgcSubmissionService.SubmissionView> reject(
            @PathVariable Long id, @RequestBody(required = false) ReasonRequest request) {
        Long reviewerId = AuthContext.current().map(p -> p.userId()).orElse(null);
        return ApiResponse.ok(submissionService.reject(id,
                request == null ? "" : request.reason(), reviewerId));
    }

    @PostMapping("/{id}/takedown")
    @RequirePermission("images:write")
    public ApiResponse<UgcSubmissionService.SubmissionView> takedown(
            @PathVariable Long id, @RequestBody(required = false) ReasonRequest request) {
        Long reviewerId = AuthContext.current().map(p -> p.userId()).orElse(null);
        return ApiResponse.ok(submissionService.takedown(id,
                request == null ? "管理端下架" : request.reason(), reviewerId));
    }
}
