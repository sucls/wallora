package com.cycads.app.wallora.pipeline.service;

import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.common.error.ErrorCode;
import com.cycads.app.wallora.pipeline.domain.IngestItem;
import com.cycads.app.wallora.pipeline.query.IngestBatchRepository;
import com.cycads.app.wallora.pipeline.query.IngestItemRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class IngestAdminServiceTest {

    private IngestPipeline pipeline;
    private IngestItemRepository itemRepository;
    private IngestAdminService service;

    @BeforeEach
    void setUp() {
        pipeline = mock(IngestPipeline.class);
        itemRepository = mock(IngestItemRepository.class);
        service = new IngestAdminService(pipeline, mock(IngestBatchRepository.class), itemRepository);
    }

    @Test
    void triggerRequiresSource() {
        assertThatThrownBy(() -> service.trigger(" ", "q", 5))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).errorCode()).isEqualTo(ErrorCode.BAD_REQUEST));
    }

    @Test
    void triggerMapsUnknownSourceToBadRequest() {
        when(pipeline.run(eq("nope"), anyString(), anyInt(), eq("manual")))
                .thenThrow(new IllegalArgumentException("未注册的图源: nope"));

        assertThatThrownBy(() -> service.trigger("nope", "q", 5))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).errorCode()).isEqualTo(ErrorCode.BAD_REQUEST))
                .hasMessageContaining("未注册的图源");
    }

    @Test
    void triggerMapsDiscoveryFailureToBadGateway() {
        when(pipeline.run(eq("demo"), anyString(), anyInt(), eq("manual")))
                .thenThrow(new IllegalStateException("HTTP 503: upstream"));

        assertThatThrownBy(() -> service.trigger("demo", "q", 5))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).errorCode()).isEqualTo(ErrorCode.INGEST_ADAPTER_FAILED))
                .hasMessageContaining("采集失败");
    }

    @Test
    void passesManualTriggerAndDefaultQueryToPipeline() {
        when(pipeline.run("demo", "", 20, "manual"))
                .thenReturn(new IngestPipeline.BatchSummary(3L, "demo", 1, 1, 0, 0));

        IngestPipeline.BatchSummary summary = service.trigger("demo", null, 20);

        assertThat(summary.batchId()).isEqualTo(3L);
    }

    @Test
    void mapsBatchItemsToViews() {
        IngestItem item = IngestItem.start(5L, 1L, "ext-1");
        item.advance(com.cycads.app.wallora.ingest.IngestStage.FETCHED);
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
