package com.cycads.app.wallora.content.service;

import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.content.domain.Favorite;
import com.cycads.app.wallora.content.query.FavoriteCard;
import com.cycads.app.wallora.content.query.FavoriteRepository;
import com.cycads.app.wallora.content.query.ImageRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class FavoriteServiceTest {

    private FavoriteRepository favoriteRepository;
    private ImageRepository imageRepository;
    private FavoriteService service;

    @BeforeEach
    void setUp() {
        favoriteRepository = Mockito.mock(FavoriteRepository.class);
        imageRepository = Mockito.mock(ImageRepository.class);
        service = new FavoriteService(favoriteRepository, imageRepository);
    }

    @Test
    void addRejectsUnknownImage() {
        when(imageRepository.findById(404L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.add(1L, 404L))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("内容未上架");
        verify(favoriteRepository, never()).save(any());
    }

    @Test
    void addIsIdempotent() {
        // 需要已上架且可分发的实体，这里只验证幂等分支：存在记录时直接返回，不触碰图片校验
        when(imageRepository.findById(1L)).thenReturn(Optional.empty());
        when(favoriteRepository.existsByUserIdAndImageId(7L, 1L)).thenReturn(true);

        // 图片不存在会被 requirePublishedPublic 拦截，因此改用 mock 的 Image 验证
        com.cycads.app.wallora.content.domain.Image image = Mockito.mock(
                com.cycads.app.wallora.content.domain.Image.class);
        when(image.getStatus()).thenReturn(com.cycads.app.wallora.content.domain.ImageStatus.PUBLISHED);
        when(image.getVisibility()).thenReturn(com.cycads.app.wallora.content.domain.ImageVisibility.PUBLIC);
        when(image.isDistributable()).thenReturn(true);
        when(imageRepository.findById(1L)).thenReturn(Optional.of(image));

        service.add(7L, 1L);

        verify(favoriteRepository, never()).save(any());
    }

    @Test
    void addSavesFavoriteWhenPublished() {
        com.cycads.app.wallora.content.domain.Image image = Mockito.mock(
                com.cycads.app.wallora.content.domain.Image.class);
        when(image.getStatus()).thenReturn(com.cycads.app.wallora.content.domain.ImageStatus.PUBLISHED);
        when(image.getVisibility()).thenReturn(com.cycads.app.wallora.content.domain.ImageVisibility.PUBLIC);
        when(image.isDistributable()).thenReturn(true);
        when(imageRepository.findById(2L)).thenReturn(Optional.of(image));
        when(favoriteRepository.existsByUserIdAndImageId(7L, 2L)).thenReturn(false);

        service.add(7L, 2L);

        verify(favoriteRepository).save(any(Favorite.class));
    }

    @Test
    void removeDelegatesToRepository() {
        service.remove(7L, 2L);
        verify(favoriteRepository).deleteByUserIdAndImageId(7L, 2L);
    }

    @Test
    void pageUsesFavoriteIdAsCursor() {
        FavoriteCard first = Mockito.mock(FavoriteCard.class);
        when(first.getFavoriteId()).thenReturn(90L);
        when(favoriteRepository.findPageByUser(eq(7L), eq(Long.MAX_VALUE), eq(3)))
                .thenReturn(List.of(first));
        FavoriteCard second = Mockito.mock(FavoriteCard.class);
        when(second.getFavoriteId()).thenReturn(80L);
        when(favoriteRepository.findPageByUser(eq(7L), eq(90L), eq(2)))
                .thenReturn(List.of(first, second));

        FavoritePage page = service.page(7L, "90", 1);

        assertThat(page.items()).hasSize(1);
        assertThat(page.hasMore()).isTrue();
        assertThat(page.nextCursor()).isEqualTo("90");
    }
}
