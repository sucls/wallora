package com.cycads.app.wallora.api.system;

import com.cycads.app.wallora.account.security.RequirePermission;
import com.cycads.app.wallora.common.api.ApiResponse;
import com.cycads.app.wallora.release.service.AppReleaseService;
import lombok.RequiredArgsConstructor;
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
 * 管理端 · 应用发布：上传 APK、发布 / 下线 / 回滚历史版本。
 *
 * <p>使用 {@code releases:manage} 单一权限点守卫读写；发布状态由数据库部分唯一索引保证同渠道仅一条生效。
 */
@RestController
@RequestMapping("/api/admin/releases")
@RequiredArgsConstructor
public class AdminReleaseController {

    private final AppReleaseService releaseService;

    @GetMapping
    @RequirePermission("releases:manage")
    public ApiResponse<List<AppReleaseService.ReleaseView>> list() {
        return ApiResponse.ok(releaseService.list());
    }

    @PostMapping(consumes = "multipart/form-data")
    @RequirePermission("releases:manage")
    public ApiResponse<AppReleaseService.ReleaseView> upload(
            @RequestPart("file") MultipartFile file,
            @RequestParam String versionName,
            @RequestParam long versionCode,
            @RequestParam(required = false, defaultValue = "") String notes,
            @RequestParam(required = false, defaultValue = "false") boolean forceUpdate,
            @RequestParam(required = false, defaultValue = "0") long minVersionCode,
            @RequestParam(required = false, defaultValue = "true") boolean publish,
            @RequestParam(required = false, defaultValue = "default") String channel
    ) throws IOException {
        return ApiResponse.ok(releaseService.upload(new AppReleaseService.UploadCommand(
                "android", channel, versionName, versionCode, notes, forceUpdate, minVersionCode,
                publish, file.getBytes())));
    }

    @PostMapping("/{id}/publish")
    @RequirePermission("releases:manage")
    public ApiResponse<AppReleaseService.ReleaseView> publish(@PathVariable Long id) {
        return ApiResponse.ok(releaseService.publish(id));
    }

    @PostMapping("/{id}/rollback")
    @RequirePermission("releases:manage")
    public ApiResponse<AppReleaseService.ReleaseView> rollback(@PathVariable Long id) {
        return ApiResponse.ok(releaseService.publish(id));
    }

    @PostMapping("/{id}/unpublish")
    @RequirePermission("releases:manage")
    public ApiResponse<Void> unpublish(@PathVariable Long id) {
        releaseService.unpublish(id);
        return ApiResponse.ok(null);
    }
}
