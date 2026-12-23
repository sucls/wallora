package com.cycads.app.wallora.pipeline.service;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** 用户上传共享策略（wallora.ugc.*）。 */
@ConfigurationProperties(prefix = "wallora.ugc")
public record UgcProperties(
        /** 每用户每日投稿上限，默认 5 张。 */
        int dailyQuota,
        /** 单张最大字节数，默认 20MB。 */
        long maxBytes,
        /** 最短边下限，默认 600px。 */
        int minLongSide
) {
    public UgcProperties {
        if (dailyQuota <= 0) dailyQuota = 5;
        if (maxBytes <= 0) maxBytes = 20 * 1024 * 1024L;
        if (minLongSide <= 0) minLongSide = 600;
    }
}
