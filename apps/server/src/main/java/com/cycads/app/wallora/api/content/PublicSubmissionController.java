package com.cycads.app.wallora.api.content;

import com.cycads.app.wallora.account.security.AuthContext;
import com.cycads.app.wallora.common.api.ApiResponse;
import com.cycads.app.wallora.pipeline.service.UgcSubmissionService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;

/**
 * C 端 UGC 投稿：登录用户选图上传共享，先审后发，可查看状态与撤回待审核投稿。
 */
@RestController
@RequestMapping("/api/v1/submissions")
@RequiredArgsConstructor
public class PublicSubmissionController {

    private final UgcSubmissionService submissionService;

    @GetMapping
    public ApiResponse<List<UgcSubmissionService.SubmissionView>> mine() {
        Long userId = AuthContext.requireUserId();
        return ApiResponse.ok(submissionService.listByUser(userId));
    }

    @PostMapping(consumes = "multipart/form-data")
    public ApiResponse<UgcSubmissionService.SubmissionView> submit(
            @RequestPart("file") MultipartFile file,
            @RequestParam String title,
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false, defaultValue = "") String notes
    ) throws IOException {
        Long userId = AuthContext.requireUserId();
        return ApiResponse.ok(submissionService.submit(new UgcSubmissionService.UploadCommand(
                userId, title, categoryId, notes, file.getBytes())));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<UgcSubmissionService.SubmissionView> revoke(@PathVariable Long id) {
        Long userId = AuthContext.requireUserId();
        return ApiResponse.ok(submissionService.revoke(id, userId));
    }
}
