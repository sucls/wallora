package com.cycads.app.wallora.storage;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 存储配置。切换 OSS 时新增 oss 段，不改代码结构。
 *
 * @param provider          local | oss
 * @param localRoot         本地存储根目录；首版用相对路径，指向项目 data/
 * @param signSecret        HMAC 密钥；生产必须由环境变量注入
 * @param defaultTtlSeconds 签名地址默认有效期
 */
@ConfigurationProperties(prefix = "wallora.storage")
public record StorageProperties(
        String provider,
        String localRoot,
        String signSecret,
        long defaultTtlSeconds
) {
    public StorageProperties {
        provider = (provider == null || provider.isBlank()) ? "local" : provider;
        defaultTtlSeconds = defaultTtlSeconds <= 0 ? 900 : defaultTtlSeconds;
    }
}
