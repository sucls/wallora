package com.cycads.app.wallora.storage.config;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;

/**
 * 存储运行时配置（单行表 id=1）。
 *
 * <p>字段为空表示不覆盖：运行时回落到 application.yml / 环境变量。管理端保存后写覆盖值，
 * 由 {@code StorageRuntime} 合并出当前生效配置并通知 S3 客户端重建；{@code s3_secret_key}
 * 只在库内保存、接口不回显。
 */
@Entity
@Table(name = "storage_settings")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class StorageSettings {

    public static final int SINGLETON_ID = 1;

    /** 单例行固定主键 1。 */
    @Id
    private Integer id;

    /** 当前生效提供方：local / s3；为空表示跟随环境变量。 */
    @Column(length = 16)
    private String provider;

    @Column(name = "s3_endpoint", length = 512)
    private String s3Endpoint;

    @Column(name = "s3_region", length = 64)
    private String s3Region;

    @Column(name = "s3_bucket", length = 128)
    private String s3Bucket;

    @Column(name = "s3_access_key", length = 128)
    private String s3AccessKey;

    @Column(name = "s3_secret_key", length = 512)
    private String s3SecretKey;

    @Column(name = "s3_path_style")
    private Boolean s3PathStyle;

    @Column(name = "updated_at")
    private OffsetDateTime updatedAt;

    public static StorageSettings singleton() {
        StorageSettings settings = new StorageSettings();
        settings.id = SINGLETON_ID;
        return settings;
    }

    /** 更新 S3 配置覆盖项；{@code secretKey} 为空表示保持已保存/已有的值不变。 */
    public void updateS3(String endpoint, String region, String bucket, String accessKey,
                         String secretKey, Boolean pathStyle) {
        this.s3Endpoint = normalize(endpoint);
        this.s3Region = normalize(region);
        this.s3Bucket = normalize(bucket);
        this.s3AccessKey = normalize(accessKey);
        if (secretKey != null && !secretKey.isBlank()) {
            this.s3SecretKey = secretKey.trim();
        }
        this.s3PathStyle = pathStyle;
        this.updatedAt = OffsetDateTime.now();
    }

    public void updateProvider(String provider) {
        this.provider = normalize(provider);
        this.updatedAt = OffsetDateTime.now();
    }

    private static String normalize(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
