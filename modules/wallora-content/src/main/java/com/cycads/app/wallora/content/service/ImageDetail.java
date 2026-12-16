package com.cycads.app.wallora.content.service;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * 公开图片详情（不含存储 URL；URL 由接入层经 StorageService 现算）。
 */
public record ImageDetail(
        Long id,
        String title,
        String author,
        String authorUrl,
        Long categoryId,
        String categoryName,
        String categorySlug,
        int width,
        int height,
        double ratio,
        String dominantColor,
        String license,
        String licenseUrl,
        String source,
        String sourcePage,
        OffsetDateTime createdAt,
        String originalKey,
        boolean attributionRequired,
        List<ImageTagInfo> tags
) {
}
