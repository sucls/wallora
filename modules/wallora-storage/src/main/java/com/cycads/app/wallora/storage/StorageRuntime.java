package com.cycads.app.wallora.storage;

import com.cycads.app.wallora.storage.error.StorageException;
import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.common.error.ErrorCode;
import com.cycads.app.wallora.storage.config.StorageSettings;
import com.cycads.app.wallora.storage.config.StorageSettingsRepository;
import com.cycads.app.wallora.storage.s3.S3Properties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 存储运行时配置：合并数据库 {@code storage_settings}（管理端在线维护）与环境变量默认值，
 * 输出当前生效的提供方与 S3 配置，供本地/S3 实现与管理端运维共用。
 *
 * <p>任何保存/切换后版本号递增，{@code S3StorageService} 按版本号重建客户端；无需重启即可切换生效。
 */
@Slf4j
@Service
public class StorageRuntime {

    public static final String PROVIDER_LOCAL = "local";
    public static final String PROVIDER_S3 = "s3";

    /** 生效的 S3 参数。 */
    public record S3Config(String endpoint, String region, String bucket, String accessKey,
                           String secretKey, boolean pathStyle) {
        public boolean configured() {
            return bucket != null && !bucket.isBlank()
                    && accessKey != null && !accessKey.isBlank()
                    && secretKey != null && !secretKey.isBlank();
        }

        public String endpointOrEmpty() {
            return endpoint == null ? "" : endpoint.trim();
        }
    }

    /** 管理端保存 S3 配置的入参；accessKey/secretKey 为空表示保持原值。 */
    public record S3ConfigUpdate(String endpoint, String region, String bucket,
                                 String accessKey, String secretKey, Boolean pathStyle) {
    }

    /** 生效配置快照（带版本号，变化即触发 S3 客户端重建）。 */
    public record Effective(long version, String provider, S3Config s3) {
    }

    private final StorageProperties baseProperties;
    private final S3Properties envS3Properties;
    private final StorageSettingsRepository settingsRepository;
    private final AtomicLong versionGen = new AtomicLong();
    private volatile Effective cached;

    public StorageRuntime(StorageProperties baseProperties, S3Properties envS3Properties,
                          StorageSettingsRepository settingsRepository) {
        this.baseProperties = baseProperties;
        this.envS3Properties = envS3Properties;
        this.settingsRepository = settingsRepository;
    }

    /** 当前生效配置（首次访问或配置失效后从数据库重建）。 */
    public Effective current() {
        Effective snapshot = cached;
        if (snapshot == null) {
            synchronized (this) {
                snapshot = cached;
                if (snapshot == null) {
                    snapshot = load();
                    cached = snapshot;
                }
            }
        }
        return snapshot;
    }

    public String effectiveProvider() {
        return current().provider();
    }

    public S3Config s3Config() {
        return current().s3();
    }

    /** 转为 AWS SDK 构建用的 S3Properties。 */
    public static S3Properties toProperties(S3Config config) {
        return new S3Properties(config.endpoint(), config.region(), config.bucket(),
                config.accessKey(), config.secretKey(), config.pathStyle());
    }

    /** 保存 S3 配置覆盖项（不改变当前 provider）；返回新的生效快照。 */
    public Effective saveS3Config(S3ConfigUpdate update) {
        if (update == null) {
            throw bad("请求体不可为空");
        }
        String endpoint = trimToNull(update.endpoint());
        if (endpoint != null) {
            if (endpoint.length() > 512) {
                throw bad("S3 Endpoint 过长");
            }
            try {
                URI uri = URI.create(endpoint);
                if (uri.getScheme() == null || !(uri.getScheme().startsWith("http"))) {
                    throw bad("S3 Endpoint 需以 http:// 或 https:// 开头");
                }
            } catch (IllegalArgumentException e) {
                throw bad("S3 Endpoint 格式不正确");
            }
        }
        String bucket = trimToNull(update.bucket());
        if (bucket == null) {
            throw bad("Bucket 不可为空");
        }
        if (bucket.length() > 128) {
            throw bad("Bucket 不能超过 128 个字符");
        }
        String accessKey = trimToNull(update.accessKey());
        String secretKey = trimToNull(update.secretKey());
        Effective previous = current();
        if (accessKey == null) {
            accessKey = previous.s3().accessKey();
        }
        if (secretKey == null) {
            secretKey = previous.s3().secretKey();
        }
        if (accessKey == null || accessKey.isBlank()) {
            throw bad("Access Key 不可为空");
        }
        if (secretKey == null || secretKey.isBlank()) {
            throw bad("Secret Key 不可为空（留空表示保持已保存的密钥）");
        }
        StorageSettings settings = loadOrCreate();
        settings.updateS3(endpoint, trimToNull(update.region()), bucket, accessKey, secretKey,
                update.pathStyle() == null ? Boolean.TRUE : update.pathStyle());
        settingsRepository.save(settings);
        Effective saved = refresh();
        log.info("保存 S3 配置: provider={} bucket={} endpoint={} version={}",
                saved.provider(), bucket, endpoint == null ? "" : endpoint, saved.version());
        return saved;
    }

    /** 切换提供方（local / s3）；不在此做连通性探测，由管理端服务在切换前校验。 */
    public Effective switchProvider(String provider) {
        String normalized = provider == null ? "" : provider.trim().toLowerCase(Locale.ROOT);
        if (!PROVIDER_LOCAL.equals(normalized) && !PROVIDER_S3.equals(normalized)) {
            throw bad("存储提供方仅支持 local / s3: " + provider);
        }
        StorageSettings settings = loadOrCreate();
        String previous = current().provider();
        settings.updateProvider(normalized);
        settingsRepository.save(settings);
        Effective switched = refresh();
        log.info("切换存储提供方: {} -> {} version={}", previous, switched.provider(), switched.version());
        return switched;
    }

    /** 使快照失效，下次访问重建（测试或外部修改后可调用）。 */
    public void invalidate() {
        cached = null;
    }

    private synchronized Effective refresh() {
        Effective fresh = load();
        cached = fresh;
        log.debug("存储运行时配置刷新: provider={} s3Configured={} version={}",
                fresh.provider(), fresh.s3().configured(), fresh.version());
        return fresh;
    }

    private Effective load() {
        StorageSettings settings = settingsRepository.findById(StorageSettings.SINGLETON_ID).orElse(null);
        String provider = settings != null && hasText(settings.getProvider())
                ? settings.getProvider().trim().toLowerCase(Locale.ROOT)
                : (hasText(baseProperties.provider()) ? baseProperties.provider().trim().toLowerCase(Locale.ROOT) : PROVIDER_LOCAL);
        if (!PROVIDER_S3.equals(provider)) {
            provider = PROVIDER_LOCAL;
        }
        String endpoint = firstNonBlank(settings == null ? null : settings.getS3Endpoint(), envS3Properties.endpoint());
        String region = firstNonBlank(settings == null ? null : settings.getS3Region(), envS3Properties.region(), "auto");
        String bucket = firstNonBlank(settings == null ? null : settings.getS3Bucket(), envS3Properties.bucket());
        String accessKey = firstNonBlank(settings == null ? null : settings.getS3AccessKey(), envS3Properties.accessKey());
        String secretKey = firstNonBlank(settings == null ? null : settings.getS3SecretKey(), envS3Properties.secretKey());
        boolean pathStyle = settings != null && settings.getS3PathStyle() != null
                ? settings.getS3PathStyle()
                : Boolean.TRUE.equals(envS3Properties.pathStyle());
        long version = versionGen.incrementAndGet();
        return new Effective(version, provider, new S3Config(endpoint, region, bucket, accessKey, secretKey, pathStyle));
    }

    private StorageSettings loadOrCreate() {
        return settingsRepository.findById(StorageSettings.SINGLETON_ID)
                .orElseGet(StorageSettings::singleton);
    }

    private static String firstNonBlank(String first, String fallback) {
        return hasText(first) ? first.trim() : (hasText(fallback) ? fallback.trim() : null);
    }

    private static String firstNonBlank(String first, String fallback, String defaultRegion) {
        String value = firstNonBlank(first, fallback);
        return value == null ? defaultRegion : value;
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static String trimToNull(String value) {
        return hasText(value) ? value.trim() : null;
    }

    private static BusinessException bad(String message) {
        return StorageException.badRequest(message);
    }
}
