package com.cycads.app.wallora.pipeline.service;

import com.cycads.app.wallora.content.domain.Image;
import com.cycads.app.wallora.content.domain.ImageFile;
import com.cycads.app.wallora.content.query.ImageFileRepository;
import com.cycads.app.wallora.content.query.ImageRepository;
import com.cycads.app.wallora.storage.StorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ImageDerivativeServiceTest {

    private ImageRepository imageRepository;
    private ImageFileRepository imageFileRepository;
    private StorageService storageService;
    private ImageDerivativeService service;

    private final Map<String, byte[]> stored = new HashMap<>();
    private final List<ImageFile> savedFiles = new ArrayList<>();

    @BeforeEach
    void setUp() {
        imageRepository = mock(ImageRepository.class);
        imageFileRepository = mock(ImageFileRepository.class);
        storageService = mock(StorageService.class);

        when(storageService.provider()).thenReturn("local");
        when(storageService.exists(anyString())).thenAnswer(inv -> stored.containsKey(inv.getArgument(0)));
        when(storageService.put(anyString(), any(byte[].class), anyString())).thenAnswer(inv -> {
            String key = inv.getArgument(0);
            stored.put(key, inv.getArgument(1));
            return key;
        });
        when(imageFileRepository.findByImageIdAndVariantAndFormat(anyLong(), anyString(), anyString()))
                .thenReturn(Optional.empty());
        when(imageFileRepository.save(any(ImageFile.class))).thenAnswer(inv -> {
            ImageFile file = inv.getArgument(0);
            savedFiles.add(file);
            return file;
        });
        service = new ImageDerivativeService(imageRepository, imageFileRepository, storageService);
    }

    private static byte[] png(int width, int height) {
        BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        // 填充伪随机噪点，避免纯色 PNG 压缩后比 JPEG 缩略图还小，影响「缩略图应远小于原图」的断言
        java.util.Random random = new java.util.Random(7);
        int[] pixels = new int[width * height];
        for (int i = 0; i < pixels.length; i++) {
            pixels[i] = random.nextInt(0xFFFFFF);
        }
        img.setRGB(0, 0, width, height, pixels, 0, width);
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(img, "png", out);
            return out.toByteArray();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static Image image(long id, String originalKey) {
        Image image = mock(Image.class);
        when(image.getId()).thenReturn(id);
        when(image.getOriginalKey()).thenReturn(originalKey);
        when(image.getDominantColor()).thenReturn("#112233");
        return image;
    }

    @Test
    void generatesThumbAndBlurWithExpectedSizes() throws Exception {
        String originalKey = "images/local-scan/abc/original.png";
        byte[] source = png(1536, 1024);
        when(storageService.read(originalKey)).thenReturn(source);
        Image image = image(42L, originalKey);

        boolean generated = service.ensureForImage(image);

        assertThat(generated).isTrue();
        // 预览档已取消：只生成缩略图与模糊占位，详情/全屏直接使用原图
        assertThat(stored.keySet()).containsExactlyInAnyOrder(
                "images/local-scan/abc/thumb-960.jpg",
                "images/local-scan/abc/blur.jpg");
        assertThat(savedFiles).extracting(ImageFile::getVariant)
                .containsExactlyInAnyOrder(ImageFile.VARIANT_THUMB, ImageFile.VARIANT_BLUR);
        assertThat(savedFiles).allSatisfy(file -> {
            assertThat(file.getImageId()).isEqualTo(42L);
            assertThat(file.getFormat()).isEqualTo(ImageFile.FORMAT_JPEG);
            assertThat(file.getStorageKey()).startsWith("images/local-scan/abc/").endsWith(".jpg");
            assertThat(file.getStorageProvider()).isEqualTo("local");
            assertThat(file.getSizeBytes()).isEqualTo(stored.get(file.getStorageKey()).length);
        });

        BufferedImage thumb = ImageIO.read(new ByteArrayInputStream(stored.get("images/local-scan/abc/thumb-960.jpg")));
        BufferedImage blur = ImageIO.read(new ByteArrayInputStream(stored.get("images/local-scan/abc/blur.jpg")));
        assertThat(Math.max(thumb.getWidth(), thumb.getHeight())).isEqualTo(960);
        assertThat(Math.max(blur.getWidth(), blur.getHeight())).isEqualTo(20);
        // 缩略图体积应远小于原图
        assertThat(stored.get("images/local-scan/abc/thumb-960.jpg").length).isLessThan(source.length);
    }

    @Test
    void doesNotRegenerateWhenFilesAlreadyExist() {
        String originalKey = "images/local-scan/abc/original.png";
        stored.put("images/local-scan/abc/thumb-960.jpg", new byte[]{1});
        stored.put("images/local-scan/abc/blur.jpg", new byte[]{1});
        when(imageFileRepository.findByImageIdAndVariantAndFormat(eq(42L), eq(ImageFile.VARIANT_THUMB), eq("jpeg")))
                .thenReturn(Optional.of(ImageFile.create(42L, ImageFile.VARIANT_THUMB, 960, 640, "jpeg", 1,
                        "images/local-scan/abc/thumb-960.jpg", "local")));
        when(imageFileRepository.findByImageIdAndVariantAndFormat(eq(42L), eq(ImageFile.VARIANT_BLUR), eq("jpeg")))
                .thenReturn(Optional.of(ImageFile.create(42L, ImageFile.VARIANT_BLUR, 20, 13, "jpeg", 1,
                        "images/local-scan/abc/blur.jpg", "local")));
        Image image = image(42L, originalKey);

        boolean generated = service.ensureForImage(image);

        assertThat(generated).isFalse();
        verify(storageService, never()).read(anyString());
        verify(storageService, never()).put(anyString(), any(byte[].class), anyString());
    }

    @Test
    void forceBackfillRegeneratesLegacyThumbAndDeletesOldFile() {
        String originalKey = "images/local-scan/abc/original.png";
        stored.put("images/local-scan/abc/thumb.jpg", new byte[]{1});
        when(storageService.read(originalKey)).thenReturn(png(1536, 1024));
        when(imageFileRepository.findByImageIdAndVariantAndFormat(eq(42L), eq(ImageFile.VARIANT_THUMB), eq("jpeg")))
                .thenReturn(Optional.of(ImageFile.create(42L, ImageFile.VARIANT_THUMB, 480, 320, "jpeg", 1,
                        "images/local-scan/abc/thumb.jpg", "local")));
        Image image = image(42L, originalKey);

        boolean generated = service.ensureForImage(image, true);

        assertThat(generated).isTrue();
        assertThat(stored).containsKey("images/local-scan/abc/thumb-960.jpg");
        verify(storageService).delete("images/local-scan/abc/thumb.jpg");
        assertThat(savedFiles).anySatisfy(file -> {
            if (ImageFile.VARIANT_THUMB.equals(file.getVariant())) {
                assertThat(file.getStorageKey()).isEqualTo("images/local-scan/abc/thumb-960.jpg");
            }
        });
    }

    @Test
    void backfillIsolatesSingleImageFailures() {
        Image good = image(1L, "images/src/good/original.png");
        Image bad = image(2L, "images/src/bad/original.png");
        when(storageService.read("images/src/good/original.png")).thenReturn(png(800, 600));
        when(imageRepository.findAll()).thenReturn(List.of(good, bad));

        ImageDerivativeService.BackfillResult result = service.backfillAll();

        assertThat(result.images()).isEqualTo(2);
        assertThat(result.generated()).isEqualTo(1);
        assertThat(result.failed()).isEqualTo(1);
        assertThat(result.skipped()).isZero();
        assertThat(savedFiles).hasSize(2);
        // 800x600 小于缩略图 960 上限：不放大，保持原尺寸
        BufferedImage thumb;
        try {
            thumb = ImageIO.read(new ByteArrayInputStream(stored.get("images/src/good/thumb-960.jpg")));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        assertThat(thumb.getWidth()).isEqualTo(800);
        assertThat(thumb.getHeight()).isEqualTo(600);
    }

    /** 80x60 红色 WebP（有损）。 */
    private static final String WEBP_BASE64 =
            "UklGRlIAAABXRUJQVlA4IEYAAADwAwCdASpQADwAPp1Oo02lpCMiIagAsBOJaQB2AAAbZ70kCBAgQICQAP7uQx//xbSOhTIf//tLP/qWf/Us/zTEhy4QAAAA";

    /** 80x60 红色 AVIF。 */
    private static final String AVIF_BASE64 =
            "AAAAIGZ0eXBhdmlmAAAAAGF2aWZtaWYxbWlhZk1BMUIAAAD5bWV0YQAAAAAAAAAvaGRscgAAAAAAAAAAcGljdAAAAAAAAAAAAAAAAFBpY3R1cmVIYW5kbGVyAAAAAA5waXRtAAAAAAABAAAAHmlsb2MAAAAARAAAAQABAAAAAQAAASEAAAAdAAAAKGlpbmYAAAAAAAEAAAAaaW5mZQIAAAAAAQAAYXYwMUNvbG9yAAAAAGppcHJwAAAAS2lwY28AAAAUaXNwZQAAAAAAAABQAAAAPAAAABBwaXhpAAAAAAMICAgAAAAMYXYxQ4EADAAAAAATY29scm5jbHgAAgACAAIAAAAAF2lwbWEAAAAAAAAAAQABBAECgwQAAAAlbWRhdAoGGBln9tgEMhMWQAAALAAAIAHFfCRI2UOFrdSQ";

    private static boolean ffmpegAvailable() {
        try {
            Process p = new ProcessBuilder("ffmpeg", "-version").redirectErrorStream(true).start();
            p.getInputStream().readAllBytes();
            return p.waitFor(5, TimeUnit.SECONDS) && p.exitValue() == 0;
        } catch (Exception e) {
            return false;
        }
    }

    @Test
    void generatesDerivativesForWebpOriginal() throws Exception {
        String originalKey = "images/chrome-push/xyz/original.webp";
        when(storageService.read(originalKey)).thenReturn(Base64.getDecoder().decode(WEBP_BASE64));
        Image image = image(43L, originalKey);

        boolean generated = service.ensureForImage(image);

        assertThat(generated).isTrue();
        assertThat(stored.keySet()).containsExactlyInAnyOrder(
                "images/chrome-push/xyz/thumb-960.jpg",
                "images/chrome-push/xyz/blur.jpg");
        BufferedImage thumb = ImageIO.read(
                new ByteArrayInputStream(stored.get("images/chrome-push/xyz/thumb-960.jpg")));
        BufferedImage blur = ImageIO.read(
                new ByteArrayInputStream(stored.get("images/chrome-push/xyz/blur.jpg")));
        assertThat(thumb.getWidth()).isEqualTo(80);
        assertThat(thumb.getHeight()).isEqualTo(60);
        assertThat(blur.getWidth()).isEqualTo(20);
        assertThat(blur.getHeight()).isEqualTo(15);
    }

    @Test
    void generatesDerivativesForAvifOriginalWhenFfmpegAvailable() throws Exception {
        assumeTrue(ffmpegAvailable(), "本机未安装 ffmpeg，跳过 AVIF 派生图测试");
        String originalKey = "images/chrome-push/xyz/original.avif";
        when(storageService.read(originalKey)).thenReturn(Base64.getDecoder().decode(AVIF_BASE64));
        Image image = image(44L, originalKey);

        boolean generated = service.ensureForImage(image);

        assertThat(generated).isTrue();
        assertThat(stored.keySet()).containsExactlyInAnyOrder(
                "images/chrome-push/xyz/thumb-960.jpg",
                "images/chrome-push/xyz/blur.jpg");
        BufferedImage thumb = ImageIO.read(
                new ByteArrayInputStream(stored.get("images/chrome-push/xyz/thumb-960.jpg")));
        assertThat(thumb.getWidth()).isEqualTo(80);
        assertThat(thumb.getHeight()).isEqualTo(60);
    }
}
