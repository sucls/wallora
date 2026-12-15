package com.cycads.app.wallora.content.service;

import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.content.query.ImageCard;
import com.cycads.app.wallora.content.query.ImageRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import java.util.ArrayList;
import java.util.List;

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
    private ImageQueryService service;

    @BeforeEach
    void setUp() {
        repository = Mockito.mock(ImageRepository.class);
        service = new ImageQueryService(repository);
    }

    private static ImageCard card(long id) {
        ImageCard c = Mockito.mock(ImageCard.class);
        when(c.getId()).thenReturn(id);
        return c;
    }

    @Test
    void firstPageUsesMaxIdAndReturnsNextCursor() {
        List<ImageCard> rows = new ArrayList<>(List.of(card(100), card(99), card(98)));
        when(repository.findPageByKeyset(isNull(), eq(Long.MAX_VALUE), eq(3))).thenReturn(rows);

        ImagePage page = service.page(null, null, 2);

        assertThat(page.items()).hasSize(2);
        assertThat(page.hasMore()).isTrue();
        assertThat(page.nextCursor()).isEqualTo("99");
    }

    @Test
    void lastPageHasNoCursor() {
        // 先建好桩对象再 when(...)：在 thenReturn 里嵌套创建 mock 会触发 UnfinishedStubbing
        ImageCard c49 = card(49);
        ImageCard c48 = card(48);
        when(repository.findPageByKeyset(eq(5L), eq(50L), anyInt()))
                .thenReturn(List.of(c49, c48));

        ImagePage page = service.page(5L, "50", 5);

        assertThat(page.hasMore()).isFalse();
        assertThat(page.nextCursor()).isNull();
        assertThat(page.items()).hasSize(2);
    }

    @Test
    void sizeIsClampedToMax() {
        when(repository.findPageByKeyset(isNull(), anyLong(), anyInt())).thenReturn(List.of());
        service.page(null, null, 500);
        ArgumentCaptor<Integer> size = ArgumentCaptor.forClass(Integer.class);
        verify(repository).findPageByKeyset(isNull(), anyLong(), size.capture());
        assertThat(size.getValue()).isEqualTo(61); // 上限 60 + 多取 1 条判断下一页
    }

    @Test
    void nonPositiveSizeFallsBackToDefault() {
        when(repository.findPageByKeyset(isNull(), anyLong(), anyInt())).thenReturn(List.of());
        service.page(null, null, 0);
        ArgumentCaptor<Integer> size = ArgumentCaptor.forClass(Integer.class);
        verify(repository).findPageByKeyset(isNull(), anyLong(), size.capture());
        assertThat(size.getValue()).isEqualTo(21);
    }

    @Test
    void invalidCursorIsBadRequest() {
        assertThatThrownBy(() -> service.page(null, "abc", 10))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.page(null, "-1", 10))
                .isInstanceOf(BusinessException.class);
    }
}
