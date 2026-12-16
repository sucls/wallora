package com.cycads.app.wallora.pipeline.service;

import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.common.error.ErrorCode;
import com.cycads.app.wallora.content.domain.Category;
import com.cycads.app.wallora.content.query.CategoryRepository;
import com.cycads.app.wallora.content.query.ImageRepository;
import com.cycads.app.wallora.pipeline.domain.IngestItem;
import com.cycads.app.wallora.pipeline.query.IngestBatchRepository;
import com.cycads.app.wallora.pipeline.query.IngestItemRepository;
import com.cycads.app.wallora.pipeline.query.SourceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class IngestAdminServiceTest {

    private IngestPipeline pipeline;
    private IngestItemRepository itemRepository;
    private CategoryRepository categoryRepository;
    private IngestAdminService service;

    @BeforeEach
    void setUp() {
        pipeline = mock(IngestPipeline.class);
        itemRepository = mock(IngestItemRepository.class);
        categoryRepository = mock(CategoryRepository.class);
        service = new IngestAdminService(pipeline, mock(IngestBatchRepository.class),
                itemRepository, categoryRepository, mock(ImageRepository.class), mock(SourceRepository.class));
    }

    @Test
    void triggerRequiresSource() {
        assertThatThrownBy(() -> service.trigger(" ", "q", 5))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).errorCode()).isEqualTo(ErrorCode.BAD_REQUEST));
    }

    @Test
    void triggerMapsUnknownSourceToBadRequest() {
        when(pipeline.run(eq("nope"), anyString(), anyInt(), eq("manual"), isNull()))
                .thenThrow(new IllegalArgumentException("未注册的图源: nope"));

        assertThatThrownBy(() -> service.trigger("nope", "q", 5))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).errorCode()).isEqualTo(ErrorCode.BAD_REQUEST))
                .hasMessageContaining("未注册的图源");
    }

    @Test
    void triggerMapsDiscoveryFailureToBadGateway() {
        when(pipeline.run(eq("demo"), anyString(), anyInt(), eq("manual"), isNull()))
                .thenThrow(new IllegalStateException("HTTP 503: upstream"));

        assertThatThrownBy(() -> service.trigger("demo", "q", 5))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).errorCode()).isEqualTo(ErrorCode.INGEST_ADAPTER_FAILED))
                .hasMessageContaining("采集失败");
    }

    @Test
    void passesManualTriggerAndDefaultQueryToPipeline() {
        when(pipeline.run("demo", "", 20, "manual", null))
                .thenReturn(new IngestPipeline.BatchSummary(3L, "demo", 1, 1, 0, 0));

        IngestPipeline.BatchSummary summary = service.trigger("demo", null, 20);

        assertThat(summary.batchId()).isEqualTo(3L);
    }

    @Test
    void triggerWithCategoryUsesSearchKeywordAndPassesCategoryId() {
        Category category = mock(Category.class);
        when(category.getId()).thenReturn(5L);
        when(category.getSearchKeyword()).thenReturn("anime");
        when(category.getStatus()).thenReturn("active");
        when(categoryRepository.findBySlug("anime")).thenReturn(Optional.of(category));
        when(pipeline.run("unsplash", "anime", 10, "manual", 5L))
                .thenReturn(new IngestPipeline.BatchSummary(8L, "unsplash", 1, 1, 0, 0));

        IngestPipeline.BatchSummary summary = service.trigger("unsplash", null, 10, "anime");

        assertThat(summary.batchId()).isEqualTo(8L);
        verify(pipeline).run("unsplash", "anime", 10, "manual", 5L);
    }

    @Test
    void triggerWithUnknownCategoryIsBadRequest() {
        when(categoryRepository.findBySlug("nope")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.trigger("unsplash", null, 10, "nope"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("分类不存在");
    }

    @Test
    void mapsBatchItemsToViews() {
        IngestItem item = IngestItem.start(5L, 1L, "ext-1");
        item.advance(com.cycads.app.wallora.ingest.spi.IngestStage.FETCHED);
        when(itemRepository.findByBatchIdOrderByIdAsc(5L)).thenReturn(List.of(item));

        List<IngestAdminService.ItemView> views = service.batchItems(5L);

        assertThat(views).singleElement().satisfies(v -> {
            assertThat(v.batchId()).isEqualTo(5L);
            assertThat(v.externalId()).isEqualTo("ext-1");
            assertThat(v.stage()).isEqualTo("FETCHED");
            assertThat(v.status()).isEqualTo(IngestItem.STATUS_RUNNING);
            assertThat(v.attempts()).isEqualTo(1);
        });
    }
}
