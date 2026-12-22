package com.cycads.app.wallora.content.domain;

import lombok.Builder;

import java.time.OffsetDateTime;
import java.util.Map;

/**
 * 创建图片记录的入参（内容域自有模型，不依赖 ingest 模块的 NormalizedItem）。
 *
 * <p>由入库管道把 {@code NormalizedItem} 映射成本对象后调用 {@link Image#create}，
 * 这样 content 模块不反向依赖 ingest（依赖方向保持单向）。
 */
@Builder
public record ImageDraft(
        String title,
        String author,
        String authorUrl,
        Long categoryId,
        String mediaType,
        int width,
        int height,
        String dominantColor,
        String license,
        String licenseUrl,
        Map<String, Object> rightsFlags,
        String source,
        String externalId,
        String sourcePage,
        OffsetDateTime fetchedAt,
        Map<String, Object> provenance,
        String originalKey,
        ImageVisibility visibility,
        String originalUrl,
        String contentType,
        Long fileSize,
        String sha256,
        Map<String, Object> imageMeta
) {
}
