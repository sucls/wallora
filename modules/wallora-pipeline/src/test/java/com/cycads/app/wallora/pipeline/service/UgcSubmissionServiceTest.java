package com.cycads.app.wallora.pipeline.service;

import com.cycads.app.wallora.content.domain.Image;
import com.cycads.app.wallora.content.query.ImageRepository;
import com.cycads.app.wallora.pipeline.domain.ImageSubmission;
import com.cycads.app.wallora.pipeline.query.ImageSubmissionRepository;
import com.cycads.app.wallora.storage.StorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class UgcSubmissionServiceTest {

    private ImageSubmissionRepository submissionRepository;
    private ImageRepository imageRepository;
    private StorageService storageService;
    private ImageDerivativeScheduler derivativeScheduler;
    private UgcSubmissionService service;
    private final Map<Long, ImageSubmission> rows = new LinkedHashMap<>();
    private final Map<Long, Image> imageRows = new LinkedHashMap<>();
    private long nextId = 1;

    @BeforeEach
    void setUp() {
        rows.clear();
        imageRows.clear();
        nextId = 1;
        submissionRepository = mock(ImageSubmissionRepository.class);
        imageRepository = mock(ImageRepository.class);
        storageService = mock(StorageService.class);
        derivativeScheduler = mock(ImageDerivativeScheduler.class);
        when(storageService.provider()).thenReturn("local");
        when(storageService.signedUrl(anyString(), anyLong())).thenReturn("/files/signed.jpg");
        when(submissionRepository.save(any(ImageSubmission.class))).thenAnswer(inv -> {
            ImageSubmission s = inv.getArgument(0);
            if (s.getId() == null) {
                try {
                    var field = ImageSubmission.class.getDeclaredField("id");
                    field.setAccessible(true);
                    field.set(s, nextId++);
                } catch (ReflectiveOperationException e) {
                    throw new IllegalStateException(e);
                }
            }
            rows.put(s.getId(), s);
            return s;
        });
        when(submissionRepository.findById(anyLong())).thenAnswer(inv -> Optional.ofNullable(rows.get(inv.getArgument(0))));
        when(submissionRepository.findByIdAndUserId(anyLong(), anyLong())).thenAnswer(inv ->
                Optional.ofNullable(rows.get(inv.getArgument(0)))
                        .filter(s -> s.getUserId().equals(inv.getArgument(1))));
        when(submissionRepository.countByUserSince(anyLong(), any())).thenAnswer(inv ->
                rows.values().stream().filter(s -> s.getUserId().equals(inv.getArgument(0))).count());
        when(submissionRepository.countActiveByHash(anyLong(), anyString())).thenAnswer(inv ->
                rows.values().stream()
                        .filter(s -> s.getUserId().equals(inv.getArgument(0))
                                && s.isPending() && s.getSha256().equals(inv.getArgument(1)))
                        .count());
        when(imageRepository.save(any(Image.class))).thenAnswer(inv -> {
            Image image = inv.getArgument(0);
            if (image.getId() == null) {
                try {
                    var field = Image.class.getDeclaredField("id");
                    field.setAccessible(true);
                    field.set(image, nextId++);
                } catch (ReflectiveOperationException e) {
                    throw new IllegalStateException(e);
                }
            }
            imageRows.put(image.getId(), image);
            return image;
        });
        when(imageRepository.findById(anyLong())).thenAnswer(inv -> Optional.ofNullable(imageRows.get(inv.getArgument(0))));
        service = new UgcSubmissionService(submissionRepository, imageRepository, storageService,
                derivativeScheduler, new UgcProperties(5, 20 * 1024 * 1024L, 600));
    }

    private static byte[] jpeg(int size) throws Exception {
        BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "jpg", out);
        return out.toByteArray();
    }

    @Test
    void submitStoresPendingAndApprovePublishesImage() throws Exception {
        byte[] bytes = jpeg(600);
        var view = service.submit(new UgcSubmissionService.UploadCommand(3L, "我的投稿", 11L, "原创", bytes));

        assertThat(view.status()).isEqualTo(ImageSubmission.STATUS_PENDING);
        assertThat(view.width()).isEqualTo(600);
        assertThat(view.sha256()).hasSize(64);
        assertThat(view.previewUrl()).isEqualTo("/files/signed.jpg");
        verify(storageService).put(anyString(), any(byte[].class), anyString());

        var approved = service.approve(view.id(), 2L, null, null);
        assertThat(approved.status()).isEqualTo(ImageSubmission.STATUS_APPROVED);
        assertThat(approved.imageId()).isNotNull();
        ArgumentCaptor<Image> captor = ArgumentCaptor.forClass(Image.class);
        verify(imageRepository).save(captor.capture());
        assertThat(captor.getValue().getStatus().name()).isEqualTo("PUBLISHED");
        assertThat(captor.getValue().getRightsFlags()).containsKey("ugcAuthorized");
        service.scheduleDerivatives(view.id());
        verify(derivativeScheduler).schedule(captor.getValue());
    }

    @Test
    void rejectsDuplicateAndQuotaExceeded() throws Exception {
        byte[] bytes = jpeg(600);
        service.submit(new UgcSubmissionService.UploadCommand(3L, "第一张", null, "", bytes));
        assertThatThrownBy(() -> service.submit(new UgcSubmissionService.UploadCommand(3L, "重复", null, "", bytes)))
                .hasMessageContaining("重复上传");

        service = new UgcSubmissionService(submissionRepository, imageRepository, storageService,
                derivativeScheduler, new UgcProperties(1, 20 * 1024 * 1024L, 600));
        service.submit(new UgcSubmissionService.UploadCommand(4L, "今日第一张", null, "", jpeg(601)));
        assertThatThrownBy(() -> service.submit(new UgcSubmissionService.UploadCommand(4L, "超额", null, "", bytes)))
                .hasMessageContaining("今日投稿额度");
    }

    @Test
    void rejectAndRevokeDeleteStoredFile() throws Exception {
        var view = service.submit(new UgcSubmissionService.UploadCommand(3L, "待审", null, "", jpeg(600)));
        var rejected = service.reject(view.id(), "内容不合规", 2L);
        assertThat(rejected.status()).isEqualTo(ImageSubmission.STATUS_REJECTED);
        assertThat(rejected.reviewReason()).isEqualTo("内容不合规");
        verify(storageService).delete(rows.get(view.id()).getOriginalKey());

        var second = service.submit(new UgcSubmissionService.UploadCommand(3L, "第二张", null, "", jpeg(601)));
        var revoked = service.revoke(second.id(), 3L);
        assertThat(revoked.status()).isEqualTo(ImageSubmission.STATUS_REVOKED);
    }

    @Test
    void rejectsInvalidFormatAndTooSmallImage() throws Exception {
        assertThatThrownBy(() -> service.submit(new UgcSubmissionService.UploadCommand(3L, "非图片", null, "", "not-an-image".getBytes())))
                .hasMessageContaining("仅支持");
        assertThatThrownBy(() -> service.submit(new UgcSubmissionService.UploadCommand(3L, "太小", null, "", jpeg(300))))
                .hasMessageContaining("最长边");
    }
}
