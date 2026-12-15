package com.cycads.app.wallora.pipeline.service;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 入库门槛（方案 3.3 第 9–10 条）。改规则改配置，不发版。
 *
 * @param minLongSide     长边像素下限；做 1080p 派生至少要 1200
 * @param minAspectRatio  高宽比下限（h/w）；低于此值视为横图，裁成手机竖版损失过大
 */
@ConfigurationProperties(prefix = "wallora.ingest")
public record IngestProperties(
        int minLongSide,
        double minAspectRatio
) {
    public IngestProperties {
        minLongSide = minLongSide <= 0 ? 1200 : minLongSide;
        minAspectRatio = minAspectRatio <= 0 ? 0.85 : minAspectRatio;
    }
}
