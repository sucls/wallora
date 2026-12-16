package com.cycads.app.wallora.content.service;

import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.content.domain.Category;
import com.cycads.app.wallora.content.domain.Image;
import com.cycads.app.wallora.content.domain.ImageStatus;
import com.cycads.app.wallora.content.domain.ImageVisibility;
import com.cycads.app.wallora.content.query.CategoryRepository;
import com.cycads.app.wallora.content.query.ImageCard;
import com.cycads.app.wallora.content.query.ImageRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ImageQueryServiceTest {

    private ImageRepository repository;
    private CategoryRepository categoryRepository;
    private TagService tagService;
    private ImageQueryService service;

    @BeforeEach
    void setUp() {
        repository = Mockito.mock(ImageRepository.class);
        categoryRepository = Mockito.mock(CategoryRepository.class);
        tagService = Mockito.mock(TagService.class);
        service = new ImageQueryService(repository, categoryRepository, tagService);
    }

    private static ImageCard card(long id) {
        ImageCard c = Mockito.mock(ImageCard.class);
        when(c.getId()).thenReturn(id);
        return c;
    }

    @Test
    void firstPageUsesMaxIdAndReturnsNextCursor() {
        List<ImageCard> rows = new ArrayList<>(List.of(card(100), card(99), card(98)));
        when(repository.findPageByKeyset(isNull(), isNull(), isNull(), eq(Long.MAX_VALUE), eq(3)))
                .thenReturn(rows);

        ImagePage page = service.page(null, null, null, 2);

        assertThat(page.items()).hasSize(2);
        assertThat(page.hasMore()).isTrue();
        assertThat(page.nextCursor()).isEqualTo("99");
    }

    @Test
    void lastPageHasNoCursor() {
        // 先建好桩对象再 when(...)：在 thenReturn 里嵌套创建 mock 会触发 UnfinishedStubbing
        ImageCard c49 = card(49);
        ImageCard c48 = card(48);
        when(repository.findPageByKeyset(isNull(), isNull(), isNull(), eq(50L), anyInt()))
                .thenReturn(List.of(c49, c48));

        ImagePage page = service.page(null, null, "50", 5);

        assertThat(page.hasMore()).isFalse();
        assertThat(page.nextCursor()).isNull();
        assertThat(page.items()).hasSize(2);
    }

    @Test
    void categorySlugAndKeywordAreResolvedAndPassedToRepository() {
        Category category = Mockito.mock(Category.class);
        when(category.getStatus()).thenReturn("active");
        when(category.getId()).thenReturn(3L);
        when(categoryRepository.findBySlug("anime")).thenReturn(Optional.of(category));
        when(repository.findPageByKeyset(eq(3L), eq("星海"), isNull(), anyLong(), anyInt()))
                .thenReturn(List.of());

        service.page("anime", "  星海 ", null, 10);

        verify(repository).findPageByKeyset(eq(3L), eq("星海"), isNull(), anyLong(), anyInt());
    }

    @Test
    void tagFilterIsTrimmedAndPassedToRepository() {
        when(repository.findPageByKeyset(isNull(), isNull(), eq("极简"), anyLong(), anyInt()))
                .thenReturn(List.of());

        service.page(null, null, "  极简 ", null, 10);

        verify(repository).findPageByKeyset(isNull(), isNull(), eq("极简"), anyLong(), anyInt());
    }

    @Test
    void unknownCategoryIsBadRequest() {
        when(categoryRepository.findBySlug("nope")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.page("nope", null, null, 10))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("分类不存在");
    }

    @Test
    void sizeIsClampedToMax() {
        when(repository.findPageByKeyset(isNull(), isNull(), isNull(), anyLong(), anyInt()))
                .thenReturn(List.of());
        service.page(null, null, null, 500);
        ArgumentCaptor<Integer> size = ArgumentCaptor.forClass(Integer.class);
        verify(repository).findPageByKeyset(isNull(), isNull(), isNull(), anyLong(), size.capture());
        assertThat(size.getValue()).isEqualTo(61); // 上限 60 + 多取 1 条判断下一页
    }

    @Test
    void nonPositiveSizeFallsBackToDefault() {
        when(repository.findPageByKeyset(isNull(), isNull(), isNull(), anyLong(), anyInt()))
                .thenReturn(List.of());
        service.page(null, null, null, 0);
        ArgumentCaptor<Integer> size = ArgumentCaptor.forClass(Integer.class);
        verify(repository).findPageByKeyset(isNull(), isNull(), isNull(), anyLong(), size.capture());
        assertThat(size.getValue()).isEqualTo(21);
    }

    @Test
    void invalidCursorIsBadRequest() {
        assertThatThrownBy(() -> service.page(null, null, "abc", 10))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.page(null, null, "-1", 10))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void detailIncludesTags() {
        Image image = Mockito.mock(Image.class);
        when(image.getStatus()).thenReturn(ImageStatus.PUBLISHED);
        when(image.getVisibility()).thenReturn(ImageVisibility.PUBLIC);
        when(image.isDistributable()).thenReturn(true);
        when(image.getRightsFlags()).thenReturn(Map.of("canRedistribute", true, "canCommercial", true));
        when(image.getId()).thenReturn(11L);
        when(image.getTitle()).thenReturn("极简午后");
        when(image.getWidth()).thenReturn(1080);
        when(image.getHeight()).thenReturn(1620);
        when(image.getRatio()).thenReturn(new BigDecimal("1.5000"));
        when(repository.findById(11L)).thenReturn(Optional.of(image));
        when(tagService.tagsOfImage(11L)).thenReturn(List.of(new ImageTagInfo(7L, "极简", "style")));

        ImageDetail detail = service.detail(11L);

        assertThat(detail.title()).isEqualTo("极简午后");
        assertThat(detail.tags()).containsExactly(new ImageTagInfo(7L, "极简", "style"));
    }
}
