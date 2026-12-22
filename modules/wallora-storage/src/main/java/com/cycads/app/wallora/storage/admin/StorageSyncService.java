package com.cycads.app.wallora.storage.admin;

import com.cycads.app.wallora.storage.error.StorageException;
import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.common.error.ErrorCode;
import com.cycads.app.wallora.storage.StorageProperties;
import com.cycads.app.wallora.storage.StorageRuntime;
import com.cycads.app.wallora.storage.s3.S3Clients;
import com.cycads.app.wallora.storage.s3.S3Properties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Response;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * 存储运维服务：本地对象统计、S3 配置在线保存、连通性探测、本地 → S3 批量同步与运行时切换提供方。
 *
 * <p>配置与切换均落 {@code storage_settings} 并触发 {@code StorageRuntime} 重建，立即生效、无需重启；
 * 切换到 s3 前先探测目标桶连通性，不可用则拒绝切换，避免把线上图片地址切到不可达端点。
 * 同步按 key 原样复制（{@code images/...}、{@code raw/...}），幂等：目标已存在且大小一致则跳过。
 */
@Slf4j
@Service
public class StorageSyncService {

    /** 探测阶段最多统计的远端对象数，避免超大桶拖慢请求。 */
    private static final long MAX_PROBE_OBJECTS = 100_000L;
    private static final int MAX_FAILURES = 50;

    private final StorageProperties storageProperties;
    private final StorageRuntime runtime;
    private final Path localRoot;

    public StorageSyncService(StorageProperties storageProperties, StorageRuntime runtime) {
        this.storageProperties = storageProperties;
        this.runtime = runtime;
        this.localRoot = Paths.get(storageProperties.localRoot()).toAbsolutePath().normalize();
    }

    public Path localRoot() {
        return localRoot;
    }

    /** 本地对象统计 + 当前生效提供方 + S3 目标配置概览（不回显密钥）。 */
    public StorageInventory inventory() {
        long[] total = new long[2];
        long[] images = new long[2];
        long[] raw = new long[2];
        for (Path file : objectFiles()) {
            long size = sizeOf(file);
            total[0]++;
            total[1] += size;
            String key = keyOf(file);
            if (key.startsWith("images/")) {
                images[0]++;
                images[1] += size;
            } else if (key.startsWith("raw/")) {
                raw[0]++;
                raw[1] += size;
            }
        }
        StorageRuntime.Effective effective = runtime.current();
        StorageRuntime.S3Config s3 = effective.s3();
        String accessKey = s3.accessKey();
        String hint = accessKey == null || accessKey.isBlank()
                ? ""
                : accessKey.substring(0, Math.min(4, accessKey.length())) + "****";
        return new StorageInventory(
                effective.provider(),
                localRoot.toString(),
                total[0], total[1],
                images[0], images[1],
                raw[0], raw[1],
                new StorageInventory.S3Info(
                        s3.configured(),
                        s3.endpointOrEmpty(),
                        s3.region() == null ? "" : s3.region(),
                        s3.bucket() == null ? "" : s3.bucket(),
                        s3.pathStyle(),
                        hint,
                        accessKey != null && !accessKey.isBlank(),
                        s3.secretKey() != null && !s3.secretKey().isBlank()));
    }

    /** 保存 S3 配置覆盖（留空的 Access Key / Secret Key 保持原值），立即生效并返回最新概览。 */
    public StorageInventory saveS3Config(StorageRuntime.S3ConfigUpdate update) {
        runtime.saveS3Config(update);
        return inventory();
    }

    /**
     * 切换当前生效提供方（local / s3），立即生效无需重启。
     * 切到 s3 前先校验配置完整并探测连通性，不可达时拒绝切换。
     */
    public StorageInventory switchProvider(String provider) {
        String normalized = provider == null ? "" : provider.trim().toLowerCase(Locale.ROOT);
        if (!StorageRuntime.PROVIDER_LOCAL.equals(normalized) && !StorageRuntime.PROVIDER_S3.equals(normalized)) {
            throw StorageException.badRequest("存储提供方仅支持 local / s3: " + provider);
        }
        if (StorageRuntime.PROVIDER_S3.equals(normalized)) {
            StorageRuntime.S3Config config = runtime.s3Config();
            if (!config.configured()) {
                throw StorageException.badRequest("请先完善并保存 S3 配置（Bucket / Access Key / Secret Key 必填）");
            }
            ProbeResult result = probeConfig(config);
            if (!result.reachable()) {
                throw StorageException.badRequest("S3 连接不可用，未切换：" + result.message());
            }
        }
        runtime.switchProvider(normalized);
        return inventory();
    }

    /** 探测当前生效 S3 配置是否可达：列出桶内对象数（上限 10 万）。 */
    public ProbeResult probe() {
        StorageRuntime.S3Config config = runtime.s3Config();
        if (!config.configured()) {
            return new ProbeResult(false, 0L, "尚未配置 S3（可在下方填写配置并保存）");
        }
        return probeConfig(config);
    }

    private ProbeResult probeConfig(StorageRuntime.S3Config config) {
        if (!config.configured()) {
            return new ProbeResult(false, 0L, "尚未配置 S3（可在下方填写配置并保存）");
        }
        S3Properties properties = StorageRuntime.toProperties(config);
        long count = 0L;
        String continuation = null;
        try (S3Client client = S3Clients.client(properties)) {
            do {
                ListObjectsV2Response response = client.listObjectsV2(ListObjectsV2Request.builder()
                        .bucket(config.bucket())
                        .maxKeys(1000)
                        .continuationToken(continuation)
                        .build());
                count += response.keyCount() == null ? 0 : response.keyCount();
                continuation = Boolean.TRUE.equals(response.isTruncated()) ? response.nextContinuationToken() : null;
            } while (continuation != null && count < MAX_PROBE_OBJECTS);
            return new ProbeResult(true, count, "连接成功，桶 " + config.bucket() + " 可访问");
        } catch (RuntimeException e) {
            return new ProbeResult(false, 0L, rootMessage(e));
        }
    }

    /**
     * 把本地存储根目录下的所有对象同步到 S3（key 不变）。
     *
     * @param overwrite true 时无条件重传；false 时目标已存在且大小一致则跳过
     */
    public SyncReport syncToS3(boolean overwrite) {
        StorageRuntime.S3Config config = runtime.s3Config();
        if (!config.configured()) {
            throw new IllegalStateException("尚未配置 S3（可在「存储管理」在线填写并保存），无法同步");
        }
        long startedAt = System.currentTimeMillis();
        if (!Files.isDirectory(localRoot)) {
            log.warn("同步到 S3 中止，本地存储目录不存在: root={}", localRoot);
            return new SyncReport(0, 0, 0, 0, 0L, List.of("本地存储目录不存在: " + localRoot),
                    System.currentTimeMillis() - startedAt);
        }
        int scanned = 0;
        int uploaded = 0;
        int skipped = 0;
        long bytesUploaded = 0L;
        List<String> failures = new ArrayList<>();
        List<Path> files = objectFiles();
        log.info("开始同步本地对象到 S3: bucket={} overwrite={} 文件数={}",
                config.bucket(), overwrite, files.size());
        S3Properties properties = StorageRuntime.toProperties(config);
        try (S3Client client = S3Clients.client(properties)) {
            for (Path file : files) {
                scanned++;
                String key = keyOf(file);
                try {
                    long size = Files.size(file);
                    if (!overwrite && remoteSize(client, config.bucket(), key) == size) {
                        skipped++;
                        continue;
                    }
                    PutObjectRequest request = PutObjectRequest.builder()
                            .bucket(config.bucket())
                            .key(key)
                            .contentType(contentType(key))
                            .build();
                    client.putObject(request, RequestBody.fromFile(file));
                    uploaded++;
                    bytesUploaded += size;
                } catch (Exception e) {
                    if (failures.size() < MAX_FAILURES) {
                        failures.add(key + " → " + rootMessage(e));
                    }
                }
            }
        }
        int failed = scanned - uploaded - skipped;
        long costMs = System.currentTimeMillis() - startedAt;
        if (failed > 0) {
            log.warn("同步本地对象到 S3 完成（存在失败）: bucket={} scanned={} uploaded={} skipped={} failed={} 耗时={}ms 示例={}",
                    config.bucket(), scanned, uploaded, skipped, failed, costMs, failures);
        } else {
            log.info("同步本地对象到 S3 完成: bucket={} scanned={} uploaded={} skipped={} bytes={} 耗时={}ms",
                    config.bucket(), scanned, uploaded, skipped, bytesUploaded, costMs);
        }
        return new SyncReport(scanned, uploaded, skipped, failed, bytesUploaded,
                List.copyOf(failures), costMs);
    }

    /**
     * 对象存储语义下的本地文件：只包含 {@code images/} 与 {@code raw/} 两个前缀目录，
     * 不把 {@code seed/}（开发种子素材）等非存储对象同步到桶里。
     */
    private List<Path> objectFiles() {
        List<Path> out = new ArrayList<>();
        for (String prefix : List.of("images", "raw")) {
            Path dir = localRoot.resolve(prefix);
            if (!Files.isDirectory(dir)) {
                continue;
            }
            try (Stream<Path> walk = Files.walk(dir)) {
                walk.filter(Files::isRegularFile)
                        .sorted(Comparator.comparing(path -> keyOf(path)))
                        .forEach(out::add);
            } catch (IOException e) {
                throw new UncheckedIOException("扫描本地存储目录失败: " + dir, e);
            }
        }
        return out;
    }

    private long remoteSize(S3Client client, String bucket, String key) {
        try {
            return client.headObject(HeadObjectRequest.builder()
                            .bucket(bucket)
                            .key(key)
                            .build())
                    .contentLength();
        } catch (NoSuchKeyException e) {
            return -1L;
        } catch (S3Exception e) {
            if (e.statusCode() == 404) {
                return -1L;
            }
            throw e;
        }
    }

    private static String rootMessage(Throwable error) {
        Throwable cur = error;
        while (cur.getCause() != null && cur.getCause() != cur) {
            cur = cur.getCause();
        }
        String message = cur.getMessage();
        return message == null || message.isBlank() ? cur.getClass().getSimpleName() : message;
    }

    private String keyOf(Path file) {
        return localRoot.relativize(file).toString().replace('\\', '/');
    }

    private static long sizeOf(Path file) {
        try {
            return Files.size(file);
        } catch (IOException e) {
            return 0L;
        }
    }

    private static String contentType(String key) {
        String lower = key.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".png")) {
            return "image/png";
        }
        if (lower.endsWith(".webp")) {
            return "image/webp";
        }
        if (lower.endsWith(".gif")) {
            return "image/gif";
        }
        if (lower.endsWith(".avif")) {
            return "image/avif";
        }
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) {
            return "image/jpeg";
        }
        if (lower.endsWith(".json")) {
            return "application/json";
        }
        return "application/octet-stream";
    }

    /**
     * S3 连通性探测结果。
     *
     * @param reachable 是否可达
     * @param objects   桶内对象数（最多统计 10 万）
     * @param message   说明或错误原因
     */
    public record ProbeResult(boolean reachable, long objects, String message) {
    }
}
