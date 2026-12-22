package com.cycads.app.wallora.content.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 图片派生文件（cms_image_files）：同一张图片的缩略图 / 模糊占位。
 *
 * <p>原图仍存 {@code cms_images.original_key}（详情 / 全屏 / 下载直接用原图）；派生文件与图片是 N:1 关系，
 * 通过 {@code variant}（thumb / blur）+ {@code format} 区分（当前统一 jpeg）。
 * 只存 object key，不存 URL，URL 由存储服务现算。
 */
@Entity
@Table(name = "cms_image_files")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ImageFile {

    /** 列表 / 瀑布流缩略图（最长边 960）。 */
    public static final String VARIANT_THUMB = "thumb";

    /** 极小模糊占位图（最长边 20，原样转成 data URL 下发）。 */
    public static final String VARIANT_BLUR = "blur";

    public static final String FORMAT_JPEG = "jpeg";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "image_id", nullable = false)
    private Long imageId;

    /** thumb | blur */
    @Column(nullable = false, length = 16)
    private String variant;

    @Column(nullable = false)
    private int width;

    @Column(nullable = false)
    private int height;

    /** 编码格式（当前统一 jpeg）。 */
    @Column(nullable = false, length = 8)
    private String format;

    @Column(name = "size_bytes", nullable = false)
    private long sizeBytes;

    /** 派生文件对象存储 key（与图片目录同级，如 .../thumb.jpg）。 */
    @Column(name = "storage_key", nullable = false, length = 255)
    private String storageKey;

    @Column(name = "storage_provider", nullable = false, length = 16)
    private String storageProvider = "local";

    public static ImageFile create(Long imageId, String variant, int width, int height, String format,
                                   long sizeBytes, String storageKey, String storageProvider) {
        ImageFile file = new ImageFile();
        file.imageId = imageId;
        file.variant = variant;
        file.width = width;
        file.height = height;
        file.format = format;
        file.sizeBytes = sizeBytes;
        file.storageKey = storageKey;
        file.storageProvider = storageProvider;
        return file;
    }

    /** 文件丢失后重生成时刷新尺寸与大小（key 与变体不变）。 */
    public void refresh(int width, int height, long sizeBytes, String storageKey, String storageProvider) {
        this.width = width;
        this.height = height;
        this.sizeBytes = sizeBytes;
        this.storageKey = storageKey;
        this.storageProvider = storageProvider;
    }

    /** 缩略图文件名带尺寸版本：从 480 升级到 960 后改用新文件名，避免客户端按路径命中的旧磁盘缓存继续显示低清图。 */
    public static final String THUMB_FILE_NAME = "thumb-960.jpg";

    /**
     * 派生文件 key：与原图同目录。缩略图为 {@code thumb-960.jpg}，模糊占位为 {@code blur.jpg}。
     * 例：{@code images/local-scan/xx/original.png} → {@code images/local-scan/xx/thumb-960.jpg}。
     */
    public static String derivativeKey(String originalKey, String variant) {
        int slash = originalKey == null ? -1 : originalKey.lastIndexOf('/');
        String name = VARIANT_THUMB.equals(variant) ? THUMB_FILE_NAME : variant + ".jpg";
        return slash >= 0 ? originalKey.substring(0, slash + 1) + name : name;
    }
}
