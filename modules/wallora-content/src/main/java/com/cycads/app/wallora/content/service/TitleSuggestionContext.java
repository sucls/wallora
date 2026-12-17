package com.cycads.app.wallora.content.service;

import java.util.List;

/**
 * 标题建议上下文：把分类（含父级类目）、图片标签与当前标题交给提供方，便于以后接入第三方 API 或按图调用 AI。
 *
 * @param imageId          图片 ID（可选，管理端从图片详情发起命名时传入）
 * @param imageKey         图片对象 key（可选，AI/第三方按图取名时据此定位原图）
 * @param categoryId       二级分类 ID（可选）
 * @param parentCategoryId 所属一级类目 ID（可选，自定义分类也可能直接挂在一级）
 * @param categorySlug     分类 slug（可选）
 * @param categoryName     分类中文名（可选）
 * @param tagIds           图片当前标签 ID 列表（可选，词库提供方用于标签匹配）
 * @param excludeTitle     当前标题（可选，建议结果会尽量避开）
 */
public record TitleSuggestionContext(
        Long imageId,
        String imageKey,
        Long categoryId,
        Long parentCategoryId,
        String categorySlug,
        String categoryName,
        List<Long> tagIds,
        String excludeTitle) {
}
