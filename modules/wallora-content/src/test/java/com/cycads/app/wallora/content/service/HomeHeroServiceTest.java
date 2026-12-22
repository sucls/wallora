package com.cycads.app.wallora.content.service;

import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.content.domain.HomeHeroSlot;
import com.cycads.app.wallora.content.domain.Image;
import com.cycads.app.wallora.content.domain.ImageStatus;
import com.cycads.app.wallora.content.domain.ImageVisibility;
import com.cycads.app.wallora.content.query.HomeHeroSlotRepository;
import com.cycads.app.wallora.content.query.ImageCard;
import com.cycads.app.wallora.content.query.ImageRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class HomeHeroServiceTest {

    private HomeHeroSlotRepository slotRepository;
    private ImageRepository imageRepository;
    private HomeHeroService service;

    @BeforeEach
    void setUp() {
        slotRepository = mock(HomeHeroSlotRepository.class);
        imageRepository = mock(ImageRepository.class);
        service = new HomeHeroService(slotRepository, imageRepository);
    }

    private static ImageCard card(long id) {
        ImageCard card = mock(ImageCard.class);
        when(card.getId()).thenReturn(id);
        when(card.getTitle()).thenReturn("图 " + id);
        when(card.getAuthor()).thenReturn("作者");
        when(card.getWidth()).thenReturn(1200);
        when(card.getHeight()).thenReturn(1800);
        when(card.getDominantColor()).thenReturn("#112233");
        when(card.getOriginalKey()).thenReturn("images/test/" + id + ".jpg");
        when(card.getCategoryId()).thenReturn(1L);
        return card;
    }

    private static Image image(long id, ImageStatus status, ImageVisibility visibility) {
        Image image = mock(Image.class);
        when(image.getId()).thenReturn(id);
        when(image.getTitle()).thenReturn("图 " + id);
        when(image.getAuthor()).thenReturn("作者");
        when(image.getWidth()).thenReturn(1200);
        when(image.getHeight()).thenReturn(1800);
        when(image.getDominantColor()).thenReturn("#112233");
        when(image.getOriginalKey()).thenReturn("images/test/" + id + ".jpg");
        when(image.getCategoryId()).thenReturn(1L);
        when(image.getStatus()).thenReturn(status);
        when(image.getVisibility()).thenReturn(visibility);
        return image;
    }

    @Test
    void publicHeroFallsBackToLatestWhenNothingConfigured() {
        List<ImageCard> latest = List.of(card(9L), card(8L), card(7L));
        when(slotRepository.findAllByOrderBySortOrderAsc()).thenReturn(List.of());
        when(imageRepository.findPageByKeyset(isNull(), isNull(), isNull(), eq(Long.MAX_VALUE), eq(3)))
                .thenReturn(latest);

        List<HomeHeroService.HomeHeroItem> items = service.publicHero();

        assertThat(items).extracting(HomeHeroService.HomeHeroItem::id).containsExactly(9L, 8L, 7L);
        assertThat(items.get(0).status()).isEqualTo("published");
        assertThat(items.get(0).visibility()).isEqualTo("public");
    }

    @Test
    void publicHeroKeepsConfiguredOrderAndFillsRemainingSlots() {
        List<ImageCard> latest = List.of(card(9L), card(6L), card(8L), card(7L));
        when(slotRepository.findAllByOrderBySortOrderAsc())
                .thenReturn(List.of(HomeHeroSlot.create(5L, 0), HomeHeroSlot.create(6L, 1)));
        Image img5 = image(5L, ImageStatus.PUBLISHED, ImageVisibility.PUBLIC);
        when(imageRepository.findById(5L)).thenReturn(Optional.of(img5));
        Image img6 = image(6L, ImageStatus.PUBLISHED, ImageVisibility.PUBLIC);
        when(imageRepository.findById(6L)).thenReturn(Optional.of(img6));
        when(imageRepository.findPageByKeyset(isNull(), isNull(), isNull(), eq(Long.MAX_VALUE), eq(5)))
                .thenReturn(latest);

        List<HomeHeroService.HomeHeroItem> items = service.publicHero();

        // 配置的 5、6 保持顺序在前，自动补齐时跳过已用图片，再取最新一张 9
        assertThat(items).extracting(HomeHeroService.HomeHeroItem::id).containsExactly(5L, 6L, 9L);
    }

    @Test
    void publicHeroIgnoresConfiguredImageThatIsNoLongerPublic() {
        List<ImageCard> latest = List.of(card(9L), card(8L), card(7L));
        when(slotRepository.findAllByOrderBySortOrderAsc())
                .thenReturn(List.of(HomeHeroSlot.create(5L, 0), HomeHeroSlot.create(6L, 1)));
        Image img5 = image(5L, ImageStatus.PUBLISHED, ImageVisibility.PUBLIC);
        when(imageRepository.findById(5L)).thenReturn(Optional.of(img5));
        Image img6 = image(6L, ImageStatus.DISABLED, ImageVisibility.PUBLIC);
        when(imageRepository.findById(6L)).thenReturn(Optional.of(img6));
        when(imageRepository.findPageByKeyset(isNull(), isNull(), isNull(), eq(Long.MAX_VALUE), eq(4)))
                .thenReturn(latest);

        List<HomeHeroService.HomeHeroItem> items = service.publicHero();

        assertThat(items).extracting(HomeHeroService.HomeHeroItem::id).containsExactly(5L, 9L, 8L);
    }

    @Test
    void adminConfigMarksAutoAndReturnsLatestPreviewWhenUnconfigured() {
        List<ImageCard> latest = List.of(card(3L), card(2L));
        when(slotRepository.findAllByOrderBySortOrderAsc()).thenReturn(List.of());
        when(imageRepository.findPageByKeyset(isNull(), isNull(), isNull(), eq(Long.MAX_VALUE), eq(3)))
                .thenReturn(latest);

        HomeHeroService.HomeHeroConfig config = service.adminConfig();

        assertThat(config.auto()).isTrue();
        assertThat(config.items()).extracting(HomeHeroService.HomeHeroItem::id).containsExactly(3L, 2L);
    }

    @Test
    void publicHeroReturnsAllConfiguredItemsBeyondThreeInOrder() {
        when(slotRepository.findAllByOrderBySortOrderAsc())
                .thenReturn(List.of(
                        HomeHeroSlot.create(1L, 0),
                        HomeHeroSlot.create(2L, 1),
                        HomeHeroSlot.create(3L, 2),
                        HomeHeroSlot.create(4L, 3),
                        HomeHeroSlot.create(5L, 4)));
        for (long id = 1; id <= 5; id++) {
            Image img = image(id, ImageStatus.PUBLISHED, ImageVisibility.PUBLIC);
            when(imageRepository.findById(id)).thenReturn(Optional.of(img));
        }

        List<HomeHeroService.HomeHeroItem> items = service.publicHero();

        // 配置了 5 张就返回 5 张（PC 端自行取前 3 张，APP 横向展示全部），不再截断到 3 张，也不触发补齐
        assertThat(items).extracting(HomeHeroService.HomeHeroItem::id).containsExactly(1L, 2L, 3L, 4L, 5L);
        verify(imageRepository, never()).findPageByKeyset(isNull(), isNull(), isNull(), eq(Long.MAX_VALUE), anyInt());
    }

    @Test
    void saveRejectsTooManyImages() {
        List<Long> tooMany = java.util.stream.LongStream.rangeClosed(1, HomeHeroService.MAX_ITEMS + 1)
                .boxed()
                .toList();
        assertThatThrownBy(() -> service.save(tooMany))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("最多配置 " + HomeHeroService.MAX_ITEMS + " 张");
        verify(slotRepository, never()).saveAll(anyList());
    }

    @Test
    void saveRejectsDuplicateAndMissingIds() {
        assertThatThrownBy(() -> service.save(List.of(1L, 1L)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("不可重复");
        assertThatThrownBy(() -> service.save(java.util.Arrays.asList(1L, null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("不可为空");
    }

    @Test
    void saveRejectsUnpublishedImage() {
        Image img4 = image(4L, ImageStatus.PENDING_REVIEW, ImageVisibility.PUBLIC);
        when(imageRepository.findById(4L)).thenReturn(Optional.of(img4));

        assertThatThrownBy(() -> service.save(List.of(4L)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("已上架且公开");
        verify(slotRepository, never()).deleteAllInBatch();
    }

    @Test
    @SuppressWarnings("unchecked")
    void saveReplacesSlotsInOrderAndReturnsSavedConfig() {
        Image img2 = image(2L, ImageStatus.PUBLISHED, ImageVisibility.PUBLIC);
        when(imageRepository.findById(2L)).thenReturn(Optional.of(img2));
        Image img5 = image(5L, ImageStatus.PUBLISHED, ImageVisibility.PUBLIC);
        when(imageRepository.findById(5L)).thenReturn(Optional.of(img5));
        when(slotRepository.findAllByOrderBySortOrderAsc())
                .thenReturn(List.of(HomeHeroSlot.create(2L, 0), HomeHeroSlot.create(5L, 1)));

        HomeHeroService.HomeHeroConfig config = service.save(List.of(2L, 5L));

        ArgumentCaptor<List<HomeHeroSlot>> captor = ArgumentCaptor.forClass(List.class);
        verify(slotRepository).deleteAllInBatch();
        verify(slotRepository).saveAll(captor.capture());
        assertThat(captor.getValue())
                .extracting(HomeHeroSlot::getImageId, HomeHeroSlot::getSortOrder)
                .containsExactly(tuple(2L, 0), tuple(5L, 1));
        assertThat(config.auto()).isFalse();
        assertThat(config.items()).extracting(HomeHeroService.HomeHeroItem::id).containsExactly(2L, 5L);
    }

    @Test
    void saveWithEmptyListRestoresAutoMode() {
        List<ImageCard> latest = List.of(card(1L), card(2L), card(3L));
        when(slotRepository.findAllByOrderBySortOrderAsc()).thenReturn(List.of());
        when(imageRepository.findPageByKeyset(isNull(), isNull(), isNull(), eq(Long.MAX_VALUE), eq(3)))
                .thenReturn(latest);

        HomeHeroService.HomeHeroConfig config = service.save(List.of());

        verify(slotRepository).deleteAllInBatch();
        verify(slotRepository, never()).saveAll(anyList());
        assertThat(config.auto()).isTrue();
        assertThat(config.items()).extracting(HomeHeroService.HomeHeroItem::id).containsExactly(1L, 2L, 3L);
    }
}
