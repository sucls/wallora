package com.cycads.app.wallora.content.service;

import com.cycads.app.wallora.content.query.FavoriteCard;
import com.cycads.app.wallora.content.query.ImageCard;

/**
 * 列表项（内容域服务层 DTO）：屏蔽仓储投影，接入层只依赖服务层类型。
 */
public record ImageSummary(
        Long id,
        String title,
        String author,
        Integer width,
        Integer height,
        String dominantColor,
        String originalKey,
        Long categoryId
) {
    public static ImageSummary from(ImageCard card) {
        return new ImageSummary(card.getId(), card.getTitle(), card.getAuthor(),
                card.getWidth(), card.getHeight(), card.getDominantColor(),
                card.getOriginalKey(), card.getCategoryId());
    }

    public static ImageSummary from(FavoriteCard card) {
        return new ImageSummary(card.getId(), card.getTitle(), card.getAuthor(),
                card.getWidth(), card.getHeight(), card.getDominantColor(),
                card.getOriginalKey(), card.getCategoryId());
    }
}
