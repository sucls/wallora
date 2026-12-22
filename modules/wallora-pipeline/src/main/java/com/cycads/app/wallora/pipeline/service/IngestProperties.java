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
 * @param extractGps    是否把 EXIF/XMP 中的 GPS 坐标写入 image_meta；默认关闭（隐私，ADR-009）
 * @param workerThreads 单批次内并行处理候选条目的线程数；默认 4（钳制 1–16，建议不超过数据库连接池）
 * @param derivativeThreads 后台生成派生图（缩略图 / 模糊占位）的线程数；默认 2（钳制 1–8）
 * @param maxPushingCount 单次推送最大条目数，也用于单批次最多处理的待处理条目数；默认 200
 */
@ConfigurationProperties(prefix = "wallora.ingest")
public record IngestProperties(
        int minLongSide,
        double minAspectRatio,
        long minFileBytes,
        long maxFileBytes,
        Boolean extractGps,
        int workerThreads,
        int derivativeThreads,
        int maxPushingCount
) {
    public IngestProperties {
        minLongSide = minLongSide <= 0 ? 1200 : minLongSide;
        minAspectRatio = minAspectRatio <= 0 ? 0.85 : minAspectRatio;
        minFileBytes = minFileBytes < 0 ? 0 : minFileBytes;
        maxFileBytes = maxFileBytes <= 0 ? 20971520 : maxFileBytes;
        extractGps = Boolean.TRUE.equals(extractGps);
        workerThreads = workerThreads <= 0 ? 4 : Math.min(workerThreads, 16);
        derivativeThreads = derivativeThreads <= 0 ? 2 : Math.min(derivativeThreads, 8);
        maxPushingCount = maxPushingCount <= 0 ? 200 : maxPushingCount;
    }
}
