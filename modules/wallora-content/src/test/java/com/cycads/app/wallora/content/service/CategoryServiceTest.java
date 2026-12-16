package com.cycads.app.wallora.content.service;

import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.content.domain.Category;
import com.cycads.app.wallora.content.query.CategoryRepository;
import com.cycads.app.wallora.content.query.CategorySummary;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CategoryServiceTest {

    private CategoryRepository repository;
    private CategoryService service;

    @BeforeEach
    void setUp() {
        repository = mock(CategoryRepository.class);
        service = new CategoryService(repository);
    }

    private static CategorySummary summary(long id, String name, String slug, Long parentId, long count) {
        CategorySummary s = mock(CategorySummary.class);
        when(s.getId()).thenReturn(id);
        when(s.getName()).thenReturn(name);
        when(s.getSlug()).thenReturn(slug);
        when(s.getParentId()).thenReturn(parentId);
        when(s.getImageCount()).thenReturn(count);
        return s;
    }

    private static Category storedCategory(long id, String name, String slug, Long parentId) {
        Category c = Category.create(name, slug, 0, parentId, null);
        ReflectionTestUtils.setField(c, "id", id);
        return c;
    }

    @Test
    void treeAggregatesChildrenIntoParentAndKeepsOrder() {
        CategorySummary rootRow = summary(1L, "插画与动漫", "illustration-anime", null, 2);
        CategorySummary childRow = summary(2L, "动漫", "anime", 1L, 5);
        CategorySummary otherRootRow = summary(3L, "三维与概念", "3d-concept", null, 0);
        when(repository.findActiveWithCounts()).thenReturn(List.of(rootRow, childRow, otherRootRow));

        List<CategoryService.CategoryNode> tree = service.tree();

        assertThat(tree).hasSize(2);
        assertThat(tree.get(0).slug()).isEqualTo("illustration-anime");
        assertThat(tree.get(0).imageCount()).isEqualTo(7);
        assertThat(tree.get(0).children()).singleElement()
                .satisfies(child -> {
                    assertThat(child.slug()).isEqualTo("anime");
                    assertThat(child.parentId()).isEqualTo(1L);
                    assertThat(child.imageCount()).isEqualTo(5);
                });
        assertThat(tree.get(1).children()).isEmpty();
    }

    @Test
    void createChildCategoryWithParentAndKeyword() {
        when(repository.findBySlug("anime")).thenReturn(Optional.empty());
        when(repository.findById(1L)).thenReturn(Optional.of(storedCategory(1L, "插画与动漫", "illustration-anime", null)));
        when(repository.save(any(Category.class))).thenAnswer(inv -> {
            Category saved = inv.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", 9L);
            return saved;
        });

        CategoryService.AdminCategoryView view = service.create(
                new CategoryService.CategoryCommand("动漫", "Anime", 1, 1L, " anime wallpaper "));

        assertThat(view.id()).isEqualTo(9L);
        assertThat(view.slug()).isEqualTo("anime");
        assertThat(view.parentId()).isEqualTo(1L);
        assertThat(view.searchKeyword()).isEqualTo("anime wallpaper");
        assertThat(view.status()).isEqualTo("active");
    }

    @Test
    void rejectsThreeLevels() {
        Category parent = storedCategory(2L, "动漫", "anime", 1L);
        when(repository.findBySlug("sub")).thenReturn(Optional.empty());
        when(repository.findById(2L)).thenReturn(Optional.of(parent));

        assertThatThrownBy(() -> service.create(
                new CategoryService.CategoryCommand("三级", "sub", 0, 2L, null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("仅支持两级分类");
    }

    @Test
    void rejectsDuplicateSlug() {
        Category existing = storedCategory(2L, "动漫", "anime", 1L);
        when(repository.findBySlug("anime")).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> service.create(
                new CategoryService.CategoryCommand("动漫2", "anime", 0, null, null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("slug 已存在");
    }

    @Test
    void rejectsMovingParentWithChildrenUnderAnotherParent() {
        Category self = storedCategory(1L, "插画与动漫", "illustration-anime", null);
        when(repository.findById(1L)).thenReturn(Optional.of(self));
        when(repository.findBySlug("illustration-anime")).thenReturn(Optional.of(self));
        when(repository.findById(2L)).thenReturn(Optional.of(storedCategory(2L, "三维与概念", "3d-concept", null)));
        when(repository.existsByParentId(1L)).thenReturn(true);

        assertThatThrownBy(() -> service.update(1L,
                new CategoryService.CategoryCommand("插画与动漫", "illustration-anime", 0, 2L, null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("仅支持两级分类");
    }
}
