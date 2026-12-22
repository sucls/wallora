package com.cycads.app.wallora.pipeline.service;

import com.cycads.app.wallora.content.domain.Image;
import com.cycads.app.wallora.content.domain.ImageFile;
import com.cycads.app.wallora.content.query.ImageFileRepository;
import com.cycads.app.wallora.content.query.ImageRepository;
import com.cycads.app.wallora.storage.StorageService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * 图片派生服务：为图片生成派生文件（写入对象存储并登记 {@code cms_image_files}）。
 *
 * <ul>
 *   <li>{@code thumb}：最长边 960px，JPEG q≈0.78 —— 列表 / 瀑布流 / 首页精选条（高分屏下也不发虚）；</li>
 *   <li>{@code blur}：最长边 20px，JPEG q≈0.45 —— 极小体积的模糊占位（接口内联为 data URL）。</li>
 * </ul>
 *
 * <p>详情 / 全屏 / 下载直接使用原图（原图均值约 300KB，不再单独生成 1280 预览图档）。
 * 原图 key 不变，派生文件与原图同目录（{@code thumb-960.jpg / blur.jpg}），幂等可重跑：
 * 已登记且文件存在直接跳过，文件缺失时重新生成并刷新记录；{@code force=true} 时强制重生并清理旧 key 文件。
 * 单张失败只记日志，不影响入库主流程。
 * 存储提供方不支持服务端读取（如直连 S3）时抛错，由调用方降级为「无派生图，接口返回空字段」。
 */
@Slf4j
@Service
public class ImageDerivativeService {

    private static final int THUMB_MAX_SIDE = 960;
    private static final int BLUR_MAX_SIDE = 20;
    private static final float THUMB_QUALITY = 0.78f;
    private static final float BLUR_QUALITY = 0.45f;
    private static final int DEFAULT_BG_RGB = 0xFFFFFF;

    private final ImageRepository imageRepository;
    private final ImageFileRepository imageFileRepository;
    private final StorageService storageService;
    private final ImageDerivativeDecoder imageDecoder;

    @Autowired
    public ImageDerivativeService(ImageRepository imageRepository,
                                  ImageFileRepository imageFileRepository,
                                  StorageService storageService,
                                  ImageDerivativeDecoder imageDecoder) {
        this.imageRepository = imageRepository;
        this.imageFileRepository = imageFileRepository;
        this.storageService = storageService;
        this.imageDecoder = imageDecoder;
    }

    /** 测试/非 Spring 装配：默认使用系统 PATH 里的 ffmpeg。 */
    public ImageDerivativeService(ImageRepository imageRepository,
                                  ImageFileRepository imageFileRepository,
                                  StorageService storageService) {
        this(imageRepository, imageFileRepository, storageService,
                new ImageDerivativeDecoder("ffmpeg", 30));
    }

    private record Spec(String variant, int maxSide, float quality) {
    }

    /**
     * 生成顺序按目标尺寸从大到小：先出缩略图，模糊占位再从缩略图继续缩小，
     * 避免每档都从原图独立做一次逐级折半（原实现每档各跑一遍整图缩放）。
     */
    private static final List<Spec> SPECS = List.of(
            new Spec(ImageFile.VARIANT_THUMB, THUMB_MAX_SIDE, THUMB_QUALITY),
            new Spec(ImageFile.VARIANT_BLUR, BLUR_MAX_SIDE, BLUR_QUALITY));

    /** 回填结果：扫描图片数 / 本次新生成图片数 / 已是最新跳过数 / 失败数。 */
    public record BackfillResult(int images, int generated, int skipped, int failed) {
    }

    /**
     * 为单张图片补齐缺失的派生文件；返回是否实际生成了文件。
     * 失败时抛出运行时异常，由入库管道捕获降级或回填接口计入 failed。
     */
    public boolean ensureForImage(Image image) {
        return ensureForImage(image, false);
    }

    /**
     * 为单张图片补齐派生文件。
     *
     * @param force true 时忽略已存在文件强制重新生成（用于升级缩略图规格后回填），并删除旧 key 的遗留文件
     */
    public boolean ensureForImage(Image image, boolean force) {
        if (image == null || image.getId() == null
                || image.getOriginalKey() == null || image.getOriginalKey().isBlank()) {
            return false;
        }
        Long imageId = image.getId();
        String originalKey = image.getOriginalKey();
        int background = parseHexColor(image.getDominantColor());

        BufferedImage source = null;
        BufferedImage derivedBase = null;
        boolean generated = false;
        for (Spec spec : SPECS) {
            Optional<ImageFile> existing = imageFileRepository
                    .findByImageIdAndVariantAndFormat(imageId, spec.variant(), ImageFile.FORMAT_JPEG);
            String key = ImageFile.derivativeKey(originalKey, spec.variant());
            String previousKey = existing.map(ImageFile::getStorageKey).orElse(null);
            if (!force && existing.isPresent() && storageService.exists(previousKey)) {
                continue;
            }
            BufferedImage base;
            if (derivedBase != null) {
                base = derivedBase;
            } else {
                if (source == null) {
                    source = readOriginal(originalKey);
                }
                base = source;
            }
            BufferedImage scaled = downscale(base, spec.maxSide(), background);
            derivedBase = scaled;
            byte[] jpeg = encodeJpeg(scaled, spec.quality());
            storageService.put(key, jpeg, "image/jpeg");
            if (previousKey != null && !previousKey.equals(key)) {
                try {
                    storageService.delete(previousKey);
                } catch (RuntimeException e) {
                    log.warn("清理旧派生文件失败: imageId={} key={} 原因={}", imageId, previousKey, e.getMessage());
                }
            }
            ImageFile file = existing.orElse(null);
            if (file != null) {
                file.refresh(scaled.getWidth(), scaled.getHeight(), jpeg.length, key, storageService.provider());
                imageFileRepository.save(file);
            } else {
                imageFileRepository.save(ImageFile.create(imageId, spec.variant(),
                        scaled.getWidth(), scaled.getHeight(), ImageFile.FORMAT_JPEG,
                        jpeg.length, key, storageService.provider()));
            }
            generated = true;
        }
        return generated;
    }

    /** 扫描全部图片并补齐派生文件（幂等，可重复调用）。 */
    public BackfillResult backfillAll() {
        return backfillAll(false);
    }

    /** 扫描全部图片并补齐派生文件；{@code force=true} 时按最新规格全量重生成并清理旧文件。 */
    public BackfillResult backfillAll(boolean force) {
        List<Image> images = imageRepository.findAll();
        int generated = 0;
        int skipped = 0;
        int failed = 0;
        for (Image image : images) {
            try {
                if (ensureForImage(image, force)) {
                    generated++;
                } else {
                    skipped++;
                }
            } catch (RuntimeException e) {
                failed++;
                log.warn("生成派生图失败: imageId={} 原因={}", image.getId(), e.getMessage());
            }
        }
        log.info("派生图回填完成: images={} generated={} skipped={} failed={}",
                images.size(), generated, skipped, failed);
        return new BackfillResult(images.size(), generated, skipped, failed);
    }

    private BufferedImage readOriginal(String originalKey) {
        byte[] bytes = storageService.read(originalKey);
        if (bytes == null || bytes.length == 0) {
            throw new IllegalStateException("读取原图失败（空文件）: " + originalKey);
        }
        return imageDecoder.decode(bytes, originalKey);
    }

    /** 逐级折半缩小到目标边长（避免一次缩放过小产生锯齿），不足目标边长时保持原尺寸。 */
    private static BufferedImage downscale(BufferedImage source, int maxSide, int background) {
        BufferedImage current = source;
        int max = Math.max(source.getWidth(), source.getHeight());
        while (max > maxSide * 2) {
            int nw = Math.max(1, current.getWidth() / 2);
            int nh = Math.max(1, current.getHeight() / 2);
            current = draw(current, nw, nh, background);
            max = Math.max(nw, nh);
        }
        double scale = Math.min(1.0, (double) maxSide / Math.max(current.getWidth(), current.getHeight()));
        int tw = Math.max(1, (int) Math.round(current.getWidth() * scale));
        int th = Math.max(1, (int) Math.round(current.getHeight() * scale));
        if (current == source && tw == source.getWidth() && th == source.getHeight()) {
            return draw(source, tw, th, background);
        }
        return draw(current, tw, th, background);
    }

    private static BufferedImage draw(BufferedImage src, int width, int height, int background) {
        BufferedImage dst = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = dst.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(new Color(background));
            g.fillRect(0, 0, width, height);
            g.drawImage(src, 0, 0, width, height, null);
        } finally {
            g.dispose();
        }
        return dst;
    }

    private static byte[] encodeJpeg(BufferedImage image, float quality) {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        ImageWriteParam param = writer.getDefaultWriteParam();
        if (param.canWriteCompressed()) {
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(quality);
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ImageOutputStream ios = ImageIO.createImageOutputStream(out)) {
            writer.setOutput(ios);
            writer.write(null, new IIOImage(image, null, null), param);
        } catch (IOException e) {
            throw new IllegalStateException("编码派生图失败: " + e.getMessage(), e);
        } finally {
            writer.dispose();
        }
        return out.toByteArray();
    }

    private static int parseHexColor(String raw) {
        if (raw == null) {
            return DEFAULT_BG_RGB;
        }
        String hex = raw.trim();
        if (hex.startsWith("#")) {
            hex = hex.substring(1);
        }
        if (hex.length() == 3) {
            hex = "" + hex.charAt(0) + hex.charAt(0) + hex.charAt(1) + hex.charAt(1) + hex.charAt(2) + hex.charAt(2);
        }
        if (hex.length() != 6) {
            return DEFAULT_BG_RGB;
        }
        try {
            return Integer.parseInt(hex.toLowerCase(Locale.ROOT), 16) & 0xFFFFFF;
        } catch (NumberFormatException e) {
            return DEFAULT_BG_RGB;
        }
    }
}
