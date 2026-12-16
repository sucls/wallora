package com.cycads.app.wallora.content.query;

/**
 * 分类列表投影：带该分类下「已上架且公开」的图片数（仅统计直接挂在自身下的图片）。
 */
public interface CategorySummary {

    Long getId();

    String getName();

    String getSlug();

    Long getParentId();

    Long getImageCount();
}
