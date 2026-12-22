package com.cycads.app.wallora.storage.s3;

import com.cycads.app.wallora.storage.StorageProperties;
import com.cycads.app.wallora.storage.StorageRuntime;
import com.cycads.app.wallora.storage.StorageService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * S3 兼容对象存储实现（R2 / MinIO / OSS S3 端点）。
 *
 * <p>与本地实现对外语义一致：只暴露“有时效的签名地址”。客户端与预签名器按
 * {@link StorageRuntime} 的生效配置构建，并在管理端保存配置/切换模式后按版本号自动重建，
 * 无需重启进程。实际走哪个存储由 {@code StorageRouter} 按 provider 委派。
 */
@Slf4j
@Service
public class S3StorageService implements StorageService {

    private static final long MAX_PRESIGN_SECONDS = 7L * 24 * 3600;

    private final StorageRuntime runtime;
    private final long defaultTtlSeconds;
    private final Object lock = new Object();
    private volatile Bundle bundle;

    /** 一组与配置快照绑定的客户端；配置版本变化时重建并关闭旧客户端。 */
    private record Bundle(long version, S3Properties properties, S3Client client, S3Presigner presigner) {
    }

    public S3StorageService(StorageRuntime runtime, StorageProperties storageProperties) {
        this.runtime = runtime;
        this.defaultTtlSeconds = storageProperties.defaultTtlSeconds();
    }

    private Bundle bundle() {
        StorageRuntime.Effective effective = runtime.current();
        Bundle current = bundle;
        if (current != null && current.version() == effective.version()) {
            return current;
        }
        synchronized (lock) {
            effective = runtime.current();
            current = bundle;
            if (current != null && current.version() == effective.version()) {
                return current;
            }
            S3Properties properties = StorageRuntime.toProperties(effective.s3());
            Bundle fresh = new Bundle(effective.version(), properties,
                    S3Clients.client(properties), S3Clients.presigner(properties));
            S3Client oldClient = current == null ? null : current.client();
            bundle = fresh;
            if (oldClient != null) {
                oldClient.close();
            }
            log.debug("S3 客户端已重建: version={} bucket={} endpoint={}",
                    fresh.version(), fresh.properties().bucket(), fresh.properties().endpoint());
            return fresh;
        }
    }

    @Override
    public String put(String key, byte[] bytes, String contentType) {
        Bundle current = bundle();
        PutObjectRequest request = PutObjectRequest.builder()
                .bucket(current.properties().bucket())
                .key(key)
                .contentType(contentType)
                .build();
        current.client().putObject(request, RequestBody.fromBytes(bytes));
        log.trace("S3 对象写入: key={} bytes={} contentType={} bucket={}",
                key, bytes.length, contentType, current.properties().bucket());
        return key;
    }

    @Override
    public String signedUrl(String key) {
        return signedUrl(key, defaultTtlSeconds);
    }

    @Override
    public String signedUrl(String key, long ttlSeconds) {
        Bundle current = bundle();
        long ttl = Math.max(1L, Math.min(ttlSeconds, MAX_PRESIGN_SECONDS));
        return current.presigner().presignGetObject(builder -> builder
                        .signatureDuration(Duration.ofSeconds(ttl))
                        .getObjectRequest(request -> request
                                .bucket(current.properties().bucket())
                                .key(key)))
                .url()
                .toString();
    }

    @Override
    public String downloadUrl(String key, long ttlSeconds) {
        Bundle current = bundle();
        long ttl = Math.max(1L, Math.min(ttlSeconds, MAX_PRESIGN_SECONDS));
        String filename = key.substring(key.lastIndexOf('/') + 1);
        String encoded = URLEncoder.encode("wallora-" + filename, StandardCharsets.UTF_8)
                .replace("+", "%20");
        String disposition = "attachment; filename=\"" + encoded + "\"";
        return current.presigner().presignGetObject(builder -> builder
                        .signatureDuration(Duration.ofSeconds(ttl))
                        .getObjectRequest(request -> request
                                .bucket(current.properties().bucket())
                                .key(key)
                                .responseContentDisposition(disposition)))
                .url()
                .toString();
    }

    @Override
    public byte[] read(String key) {
        Bundle current = bundle();
        byte[] bytes = current.client().getObjectAsBytes(GetObjectRequest.builder()
                .bucket(current.properties().bucket())
                .key(key)
                .build()).asByteArray();
        log.trace("S3 对象读取: key={} bytes={} bucket={}", key, bytes.length, current.properties().bucket());
        return bytes;
    }

    @Override
    public void delete(String key) {
        Bundle current = bundle();
        current.client().deleteObject(request -> request
                .bucket(current.properties().bucket())
                .key(key));
        log.trace("S3 对象删除: key={} bucket={}", key, current.properties().bucket());
    }

    @Override
    public boolean exists(String key) {
        Bundle current = bundle();
        try {
            current.client().headObject(HeadObjectRequest.builder()
                    .bucket(current.properties().bucket())
                    .key(key)
                    .build());
            return true;
        } catch (NoSuchKeyException e) {
            return false;
        } catch (S3Exception e) {
            if (e.statusCode() == 404) {
                return false;
            }
            throw e;
        }
    }

    @Override
    public String provider() {
        return "s3";
    }
}
