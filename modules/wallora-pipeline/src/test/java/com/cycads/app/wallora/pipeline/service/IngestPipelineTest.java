package com.cycads.app.wallora.pipeline.service;

import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.common.error.ErrorCode;
import com.cycads.app.wallora.content.domain.Category;
import com.cycads.app.wallora.content.domain.Image;
import com.cycads.app.wallora.content.domain.ImageStatus;
import com.cycads.app.wallora.content.domain.ImageVisibility;
import com.cycads.app.wallora.content.query.ImageRepository;
import com.cycads.app.wallora.content.service.CategoryService;
import com.cycads.app.wallora.content.service.TagService;
import com.cycads.app.wallora.ingest.spi.AdapterType;
import com.cycads.app.wallora.ingest.model.Candidate;
import com.cycads.app.wallora.ingest.model.DiscoverRequest;
import com.cycads.app.wallora.ingest.model.FetchedAsset;
import com.cycads.app.wallora.ingest.spi.IngestAdapter;
import com.cycads.app.wallora.ingest.spi.IngestAdapterRegistry;
import com.cycads.app.wallora.ingest.spi.IngestStage;
import com.cycads.app.wallora.ingest.model.NormalizedItem;
import com.cycads.app.wallora.ingest.model.RightsFlags;
import com.cycads.app.wallora.pipeline.domain.IngestBatch;
import com.cycads.app.wallora.pipeline.domain.IngestItem;
import com.cycads.app.wallora.pipeline.domain.SourceEntity;
import com.cycads.app.wallora.pipeline.query.IngestBatchRepository;
import com.cycads.app.wallora.pipeline.query.IngestCheckConfigRepository;
import com.cycads.app.wallora.pipeline.query.IngestItemRepository;
import com.cycads.app.wallora.pipeline.query.SourceRepository;
import com.cycads.app.wallora.pipeline.service.checks.IngestCheckRegistry;
import com.cycads.app.wallora.pipeline.service.mapping.ImageDraftMapper;
import com.cycads.app.wallora.storage.StorageService;
import org.mapstruct.factory.Mappers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class IngestPipelineTest {

    private IngestAdapterRegistry registry;
    private SourceRepository sourceRepository;
    private IngestBatchRepository batchRepository;
    private IngestItemRepository itemRepository;
    private ImageRepository imageRepository;
    private StorageService storageService;
    private TagService tagService;
    private CategoryService categoryService;
    private IngestPipeline pipeline;
    private IngestItemProcessor itemProcessor;
    private IngestTransactions transactions;

    private final List<Image> savedImages = Collections.synchronizedList(new ArrayList<>());
    private final List<IngestItem> savedItems = Collections.synchronizedList(new ArrayList<>());

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        registry = mock(IngestAdapterRegistry.class);
        sourceRepository = mock(SourceRepository.class);
        batchRepository = mock(IngestBatchRepository.class);
        itemRepository = mock(IngestItemRepository.class);
        imageRepository = mock(ImageRepository.class);
        storageService = mock(StorageService.class);
        tagService = mock(TagService.class);
        categoryService = mock(CategoryService.class);

        when(sourceRepository.findByName(anyString())).thenReturn(Optional.empty());
        when(sourceRepository.save(any(SourceEntity.class))).thenAnswer(inv -> {
            SourceEntity s = inv.getArgument(0);
            if (s.getId() == null) {
                ReflectionTestUtils.setField(s, "id", 1L);
            }
            return s;
        });
        when(batchRepository.save(any(IngestBatch.class))).thenAnswer(inv -> {
            IngestBatch b = inv.getArgument(0);
            if (b.getId() == null) {
                ReflectionTestUtils.setField(b, "id", 9L);
            }
            return b;
        });
        when(itemRepository.findBySourceIdAndExternalId(anyLong(), anyString())).thenReturn(Optional.empty());
        when(itemRepository.save(any(IngestItem.class))).thenAnswer(inv -> {
            IngestItem it = inv.getArgument(0);
            savedItems.add(it);
            return it;
        });
        when(imageRepository.existsBySourceAndExternalId(anyString(), anyString())).thenReturn(false);
        when(imageRepository.save(any(Image.class))).thenAnswer(inv -> {
            Image img = inv.getArgument(0);
            savedImages.add(img);
            return img;
        });
        when(storageService.put(anyString(), any(), anyString())).thenAnswer(inv -> inv.getArgument(0));

        ImageDraftMapper mapper = Mappers.getMapper(ImageDraftMapper.class);
        IngestProperties properties = new IngestProperties(1200, 0.85, 0, 20971520, false, 0, 0, 0);
        IngestCheckRegistry checkRegistry = new IngestCheckRegistry(List.of(
                new com.cycads.app.wallora.pipeline.service.checks.RightsPresentCheck(),
                new com.cycads.app.wallora.pipeline.service.checks.DimensionsValidCheck(),
                new com.cycads.app.wallora.pipeline.service.checks.MinLongSideCheck(properties),
                new com.cycads.app.wallora.pipeline.service.checks.MinAspectRatioCheck(properties),
                new com.cycads.app.wallora.pipeline.service.checks.FileSizeCheck(properties)));
        IngestCheckConfigRepository checkConfigRepository = mock(IngestCheckConfigRepository.class);
        when(checkConfigRepository.findAll()).thenReturn(List.of());
        IngestCheckConfigService checkConfigService =
                new IngestCheckConfigService(checkConfigRepository, checkRegistry);
        ImageDerivativeService derivativeService = mock(ImageDerivativeService.class);
        transactions = IngestTransactions.direct();
        ImageDerivativeScheduler derivativeScheduler =
                new ImageDerivativeScheduler(derivativeService, transactions, Runnable::run);
        itemProcessor = new IngestItemProcessor(itemRepository, imageRepository,
                storageService, properties, mapper, tagService, categoryService, checkRegistry,
                checkConfigService, derivativeScheduler, transactions);
        pipeline = new IngestPipeline(registry, sourceRepository, batchRepository, itemRepository,
                imageRepository, itemProcessor, new IngestWorkerPool(Runnable::run), transactions);
    }

    @Test
    void categoryIdFromTriggerIsWrittenToStoredImage() {
        StubAdapter adapter = new StubAdapter(
                List.of(new Candidate("id-1", "https://img/1.png",
                        Map.of("title", "Nebula", "author", "NASA", "sourcePage", "https://page/1"))),
                png(1500, 2500), RightsFlags.publicDomain());
        when(registry.require("stub")).thenReturn(adapter);

        IngestPipeline.BatchSummary summary = pipeline.run("stub", "nebula", 5, "manual", 42L);

        assertThat(summary.stored()).isEqualTo(1);
        assertThat(savedImages).singleElement()
                .satisfies(img -> assertThat(img.getCategoryId()).isEqualTo(42L));
    }

    @Test
    void storesValidCandidateEndToEnd() {
        StubAdapter adapter = new StubAdapter(
                List.of(new Candidate("id-1", "https://img/1.png",
                        Map.of("title", "Nebula", "author", "NASA", "sourcePage", "https://page/1"))),
                png(1500, 2500), RightsFlags.publicDomain());
        when(registry.require("stub")).thenReturn(adapter);

        IngestPipeline.BatchSummary summary = pipeline.run("stub", "nebula", 5);

        assertThat(summary.discovered()).isEqualTo(1);
        assertThat(summary.stored()).isEqualTo(1);
        assertThat(summary.failed()).isZero();
        assertThat(savedImages).hasSize(1);
        Image img = savedImages.get(0);
        assertThat(img.getTitle()).isEqualTo("Nebula");
        assertThat(img.getSource()).isEqualTo("stub");
        assertThat(img.getExternalId()).isEqualTo("id-1");
        assertThat(img.getWidth()).isEqualTo(1500);
        assertThat(img.getHeight()).isEqualTo(2500);
        assertThat(img.getStatus()).isEqualTo(ImageStatus.PENDING_REVIEW);
        assertThat(img.getVisibility()).isEqualTo(ImageVisibility.PUBLIC);
        assertThat(img.getOriginalKey()).isEqualTo("images/stub/id-1/original.png");
        assertThat(img.getRightsFlags()).containsEntry("canRedistribute", true);
        // ADR-009 元信息富化：原图地址、真实 MIME、字节数、SHA-256 与 image_meta 一并落库
        assertThat(img.getOriginalUrl()).isEqualTo("https://img/1.png");
        assertThat(img.getContentType()).isEqualTo("image/png");
        assertThat(img.getFileSize()).isPositive();
        assertThat(img.getSha256()).hasSize(64).matches("[0-9a-f]{64}");
        assertThat(img.getImageMeta()).containsEntry("format", "png");
        verify(storageService).put(eq("images/stub/id-1/original.png"), any(), eq("image/png"));

        IngestItem last = savedItems.get(savedItems.size() - 1);
        assertThat(last.getStatus()).isEqualTo(IngestItem.STATUS_SUCCESS);
        assertThat(last.getStage()).isEqualTo(IngestStage.STORED);
        assertThat(last.getRawKey()).isEqualTo("raw/stub/id-1.json");
    }

    @Test
    void rejectsLowResolutionAtVerifyStageWithoutPersistingImage() {
        StubAdapter adapter = new StubAdapter(
                List.of(new Candidate("small", "https://img/s.png", Map.of("title", "Small"))),
                png(600, 800), RightsFlags.publicDomain());
        when(registry.require("stub")).thenReturn(adapter);

        IngestPipeline.BatchSummary summary = pipeline.run("stub", "q", 5);

        assertThat(summary.stored()).isZero();
        assertThat(summary.failed()).isEqualTo(1);
        assertThat(savedImages).isEmpty();
        IngestItem last = savedItems.get(savedItems.size() - 1);
        assertThat(last.getStatus()).isEqualTo(IngestItem.STATUS_FAILED);
        assertThat(last.getLastError()).contains("分辨率不足");
    }

    @Test
    void rejectsLandscapeBelowAspectRatio() {
        StubAdapter adapter = new StubAdapter(
                List.of(new Candidate("wide", "https://img/w.png", Map.of("title", "Wide"))),
                png(3000, 1000), RightsFlags.publicDomain());
        when(registry.require("stub")).thenReturn(adapter);

        IngestPipeline.BatchSummary summary = pipeline.run("stub", "q", 5);

        assertThat(summary.failed()).isEqualTo(1);
        assertThat(savedItems.get(savedItems.size() - 1).getLastError()).contains("比例不符");
    }

    @Test
    void restrictedRightsAreStoredAsPrivateAndNeverReviewable() {
        StubAdapter adapter = new StubAdapter(
                List.of(new Candidate("ref-1", "https://img/r.png", Map.of("title", "Ref"))),
                png(1500, 2500), RightsFlags.restricted());
        when(registry.require("stub")).thenReturn(adapter);

        IngestPipeline.BatchSummary summary = pipeline.run("stub", "q", 5);

        assertThat(summary.stored()).isEqualTo(1);
        Image img = savedImages.get(0);
        assertThat(img.getVisibility()).isEqualTo(ImageVisibility.PRIVATE);
        assertThat(img.getStatus()).isEqualTo(ImageStatus.PRIVATE);
        assertThat(img.isDistributable()).isFalse();
    }

    @Test
    void skipsItemAlreadyIngestedSuccessfully() {
        IngestItem done = IngestItem.start(1L, 1L, "done-1");
        done.succeed(IngestStage.STORED, null, Map.of());
        when(itemRepository.findBySourceIdAndExternalId(eq(1L), eq("done-1"))).thenReturn(Optional.of(done));
        StubAdapter adapter = new StubAdapter(
                List.of(new Candidate("done-1", "https://img/d.png", Map.of("title", "Done"))),
                png(1500, 2500), RightsFlags.publicDomain());
        when(registry.require("stub")).thenReturn(adapter);

        IngestPipeline.BatchSummary summary = pipeline.run("stub", "q", 5);

        assertThat(summary.skipped()).isEqualTo(1);
        assertThat(summary.stored()).isZero();
        assertThat(savedImages).isEmpty();
        assertThat(adapter.acquireCalls).isZero();
        verify(storageService, never()).put(anyString(), any(), anyString());
    }

    @Test
    void scheduledRunSkipsBatchWhenDirectoryHasNothingNew() {
        IngestItem done = IngestItem.start(1L, 1L, "done-1");
        done.succeed(IngestStage.STORED, null, Map.of());
        when(itemRepository.findBySourceIdAndExternalId(eq(1L), eq("done-1"))).thenReturn(Optional.of(done));
        StubAdapter adapter = new StubAdapter(
                List.of(new Candidate("done-1", "https://img/d.png", Map.of("title", "Done"))),
                png(1500, 2500), RightsFlags.publicDomain());
        when(registry.require("stub")).thenReturn(adapter);

        IngestPipeline.BatchSummary summary = pipeline.runScheduled("stub", "", 20);

        assertThat(summary).isNull();
        verify(batchRepository, never()).save(any());
        assertThat(savedItems).isEmpty();
        assertThat(adapter.acquireCalls).isZero();
    }

    @Test
    void scheduledRunCreatesBatchWhenNewCandidateAppears() {
        IngestItem done = IngestItem.start(1L, 1L, "old-1");
        done.succeed(IngestStage.STORED, null, Map.of());
        when(itemRepository.findBySourceIdAndExternalId(eq(1L), eq("old-1"))).thenReturn(Optional.of(done));
        StubAdapter adapter = new StubAdapter(
                List.of(
                        new Candidate("old-1", "https://img/old.png", Map.of("title", "Old")),
                        new Candidate("new-1", "https://img/new.png", Map.of("title", "New"))),
                png(1500, 2500), RightsFlags.publicDomain());
        when(registry.require("stub")).thenReturn(adapter);

        IngestPipeline.BatchSummary summary = pipeline.runScheduled("stub", "", 20);

        assertThat(summary).isNotNull();
        assertThat(summary.stored()).isEqualTo(1);
        assertThat(summary.skipped()).isEqualTo(1);
        assertThat(savedImages).hasSize(1);
    }

    @Test
    void skipsWhenImageAlreadyExistsBySourceAndExternalId() {
        when(imageRepository.existsBySourceAndExternalId("stub", "dup")).thenReturn(true);
        StubAdapter adapter = new StubAdapter(
                List.of(new Candidate("dup", "https://img/dup.png", Map.of("title", "Dup"))),
                png(1500, 2500), RightsFlags.publicDomain());
        when(registry.require("stub")).thenReturn(adapter);

        IngestPipeline.BatchSummary summary = pipeline.run("stub", "q", 5);

        assertThat(summary.skipped()).isEqualTo(1);
        assertThat(adapter.acquireCalls).isZero();
        assertThat(savedImages).isEmpty();
    }

    @Test
    void acquireFailureMarksItemFailedWithReason() {
        StubAdapter adapter = new StubAdapter(
                List.of(new Candidate("boom", "https://img/boom.png", Map.of("title", "Boom"))),
                null, RightsFlags.publicDomain());
        adapter.failOnAcquire = "HTTP 500: boom";
        when(registry.require("stub")).thenReturn(adapter);

        IngestPipeline.BatchSummary summary = pipeline.run("stub", "q", 5);

        assertThat(summary.failed()).isEqualTo(1);
        IngestItem last = savedItems.get(savedItems.size() - 1);
        assertThat(last.getStatus()).isEqualTo(IngestItem.STATUS_FAILED);
        assertThat(last.getLastError()).contains("HTTP 500");
    }

    @Test
    void disabledSourceIsRejectedBeforeBatchStarts() {
        SourceEntity disabled = SourceEntity.declared("stub", "api", "x", false, Map.of());
        when(sourceRepository.findByName("stub")).thenReturn(Optional.of(disabled));
        when(registry.require("stub")).thenReturn(new StubAdapter(List.of(), png(1500, 2500), RightsFlags.publicDomain()));

        assertThatThrownBy(() -> pipeline.run("stub", "q", 5))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).errorCode())
                .isEqualTo(ErrorCode.INGEST_SOURCE_DISABLED);
        verify(batchRepository, never()).save(any(IngestBatch.class));
    }

    @Test
    void categoryHintResolvesToActiveCategoryWhenTriggerHasNoCategory() {
        Category art = Category.create("Art", "art", 0);
        ReflectionTestUtils.setField(art, "id", 8L);
        when(categoryService.findBySlug("art")).thenReturn(Optional.of(art));
        StubAdapter adapter = new StubAdapter(
                List.of(new Candidate("hint-1", "https://img/h.png", Map.of("title", "Hint"))),
                png(1500, 2500), RightsFlags.publicDomain());
        when(registry.require("stub")).thenReturn(adapter);

        pipeline.run("stub", "q", 5);

        assertThat(savedImages).singleElement()
                .satisfies(img -> assertThat(img.getCategoryId()).isEqualTo(8L));
    }

    @Test
    void autoPublishAdapterStoresPublishedImage() {
        StubAdapter adapter = new StubAdapter(
                List.of(new Candidate("pub-1", "https://img/p.png", Map.of("title", "Pub"))),
                png(1500, 2500), RightsFlags.publicDomain());
        adapter.autoPublish = true;
        when(registry.require("stub")).thenReturn(adapter);

        pipeline.run("stub", "q", 5);

        assertThat(savedImages).singleElement().satisfies(img -> {
            assertThat(img.getStatus()).isEqualTo(ImageStatus.PUBLISHED);
            assertThat(img.getVisibility()).isEqualTo(ImageVisibility.PUBLIC);
            assertThat(img.getReviewedAt()).isNotNull();
        });
    }

    @Test
    void autoPublishNeverOverridesRestrictedRights() {
        StubAdapter adapter = new StubAdapter(
                List.of(new Candidate("priv-1", "https://img/x.png", Map.of("title", "Priv"))),
                png(1500, 2500), RightsFlags.restricted());
        adapter.autoPublish = true;
        when(registry.require("stub")).thenReturn(adapter);

        pipeline.run("stub", "q", 5);

        assertThat(savedImages).singleElement().satisfies(img -> {
            assertThat(img.getStatus()).isEqualTo(ImageStatus.PRIVATE);
            assertThat(img.getVisibility()).isEqualTo(ImageVisibility.PRIVATE);
        });
    }

    @Test
    void duplicateSkipsDoNotConsumeLimitAndScanContinuesToNewItems() {
        IngestItem done = IngestItem.start(1L, 1L, "done-1");
        done.succeed(IngestStage.STORED, null, Map.of());
        when(itemRepository.findBySourceIdAndExternalId(eq(1L), eq("done-1"))).thenReturn(Optional.of(done));
        StubAdapter adapter = new StubAdapter(
                List.of(
                        new Candidate("done-1", "https://img/d.png", Map.of("title", "Done")),
                        new Candidate("new-1", "https://img/n1.png", Map.of("title", "New 1")),
                        new Candidate("new-2", "https://img/n2.png", Map.of("title", "New 2"))),
                png(1500, 2500), RightsFlags.publicDomain());
        when(registry.require("stub")).thenReturn(adapter);

        IngestPipeline.BatchSummary summary = pipeline.run("stub", "q", 1);

        assertThat(summary.discovered()).isEqualTo(2);
        assertThat(summary.skipped()).isEqualTo(1);
        assertThat(summary.stored()).isEqualTo(1);
        assertThat(savedImages).extracting(Image::getExternalId).containsExactly("new-1");
    }

    @Test
    void processesCandidatesInParallelWithWorkerPool() {
        List<Candidate> candidates = new ArrayList<>();
        for (int i = 1; i <= 4; i++) {
            candidates.add(new Candidate("p-" + i, "https://img/p" + i + ".png", Map.of("title", "P" + i)));
        }
        StubAdapter adapter = new StubAdapter(candidates, png(1500, 2500), RightsFlags.publicDomain());
        // 4 个任务必须同时进入 acquire 才能通过栅栏：串行执行会超时失败，证明批次内并行处理
        adapter.acquireLatch = new CountDownLatch(4);
        when(registry.require("stub")).thenReturn(adapter);
        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            IngestPipeline parallel = new IngestPipeline(registry, sourceRepository, batchRepository,
                    itemRepository, imageRepository, itemProcessor, new IngestWorkerPool(pool), transactions);

            IngestPipeline.BatchSummary summary = parallel.run("stub", "q", 10);

            assertThat(summary.discovered()).isEqualTo(4);
            assertThat(summary.stored()).isEqualTo(4);
            assertThat(summary.failed()).isZero();
            assertThat(savedImages).hasSize(4);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void singleFailedItemDoesNotAbortOtherCandidates() {
        StubAdapter adapter = new StubAdapter(
                List.of(new Candidate("ok-1", "https://img/1.png", Map.of("title", "OK1")),
                        new Candidate("bad-1", "https://img/2.png", Map.of("title", "Bad")),
                        new Candidate("ok-2", "https://img/3.png", Map.of("title", "OK2"))),
                png(1500, 2500), RightsFlags.publicDomain());
        adapter.failExternalIds = Set.of("bad-1");
        when(registry.require("stub")).thenReturn(adapter);

        IngestPipeline.BatchSummary summary = pipeline.run("stub", "q", 10);

        assertThat(summary.stored()).isEqualTo(2);
        assertThat(summary.failed()).isEqualTo(1);
        assertThat(savedImages).extracting(Image::getExternalId).containsExactlyInAnyOrder("ok-1", "ok-2");
        IngestItem failedItem = savedItems.stream()
                .filter(it -> "bad-1".equals(it.getExternalId()) && IngestItem.STATUS_FAILED.equals(it.getStatus()))
                .findFirst().orElseThrow();
        assertThat(failedItem.getLastError()).contains("模拟失败");
    }

    // ------------------------------------------------------------------ helpers

    private static byte[] png(int w, int h) {
        java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_RGB);
        try (java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream()) {
            javax.imageio.ImageIO.write(img, "png", out);
            return out.toByteArray();
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static final class StubAdapter implements IngestAdapter {
        private final List<Candidate> candidates;
        private final byte[] imageBytes;
        private final RightsFlags rights;
        volatile int acquireCalls;
        String failOnAcquire;
        Set<String> failExternalIds = Set.of();
        CountDownLatch acquireLatch;
        boolean autoPublish;
        String categoryHint = "art";

        StubAdapter(List<Candidate> candidates, byte[] imageBytes, RightsFlags rights) {
            this.candidates = candidates;
            this.imageBytes = imageBytes;
            this.rights = rights;
        }

        @Override
        public String sourceKey() {
            return "stub";
        }

        @Override
        public AdapterType adapterType() {
            return AdapterType.API;
        }

        @Override
        public boolean autoPublish() {
            return autoPublish;
        }

        @Override
        public List<Candidate> discover(DiscoverRequest request) {
            return candidates;
        }

        @Override
        public FetchedAsset acquire(Candidate candidate) {
            acquireCalls++;
            if (acquireLatch != null) {
                acquireLatch.countDown();
                try {
                    if (!acquireLatch.await(5, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("并发等待超时");
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("等待被中断");
                }
            }
            if (failOnAcquire != null) {
                throw new IllegalStateException(failOnAcquire);
            }
            if (failExternalIds.contains(candidate.externalId())) {
                throw new IllegalStateException("模拟失败");
            }
            return new FetchedAsset(imageBytes, "image/png", "{\"ok\":true}");
        }

        @Override
        public NormalizedItem normalize(Candidate candidate, FetchedAsset asset) {
            int[] size = sizeOf(asset.bytes());
            return new NormalizedItem("stub", candidate.externalId(),
                    candidate.hints().getOrDefault("title", "Untitled"),
                    candidate.hints().get("author"),
                    candidate.hints().get("sourcePage"),
                    size[0], size[1], "image", "Stub License", "https://license.test",
                    rights, categoryHint, null, null, candidate.ref(), null);
        }
    }

    private static int[] sizeOf(byte[] bytes) {
        try (javax.imageio.stream.ImageInputStream in =
                     javax.imageio.ImageIO.createImageInputStream(new java.io.ByteArrayInputStream(bytes))) {
            java.util.Iterator<javax.imageio.ImageReader> readers = javax.imageio.ImageIO.getImageReaders(in);
            javax.imageio.ImageReader reader = readers.next();
            try {
                reader.setInput(in, true, true);
                return new int[]{reader.getWidth(0), reader.getHeight(0)};
            } finally {
                reader.dispose();
            }
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
