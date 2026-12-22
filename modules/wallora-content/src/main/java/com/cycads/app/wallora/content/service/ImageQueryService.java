package com.cycads.app.wallora.content.service;

import com.cycads.app.wallora.content.error.ContentException;
import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.common.error.ErrorCode;
import com.cycads.app.wallora.content.domain.Category;
import com.cycads.app.wallora.content.domain.Image;
import com.cycads.app.wallora.content.domain.ImageStatus;
import com.cycads.app.wallora.content.domain.ImageVisibility;
import com.cycads.app.wallora.content.query.CategoryRepository;
import com.cycads.app.wallora.content.query.ImageCard;
import com.cycads.app.wallora.content.query.ImageRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 内容查询服务：对外唯一入口，屏蔽 keyset 分页细节与仓储。
 *
 * <p>控制器与其它模块只允许依赖本服务，不得直接注入 {@code ImageRepository}。
 * 这样「页大小上限、游标格式、过滤规则」改动时不需要动调用方。
 *
 * <p>公开查询一律只返回 {@code status='published'} 且 {@code visibility='public'} 的内容。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ImageQueryService {

    private static final int MIN_SIZE = 1;
    private static final int MAX_SIZE = 60;
    private static final int DEFAULT_SIZE = 20;

    private final ImageRepository repository;
    private final CategoryRepository categoryRepository;
    private final TagService tagService;

    public ImagePage page(String categorySlug, String keyword, String cursor, int size) {
        return page(categorySlug, keyword, null, cursor, size);
    }

    /**
     * 上架列表（keyset 分页）。
     *
     * @param categorySlug 可空：分类 slug，空表示不限分类；父级类目会包含子分类图片；未知分类返回 400
     * @param keyword      可空：标题或作者模糊搜索
     * @param tag          可空：标签名称精确筛选
     * @param cursor       空表示首页；否则为上一页返回的 nextCursor
     * @param size         页大小，超出范围会被钳制到 [1, 60]，非正数取默认 20
     */
    @Transactional(readOnly = true)
    public ImagePage page(String categorySlug, String keyword, String tag, String cursor, int size) {
        int effectiveSize = size <= 0 ? DEFAULT_SIZE : Math.min(Math.max(size, MIN_SIZE), MAX_SIZE);
        long lastId = parseCursor(cursor);
        Long categoryId = resolveCategoryId(categorySlug);
        String kw = keyword == null || keyword.isBlank() ? null : keyword.trim();
        String tagName = tag == null || tag.isBlank() ? null : tag.trim();

        // 多取一条判断是否还有下一页，避免额外 count 查询
        List<ImageCard> rows = repository.findPageByKeyset(categoryId, kw, tagName, lastId, effectiveSize + 1);
        boolean hasMore = rows.size() > effectiveSize;
        List<ImageCard> pageRows = hasMore ? rows.subList(0, effectiveSize) : rows;
        List<ImageSummary> items = pageRows.stream().map(ImageSummary::from).toList();

        String next = null;
        if (hasMore && !items.isEmpty()) {
            next = String.valueOf(items.get(items.size() - 1).id());
        }
        if (log.isTraceEnabled()) {
            log.trace("公开图片分页查询: categorySlug={} hasKeyword={} tag={} size={} 返回={} hasMore={}",
                    categorySlug, kw != null, tagName, effectiveSize, items.size(), hasMore);
        }
        return new ImagePage(items, next, hasMore);
    }

    /**
     * 公开图片详情；非上架 / 非公开一律按「内容未上架」处理，不暴露存在性。
     * 权利位由管理端上架/公开时人工确认（不再在此过滤，避免列表可见而详情 404）。
     */
    @Transactional(readOnly = true)
    public ImageDetail detail(Long id) {
        log.trace("公开图片详情查询: imageId={}", id);
        Image image = repository.findById(id)
                .filter(i -> i.getStatus() == ImageStatus.PUBLISHED
                        && i.getVisibility() == ImageVisibility.PUBLIC)
                .orElseThrow(() -> ContentException.notPublished());
        Category category = image.getCategoryId() == null
                ? null
                : categoryRepository.findById(image.getCategoryId()).orElse(null);
        boolean attributionRequired = image.getRightsFlags() != null
                && Boolean.TRUE.equals(image.getRightsFlags().get("attributionRequired"));
        return new ImageDetail(
                image.getId(),
                image.getTitle(),
                image.getAuthor(),
                image.getAuthorUrl(),
                image.getCategoryId(),
                category == null ? null : category.getName(),
                category == null ? null : category.getSlug(),
                image.getWidth(),
                image.getHeight(),
                image.getRatio().doubleValue(),
                image.getDominantColor(),
                image.getLicense(),
                image.getLicenseUrl(),
                image.getSource(),
                image.getSourcePage(),
                image.getCreatedAt(),
                image.getOriginalKey(),
                attributionRequired,
                tagService.tagsOfImage(image.getId()));
    }

    private Long resolveCategoryId(String categorySlug) {
        if (categorySlug == null || categorySlug.isBlank()) {
            return null;
        }
        String slug = categorySlug.trim();
        return categoryRepository.findBySlug(slug)
                .filter(c -> "active".equals(c.getStatus()))
                .map(Category::getId)
                .orElseThrow(() -> ContentException.badRequest("分类不存在: " + slug));
    }

    /** 游标即上一页最后一条 id；非法值一律视为参数错误。 */
    private long parseCursor(String cursor) {
        if (cursor == null || cursor.isBlank()) {
            return Long.MAX_VALUE;
        }
        try {
            long v = Long.parseLong(cursor.trim());
            if (v <= 0) {
                throw ContentException.badRequest("游标必须为正整数");
            }
            return v;
        } catch (NumberFormatException e) {
            throw ContentException.badRequest("游标格式非法");
        }
    }
}
