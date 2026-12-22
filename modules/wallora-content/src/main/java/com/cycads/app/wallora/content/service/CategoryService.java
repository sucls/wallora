package com.cycads.app.wallora.content.service;

import com.cycads.app.wallora.content.error.ContentException;
import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.common.error.ErrorCode;
import com.cycads.app.wallora.content.domain.Category;
import com.cycads.app.wallora.content.query.CategoryRepository;
import com.cycads.app.wallora.content.query.CategorySummary;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * 分类服务：C 端分类树、slug 解析、本地素材归类登记，以及管理端分类维护。
 *
 * <p>两级结构（类目 → 分类）：父级图片数 = 自身图片数 + 直接子分类图片数；
 * 公开接口返回树形结构，叶子节点 children 为空数组。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CategoryService {

    /** 公开分类树节点；父级 imageCount 已聚合子分类。 */
    public record CategoryNode(
            Long id,
            String name,
            String slug,
            long imageCount,
            Long parentId,
            List<CategoryNode> children
    ) {
    }

    /** 管理端完整视图（含停用分类、排序与检索关键词）。 */
    public record AdminCategoryView(
            Long id,
            String name,
            String slug,
            int sort,
            String status,
            Long parentId,
            String searchKeyword,
            long imageCount
    ) {
    }

    /** 管理端新增/更新入参；parentId 为空表示一级类目。 */
    public record CategoryCommand(
            String name,
            String slug,
            Integer sort,
            Long parentId,
            String searchKeyword
    ) {
    }

    private final CategoryRepository categoryRepository;

    @Transactional(readOnly = true)
    public List<CategoryNode> tree() {
        List<CategorySummary> rows = categoryRepository.findActiveWithCounts();
        Map<Long, CategorySummary> byId = new LinkedHashMap<>();
        for (CategorySummary row : rows) {
            byId.put(row.getId(), row);
        }
        List<CategorySummary> roots = new ArrayList<>();
        Map<Long, List<CategorySummary>> childrenByParent = new LinkedHashMap<>();
        for (CategorySummary row : rows) {
            Long parentId = row.getParentId();
            if (parentId != null && byId.containsKey(parentId)) {
                childrenByParent.computeIfAbsent(parentId, k -> new ArrayList<>()).add(row);
            } else {
                roots.add(row);
            }
        }
        List<CategoryNode> out = new ArrayList<>(roots.size());
        for (CategorySummary root : roots) {
            List<CategoryNode> children = childrenByParent.getOrDefault(root.getId(), List.of()).stream()
                    .map(c -> new CategoryNode(c.getId(), c.getName(), c.getSlug(),
                            countOf(c), c.getParentId(), List.of()))
                    .toList();
            long total = countOf(root) + children.stream().mapToLong(CategoryNode::imageCount).sum();
            out.add(new CategoryNode(root.getId(), root.getName(), root.getSlug(), total,
                    root.getParentId(), children));
        }
        log.trace("分类树查询: 行数={} 根节点={} 子节点组={}", rows.size(), roots.size(), childrenByParent.size());
        return out;
    }

    @Transactional(readOnly = true)
    public Optional<Category> findBySlug(String slug) {
        return categoryRepository.findBySlug(slug);
    }

    /** 按 slug 取分类，不存在则创建（幂等）；返回已持久化实体。 */
    @Transactional
    public Category ensure(String slug, String name, int sort) {
        return categoryRepository.findBySlug(slug)
                .orElseGet(() -> categoryRepository.save(Category.create(name, slug, sort)));
    }

    // ── 管理端维护 ─────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<AdminCategoryView> listAdmin() {
        Map<Long, Long> counts = new HashMap<>();
        for (CategorySummary row : categoryRepository.findActiveWithCounts()) {
            counts.put(row.getId(), countOf(row));
        }
        return categoryRepository.findAll(Sort.by(Sort.Order.asc("sort"), Sort.Order.asc("id")))
                .stream()
                .map(c -> toAdminView(c, counts.getOrDefault(c.getId(), 0L)))
                .toList();
    }

    @Transactional
    public AdminCategoryView create(CategoryCommand command) {
        String slug = normalizeSlug(command.slug());
        ensureSlugAvailable(slug, null);
        Long parentId = validateParent(command.parentId(), null);
        Category category;
        try {
            category = Category.create(command.name(), slug,
                    command.sort() == null ? 0 : command.sort(), parentId, command.searchKeyword());
        } catch (IllegalArgumentException | BusinessException e) {
            throw bad(e.getMessage());
        }
        Category saved = categoryRepository.save(category);
        log.info("新增分类: id={} slug={} parentId={}", saved.getId(), saved.getSlug(), saved.getParentId());
        return toAdminView(saved, 0L);
    }

    @Transactional
    public AdminCategoryView update(Long id, CategoryCommand command) {
        Category category = categoryRepository.findById(id)
                .orElseThrow(() -> ContentException.notFound("分类不存在: " + id));
        String slug = normalizeSlug(command.slug());
        ensureSlugAvailable(slug, id);
        Long parentId = validateParent(command.parentId(), id);
        try {
            category.update(command.name(), slug,
                    command.sort() == null ? category.getSort() : command.sort(),
                    parentId, command.searchKeyword());
        } catch (IllegalArgumentException | BusinessException e) {
            throw bad(e.getMessage());
        }
        Category saved = categoryRepository.save(category);
        log.info("修改分类: id={} slug={} parentId={}", saved.getId(), saved.getSlug(), saved.getParentId());
        long ownCount = categoryRepository.findActiveWithCounts().stream()
                .filter(c -> c.getId().equals(id))
                .mapToLong(CategoryService::countOf)
                .findFirst()
                .orElse(0L);
        return toAdminView(saved, ownCount);
    }

    private String normalizeSlug(String raw) {
        return raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
    }

    private void ensureSlugAvailable(String slug, Long selfId) {
        categoryRepository.findBySlug(slug)
                .filter(existing -> !existing.getId().equals(selfId))
                .ifPresent(existing -> {
                    throw bad("分类 slug 已存在: " + slug);
                });
    }

    /** 仅允许两级：上级必须是一级类目；已有子分类的类目不能再挂到上级。 */
    private Long validateParent(Long parentId, Long selfId) {
        if (parentId == null) {
            return null;
        }
        if (selfId != null && selfId.equals(parentId)) {
            throw bad("分类不能把自己设为上级");
        }
        Category parent = categoryRepository.findById(parentId)
                .orElseThrow(() -> bad("上级分类不存在: " + parentId));
        if (!"active".equals(parent.getStatus())) {
            throw bad("上级分类已停用: " + parent.getSlug());
        }
        if (parent.getParentId() != null) {
            throw bad("仅支持两级分类：上级必须是一级类目");
        }
        if (selfId != null && categoryRepository.existsByParentId(selfId)) {
            throw bad("该分类下已有子分类，不能再挂到上级（仅支持两级分类）");
        }
        return parentId;
    }

    private static AdminCategoryView toAdminView(Category c, long imageCount) {
        return new AdminCategoryView(c.getId(), c.getName(), c.getSlug(), c.getSort(),
                c.getStatus(), c.getParentId(), c.getSearchKeyword(), imageCount);
    }

    private static long countOf(CategorySummary c) {
        return c.getImageCount() == null ? 0L : c.getImageCount();
    }

    private static BusinessException bad(String message) {
        return ContentException.badRequest(message);
    }
}
