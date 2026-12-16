package com.cycads.app.wallora.content.service;

/**
 * 标题建议上下文：把分类、当前图片与当前标题交给提供方，便于以后接入第三方 API 或按图调用 AI。
 *
 * @param imageId       图片 ID（可选，管理端从图片详情发起命名时传入）
 * @param imageKey      图片对象 key（可选，AI/第三方按图取名时据此定位原图）
 * @param categoryId    二级分类 ID（可选）
 * @param categorySlug  分类 slug（可选）
 * @param categoryName  分类中文名（可选）
 * @param excludeTitle  当前标题（可选，建议结果会尽量避开）
 */
public record TitleSuggestionContext(
        Long imageId,
        String imageKey,
        Long categoryId,
        String categorySlug,
        String categoryName,
        String excludeTitle) {
}
