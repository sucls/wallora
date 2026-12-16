package com.cycads.app.wallora.content.query;

/**
 * 收藏列表投影：favoriteId 作为游标，图片字段与 {@link ImageCard} 对齐。
 */
public interface FavoriteCard {

    Long getFavoriteId();

    Long getId();

    String getTitle();

    String getAuthor();

    Integer getWidth();

    Integer getHeight();

    String getDominantColor();

    String getOriginalKey();

    Long getCategoryId();
}
