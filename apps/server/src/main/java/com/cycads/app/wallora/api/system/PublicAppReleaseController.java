package com.cycads.app.wallora.api.system;

import com.cycads.app.wallora.common.api.ApiResponse;
import com.cycads.app.wallora.release.domain.AppRelease;
import com.cycads.app.wallora.release.error.ReleaseException;
import com.cycads.app.wallora.release.service.AppReleaseService;
import com.cycads.app.wallora.storage.StorageService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;

/**
 * 客户端应用版本清单与 APK 分发（公开，无需登录）。
 *
 * <p>兼容路径 {@code /wallora-update/latest.json} 与 {@code /wallora-update/wallora-android.apk}
 * 保持旧版已安装 App 的检查更新链路不变；nginx 只做反向代理，不再托管静态更新目录。
 * 另提供标准 API 路径 {@code /api/v1/app/releases/latest} 与不可变历史下载
 * {@code /api/v1/app/releases/{id}/download}。
 */
@RestController
@RequestMapping
@RequiredArgsConstructor
public class PublicAppReleaseController {

    private static final String APK_CONTENT_TYPE = "application/vnd.android.package-archive";

    private final AppReleaseService releaseService;
    private final StorageService storageService;

    /** 兼容清单：直接返回平铺 JSON（不是 ApiResponse 包装），与旧静态 latest.json 完全同构。 */
    @GetMapping({"/wallora-update/latest.json", "/wallora/wallora-update/latest.json"})
    public ResponseEntity<AppReleaseService.Manifest> legacyManifest() {
        return releaseService.currentManifest(AppRelease.PLATFORM_ANDROID, AppRelease.CHANNEL_DEFAULT)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping({"/wallora-update/wallora-android.apk", "/wallora/wallora-update/wallora-android.apk"})
    public ResponseEntity<byte[]> legacyApk() {
        AppRelease current = releaseService.currentPublished(AppRelease.PLATFORM_ANDROID, AppRelease.CHANNEL_DEFAULT)
                .orElseThrow(() -> ReleaseException.notFound("当前无已发布版本"));
        return serve(current, false);
    }

    @GetMapping("/api/v1/app/releases/latest")
    public ApiResponse<AppReleaseService.Manifest> latest() {
        return ApiResponse.ok(releaseService.currentManifest(AppRelease.PLATFORM_ANDROID, AppRelease.CHANNEL_DEFAULT)
                .orElseThrow(() -> ReleaseException.notFound("当前无已发布版本")));
    }

    @GetMapping("/api/v1/app/releases/{id}/download")
    public ResponseEntity<byte[]> download(@PathVariable Long id) {
        return serve(releaseService.apkForDownload(id), true);
    }

    private ResponseEntity<byte[]> serve(AppRelease release, boolean immutable) {
        if (!"local".equals(storageService.provider())) {
            return ResponseEntity.status(HttpStatus.FOUND)
                    .location(URI.create(storageService.downloadUrl(release.getApkKey(), 3600)))
                    .build();
        }
        byte[] bytes = storageService.read(release.getApkKey());
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType(APK_CONTENT_TYPE));
        headers.setContentLength(bytes.length);
        headers.setContentDisposition(ContentDisposition.attachment()
                .filename("wallora-" + release.getVersionName() + ".apk").build());
        headers.setCacheControl(immutable ? "public, max-age=86400, immutable" : "no-store");
        headers.set("X-Content-Type-Options", "nosniff");
        headers.set("X-Release-Sha256", release.getSha256());
        return new ResponseEntity<>(bytes, headers, HttpStatus.OK);
    }
}
