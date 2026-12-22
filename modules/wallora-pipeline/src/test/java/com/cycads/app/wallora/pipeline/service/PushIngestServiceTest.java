package com.cycads.app.wallora.pipeline.service;

import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.common.error.ErrorCode;
import com.cycads.app.wallora.content.query.ImageRepository;
import com.cycads.app.wallora.ingest.adapter.push.PushAdapter;
import com.cycads.app.wallora.pipeline.domain.IngestBatch;
import com.cycads.app.wallora.pipeline.domain.IngestItem;
import com.cycads.app.wallora.pipeline.domain.IngestPushInbox;
import com.cycads.app.wallora.pipeline.domain.SourceEntity;
import com.cycads.app.wallora.pipeline.query.IngestBatchRepository;
import com.cycads.app.wallora.pipeline.query.IngestItemRepository;
import com.cycads.app.wallora.pipeline.query.IngestPushInboxRepository;
import com.cycads.app.wallora.pipeline.query.SourceRepository;
import com.cycads.app.wallora.storage.StorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PushIngestServiceTest {

    private IngestProperties properties;
    private IngestPushInboxRepository repository;
    private StorageService storageService;
    private IngestPipeline pipeline;
    private ImageRepository imageRepository;
    private IngestItemRepository itemRepository;
    private IngestBatchRepository batchRepository;
    private SourceRepository sourceRepository;
    private PushIngestService service;

    @BeforeEach
    void setUp() {
        properties = new IngestProperties(1200, 0.85, 0, 20971520, false, 4, 2, 200);
        repository = mock(IngestPushInboxRepository.class);
        storageService = mock(StorageService.class);
        pipeline = mock(IngestPipeline.class);
        imageRepository = mock(ImageRepository.class);
        itemRepository = mock(IngestItemRepository.class);
        batchRepository = mock(IngestBatchRepository.class);
        sourceRepository = mock(SourceRepository.class);
        service = new PushIngestService(properties, repository, storageService, pipeline, imageRepository,
                itemRepository, batchRepository, sourceRepository);
        SourceEntity source = SourceEntity.declared(PushAdapter.SOURCE_KEY, "push",
                PushAdapter.class.getName(), true, Map.of());
        ReflectionTestUtils.setField(source, "id", 1L);
        when(sourceRepository.findByName(anyString())).thenReturn(Optional.of(source));
        when(sourceRepository.save(any(SourceEntity.class))).thenAnswer(inv -> inv.getArgument(0));
        when(batchRepository.save(any(IngestBatch.class))).thenAnswer(inv -> {
            IngestBatch b = inv.getArgument(0);
            ReflectionTestUtils.setField(b, "id", 7L);
            return b;
        });
        when(repository.findByExternalId(anyString())).thenReturn(Optional.empty());
        when(repository.save(any(IngestPushInbox.class))).thenAnswer(inv -> inv.getArgument(0));
        when(itemRepository.findByBatchIdOrderByIdAsc(anyLong())).thenReturn(List.of());
        when(pipeline.run(eq(PushAdapter.SOURCE_KEY), anyString(), anyInt(), eq("push")))
                .thenReturn(new IngestPipeline.BatchSummary(3L, PushAdapter.SOURCE_KEY, 1, 1, 0, 0));
    }

    private static byte[] png() {
        try {
            BufferedImage img = new BufferedImage(10, 20, BufferedImage.TYPE_INT_RGB);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(img, "png", out);
            return out.toByteArray();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void bytesModeStagesBytesComputesSha256AndTriggersPipeline() {
        byte[] bytes = png();
        PushIngestService.PushItemCommand cmd = new PushIngestService.PushItemCommand(
                "https://img.test/a.png", "https://site.test/p", "Page Title", "alt",
                1200, 1800, "https://site.test/", "2026-12-22T10:00:00Z", "0.1.0", "image/png", bytes);

        PushIngestService.PushResult result = service.push(List.of(cmd));

        String expectedId = sha256(bytes);
        String stagedKey = "push/staging/" + expectedId;
        verify(storageService).put(stagedKey, bytes, "image/png");
        ArgumentCaptor<IngestPushInbox> captor = ArgumentCaptor.forClass(IngestPushInbox.class);
        verify(repository).save(captor.capture());
        IngestPushInbox row = captor.getValue();
        assertThat(row.getExternalId()).isEqualTo(expectedId);
        assertThat(row.getStatus()).isEqualTo(IngestPushInbox.STATUS_PENDING);
        assertThat(row.getOriginalUrl()).isEqualTo("https://img.test/a.png");
        assertThat(row.getContentType()).isEqualTo("image/png");
        assertThat(row.getStagedKey()).isEqualTo(stagedKey);
        assertThat(row.getPayload())
                .containsEntry("mode", "bytes")
                .containsEntry("pageUrl", "https://site.test/p")
                .containsEntry("pageTitle", "Page Title")
                .containsEntry("alt", "alt")
                .containsEntry("naturalWidth", 1200)
                .containsEntry("extensionVersion", "0.1.0");
        verify(pipeline).run(PushAdapter.SOURCE_KEY, "", 1, "push");
        assertThat(result.received()).isEqualTo(1);
        assertThat(result.queued()).isEqualTo(1);
        assertThat(result.duplicates()).isZero();
        assertThat(result.batch()).isNotNull();
        assertThat(result.batch().stored()).isEqualTo(1);
    }

    @Test
    void urlModeComputesIdFromPageUrlAndOriginalUrlWithoutStaging() {
        PushIngestService.PushItemCommand cmd = new PushIngestService.PushItemCommand(
                "https://img.test/b.png", "https://site.test/p", null, null,
                null, null, null, null, "0.1.0", null, null);

        PushIngestService.PushResult result = service.push(List.of(cmd));

        String expectedId = sha256("https://site.test/p\nhttps://img.test/b.png".getBytes(StandardCharsets.UTF_8));
        verify(storageService, never()).put(anyString(), any(), anyString());
        ArgumentCaptor<IngestPushInbox> captor = ArgumentCaptor.forClass(IngestPushInbox.class);
        verify(repository).save(captor.capture());
        IngestPushInbox row = captor.getValue();
        assertThat(row.getExternalId()).isEqualTo(expectedId);
        assertThat(row.getStagedKey()).isNull();
        assertThat(row.getPayload()).containsEntry("mode", "url");
        assertThat(result.queued()).isEqualTo(1);
    }

    @Test
    void duplicatePendingPushIsSkippedWithoutStagingOrPipelineRun() {
        byte[] bytes = png();
        String id = sha256(bytes);
        IngestPushInbox pending = IngestPushInbox.create(id, null, "image/png", "push/staging/" + id, Map.of());
        when(repository.findByExternalId(id)).thenReturn(Optional.of(pending));
        PushIngestService.PushItemCommand cmd = new PushIngestService.PushItemCommand(
                "https://img.test/a.png", "https://site.test/p", "T", null,
                null, null, null, null, null, "image/png", bytes);

        PushIngestService.PushResult result = service.push(List.of(cmd));

        assertThat(result.received()).isEqualTo(1);
        assertThat(result.queued()).isZero();
        assertThat(result.duplicates()).isEqualTo(1);
        assertThat(result.batch()).isNotNull();
        assertThat(result.batch().skipped()).isEqualTo(1);
        assertThat(result.batch().stored()).isZero();
        verify(batchRepository).save(any(IngestBatch.class));
        verify(storageService, never()).put(anyString(), any(), anyString());
        verify(repository, never()).save(any());
        verify(pipeline, never()).run(anyString(), anyString(), anyInt(), anyString());
    }

    @Test
    void failedPendingRowIsRequeuedWhenPushedAgain() {
        String id = sha256("https://site.test/p\nhttps://img.test/b.png".getBytes(StandardCharsets.UTF_8));
        IngestPushInbox failed = IngestPushInbox.create(id, "https://img.test/b.png", null, null,
                Map.of("mode", "url", "pageTitle", "Old"));
        failed.recordFailure("图片响应为空: https://img.test/b.png");
        when(repository.findByExternalId(id)).thenReturn(Optional.of(failed));
        PushIngestService.PushItemCommand cmd = new PushIngestService.PushItemCommand(
                "https://img.test/b.png", "https://site.test/p", "Retry Title", null,
                null, null, null, null, "0.5.3", null, null);

        PushIngestService.PushResult result = service.push(List.of(cmd));

        assertThat(result.queued()).isEqualTo(1);
        assertThat(result.duplicates()).isZero();
        assertThat(failed.getStatus()).isEqualTo(IngestPushInbox.STATUS_PENDING);
        assertThat(failed.getLastError()).isNull();
        assertThat(failed.getPayload()).containsEntry("pageTitle", "Retry Title");
        verify(storageService, never()).put(anyString(), any(), anyString());
        verify(pipeline).run(eq(PushAdapter.SOURCE_KEY), eq(""), eq(1), eq("push"));
    }

    @Test
    void processedRowIsRequeuedWhenImageWasNeverStored() {
        byte[] bytes = png();
        String id = sha256(bytes);
        IngestPushInbox processed = IngestPushInbox.create(id, null, "image/png", "push/staging/" + id, Map.of());
        processed.markProcessed();
        when(repository.findByExternalId(id)).thenReturn(Optional.of(processed));
        when(imageRepository.existsBySourceAndExternalId(PushAdapter.SOURCE_KEY, id)).thenReturn(false);
        PushIngestService.PushItemCommand cmd = new PushIngestService.PushItemCommand(
                "https://img.test/a.png", "https://site.test/p", "T", null,
                null, null, null, null, null, "image/png", bytes);

        PushIngestService.PushResult result = service.push(List.of(cmd));

        assertThat(result.queued()).isEqualTo(1);
        assertThat(processed.getStatus()).isEqualTo(IngestPushInbox.STATUS_PENDING);
        assertThat(processed.getStagedKey()).isEqualTo("push/staging/" + id);
        verify(storageService).put("push/staging/" + id, bytes, "image/png");
        verify(pipeline).run(eq(PushAdapter.SOURCE_KEY), eq(""), eq(1), eq("push"));
    }

    @Test
    void processedRowWithExistingImageIsSkippedAsDuplicate() {
        byte[] bytes = png();
        String id = sha256(bytes);
        IngestPushInbox processed = IngestPushInbox.create(id, null, "image/png", "push/staging/" + id, Map.of());
        processed.markProcessed();
        when(repository.findByExternalId(id)).thenReturn(Optional.of(processed));
        when(imageRepository.existsBySourceAndExternalId(PushAdapter.SOURCE_KEY, id)).thenReturn(true);
        PushIngestService.PushItemCommand cmd = new PushIngestService.PushItemCommand(
                "https://img.test/a.png", "https://site.test/p", "T", null,
                null, null, null, null, null, "image/png", bytes);

        PushIngestService.PushResult result = service.push(List.of(cmd));

        assertThat(result.queued()).isZero();
        assertThat(result.duplicates()).isEqualTo(1);
        assertThat(result.batch()).isNotNull();
        assertThat(result.batch().skipped()).isEqualTo(1);
        verify(storageService, never()).put(anyString(), any(), anyString());
        verify(pipeline, never()).run(anyString(), anyString(), anyInt(), anyString());
    }

    @Test
    void pushResultCarriesFailureReasonsFromBatchItems() {
        IngestItem failed = IngestItem.start(3L, 1L, "ext-fail");
        failed.fail("分辨率不足: 长边 853 < 1200");
        IngestItem success = IngestItem.start(3L, 1L, "ext-ok");
        success.succeed(com.cycads.app.wallora.ingest.spi.IngestStage.STORED, null, Map.of());
        when(itemRepository.findByBatchIdOrderByIdAsc(3L)).thenReturn(List.of(success, failed));
        PushIngestService.PushItemCommand cmd = new PushIngestService.PushItemCommand(
                "https://img.test/a.png", null, null, null,
                null, null, null, null, null, null, null);

        PushIngestService.PushResult result = service.push(List.of(cmd));

        assertThat(result.failures()).singleElement().satisfies(f -> {
            assertThat(f.externalId()).isEqualTo("ext-fail");
            assertThat(f.error()).contains("分辨率不足");
        });
    }

    @Test
    void rejectsInvalidPushRequests() {
        assertThatThrownBy(() -> service.push(List.of()))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).errorCode()).isEqualTo(ErrorCode.BAD_REQUEST))
                .hasMessageContaining("items");
        List<PushIngestService.PushItemCommand> tooMany = new ArrayList<>();
        for (int i = 0; i <= properties.maxPushingCount(); i++) {
            tooMany.add(new PushIngestService.PushItemCommand(
                    "https://img.test/" + i + ".png", null, null, null,
                    null, null, null, null, null, null, null));
        }
        assertThatThrownBy(() -> service.push(tooMany))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("200");
        assertThatThrownBy(() -> service.push(List.of(new PushIngestService.PushItemCommand(
                null, "https://site.test/p", null, null, null, null, null, null, null, null, null))))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("originalUrl");
        assertThatThrownBy(() -> service.push(List.of(new PushIngestService.PushItemCommand(
                "ftp://img.test/a.png", null, null, null, null, null, null, null, null, null, null))))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("http");
        assertThatThrownBy(() -> service.push(List.of(new PushIngestService.PushItemCommand(
                "https://img.test/a.png", "javascript:alert(1)", null, null,
                null, null, null, null, null, null, null))))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("pageUrl");
    }
}
