package com.cycads.app.wallora.storage;

import com.cycads.app.wallora.storage.local.LocalStorageService;
import com.cycads.app.wallora.storage.s3.S3StorageService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;

/**
 * 存储路由（Primary {@link StorageService}）：按 {@link StorageRuntime} 当前生效的 provider
 * 动态委派给本地或 S3 实现，管理端切换 provider 后立即生效，业务代码（图片 URL、下载、入库）无感知。
 */
@Service
@Primary
@RequiredArgsConstructor
public class StorageRouter implements StorageService {

    private final LocalStorageService local;
    private final S3StorageService s3;
    private final StorageRuntime runtime;

    private StorageService delegate() {
        return StorageRuntime.PROVIDER_S3.equals(runtime.effectiveProvider()) ? s3 : local;
    }

    @Override
    public String put(String key, byte[] bytes, String contentType) {
        return delegate().put(key, bytes, contentType);
    }

    @Override
    public String signedUrl(String key) {
        return delegate().signedUrl(key);
    }

    @Override
    public String signedUrl(String key, long ttlSeconds) {
        return delegate().signedUrl(key, ttlSeconds);
    }

    @Override
    public String downloadUrl(String key, long ttlSeconds) {
        return delegate().downloadUrl(key, ttlSeconds);
    }

    @Override
    public void delete(String key) {
        delegate().delete(key);
    }

    @Override
    public boolean exists(String key) {
        return delegate().exists(key);
    }

    @Override
    public String provider() {
        return delegate().provider();
    }

    @Override
    public boolean verifySignature(String key, long exp, String sig) {
        return delegate().verifySignature(key, exp, sig);
    }

    @Override
    public byte[] read(String key) {
        return delegate().read(key);
    }
}
