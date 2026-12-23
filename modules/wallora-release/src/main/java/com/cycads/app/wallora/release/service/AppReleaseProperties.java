package com.cycads.app.wallora.release.service;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** 应用发布策略配置（wallora.release.*）。 */
@ConfigurationProperties(prefix = "wallora.release")
public record AppReleaseProperties(
        /** 单包最大字节数，默认 512MB。 */
        long maxBytes,
        /** 同渠道保留的历史版本数（按 versionCode 倒序，超出清理最旧的非发布版本），默认 20。 */
        int maxHistory,
        /** 默认渠道。 */
        String channel
) {
    public AppReleaseProperties {
        if (maxBytes <= 0) maxBytes = 536_870_912L;
        if (maxHistory < 1) maxHistory = 20;
        if (channel == null || channel.isBlank()) channel = "default";
    }
}
