package com.cycads.app.wallora.content.query;

/**
 * 列表投影：只取列表页需要的字段，避免把实体整行加载进内存（方案 7.6）。
 */
public interface ImageCard {

    Long getId();

    String getTitle();

    String getAuthor();

    Integer getWidth();

    Integer getHeight();

    String getDominantColor();

    String getOriginalKey();

    Long getCategoryId();
}
