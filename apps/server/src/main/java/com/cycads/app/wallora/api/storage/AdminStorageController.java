package com.cycads.app.wallora.api.storage;

import com.cycads.app.wallora.storage.error.StorageException;
import com.cycads.app.wallora.account.security.RequirePermission;
import com.cycads.app.wallora.common.api.ApiResponse;
import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.common.error.ErrorCode;
import com.cycads.app.wallora.storage.StorageRuntime;
import com.cycads.app.wallora.storage.admin.StorageInventory;
import com.cycads.app.wallora.storage.admin.StorageSyncService;
import com.cycads.app.wallora.storage.admin.SyncReport;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 管理端 · 存储运维：查看当前存储与 S3 目标配置、在线保存 S3 配置、探测连通性、
 * 把本地对象同步到 S3、运行时切换存储提供方（local / s3）。
 *
 * <p>配置与切换落库并立即生效（无需重启）；切换 s3 前会探测目标桶连通性，不可达则拒绝。
 * 同步只写入目标桶、不删除本地文件，可反复执行（已存在且大小一致自动跳过）。
 */
@RestController
@RequestMapping("/api/admin/storage")
@RequiredArgsConstructor
@RequirePermission("storage:manage")
public class AdminStorageController {

    private final StorageSyncService storageSyncService;

    public record SyncRequest(Boolean overwrite) {
    }

    public record S3ConfigRequest(String endpoint, String region, String bucket,
                                  String accessKey, String secretKey, Boolean pathStyle) {
        StorageRuntime.S3ConfigUpdate toUpdate() {
            return new StorageRuntime.S3ConfigUpdate(endpoint, region, bucket, accessKey, secretKey, pathStyle);
        }
    }

    public record ProviderRequest(String provider) {
    }

    @GetMapping
    public ApiResponse<StorageInventory> inventory() {
        return ApiResponse.ok(storageSyncService.inventory());
    }

    @PutMapping("/config")
    public ApiResponse<StorageInventory> saveConfig(@RequestBody S3ConfigRequest request) {
        return ApiResponse.ok(storageSyncService.saveS3Config(request.toUpdate()));
    }

    @PostMapping("/provider")
    public ApiResponse<StorageInventory> switchProvider(@RequestBody ProviderRequest request) {
        return ApiResponse.ok(storageSyncService.switchProvider(request.provider()));
    }

    @PostMapping("/probe")
    public ApiResponse<StorageSyncService.ProbeResult> probe() {
        return ApiResponse.ok(storageSyncService.probe());
    }

    @PostMapping("/sync")
    public ApiResponse<SyncReport> sync(@RequestBody(required = false) SyncRequest request) {
        boolean overwrite = request != null && Boolean.TRUE.equals(request.overwrite());
        try {
            return ApiResponse.ok(storageSyncService.syncToS3(overwrite));
        } catch (IllegalStateException | IllegalArgumentException e) {
            throw StorageException.badRequest(e.getMessage());
        } catch (RuntimeException e) {
            throw StorageException.internal("同步失败：{}", e.getMessage());
        }
    }
}
