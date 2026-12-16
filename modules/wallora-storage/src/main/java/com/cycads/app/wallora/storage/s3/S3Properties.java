package com.cycads.app.wallora.storage.s3;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * S3 兼容对象存储配置（Cloudflare R2 / MinIO / 阿里云 OSS S3 兼容端点等）。
 *
 * <p>{@code endpoint} 为空时使用 AWS 官方端点；R2 / MinIO 需显式填写。
 * {@code path-style} 默认 true，兼容 R2 与自建 MinIO；若厂商要求虚拟主机风格可设为 false。
 * 密钥只从环境变量注入，不写进配置文件，也不在管理端接口回显。
 *
 * @param endpoint  服务端点，如 {@code https://<account>.r2.cloudflarestorage.com}
 * @param region    区域；R2 使用 {@code auto}
 * @param bucket    存储桶名称
 * @param accessKey Access Key ID
 * @param secretKey Secret Access Key
 * @param pathStyle 是否使用 path-style 寻址
 */
@ConfigurationProperties(prefix = "wallora.storage.s3")
public record S3Properties(
        String endpoint,
        String region,
        String bucket,
        String accessKey,
        String secretKey,
        Boolean pathStyle
) {
    public S3Properties {
        region = (region == null || region.isBlank()) ? "auto" : region.trim();
        pathStyle = pathStyle == null || pathStyle;
    }

    /** 是否已具备上传/签名所需的最小配置（endpoint 可空，其他必填）。 */
    public boolean configured() {
        return bucket != null && !bucket.isBlank()
                && accessKey != null && !accessKey.isBlank()
                && secretKey != null && !secretKey.isBlank();
    }

    /** 展示用终结点：未配置时返回空串。 */
    public String endpointOrEmpty() {
        return endpoint == null ? "" : endpoint.trim();
    }
}
