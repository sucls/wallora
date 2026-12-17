package com.cycads.app.wallora.pipeline.service;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 入库校验组件的默认值（方案 3.3 第 9–10 条）。三层兜底：库内 ingest_check_configs 配置 >
 * 此 properties（yml 可覆盖 wallora.ingest.*）> 代码内联缺省值。
 *
 * @param minLongSide   最小长边像素；做 1080p 派生至少要 1200
 * @param minAspectRatio 高宽比下限（h/w）；低于此值视为横图，裁成手机竖版损失过大
 * @param minFileBytes  文件字节下限；0 表示不限制
 * @param maxFileBytes  文件字节上限；防止超大原图撑爆存储
 */
@ConfigurationProperties(prefix = "wallora.ingest")
public record IngestProperties(
        int minLongSide,
        double minAspectRatio,
        long minFileBytes,
        long maxFileBytes
) {
    public IngestProperties {
        minLongSide = minLongSide <= 0 ? 1200 : minLongSide;
        minAspectRatio = minAspectRatio <= 0 ? 0.85 : minAspectRatio;
        minFileBytes = minFileBytes < 0 ? 0 : minFileBytes;
        maxFileBytes = maxFileBytes <= 0 ? 20971520 : maxFileBytes;
    }
}
