package com.cycads.app.wallora.ingest.support;

import com.drew.imaging.ImageMetadataReader;
import com.drew.lang.GeoLocation;
import com.drew.metadata.Directory;
import com.drew.metadata.Metadata;
import com.drew.metadata.Tag;
import com.drew.metadata.exif.GpsDirectory;
import com.drew.metadata.xmp.XmpDirectory;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 图片固有元信息富化（ADR-009）：真实 MIME、字节数、SHA-256 与 EXIF/IPTC/XMP/ICC 全量目录。
 *
 * <p>原则是「不丢属性、不阻塞入库」：所有目录/标签按 目录名 → 标签名 → 描述 原样收集，
 * 不挑字段；解析失败只把原因写进 {@code image_meta.extractError}，不影响主流程。
 * GPS 坐标与含 GPS 的 XMP 键仅在 {@code includeGps=true} 时输出，默认关闭避免隐私信息默认入库。
 *
 * <p>位于 {@code support} 层（无内部模块依赖），管道在存原图前调用。
 */
public final class ImageMetadataExtractor {

    /**
     * 富化结果。
     *
     * @param contentType 魔数探测的真实 MIME；未识别时回退到调用方声明值或 application/octet-stream
     * @param sizeBytes   原图字节数
     * @param sha256      原图内容 SHA-256（小写十六进制）
     * @param format      探测到的格式（jpeg/png/gif/webp/bmp/avif/heic/unknown）
     * @param metadata    固有元信息（format / directories / xmp / gps / extractError）
     */
    public record AssetInfo(
            String contentType,
            long sizeBytes,
            String sha256,
            String format,
            Map<String, Object> metadata
    ) {
    }

    private static final String UNKNOWN_MIME = "application/octet-stream";

    private ImageMetadataExtractor() {
    }

    public static AssetInfo extract(byte[] bytes, String declaredContentType, boolean includeGps) {
        byte[] safe = bytes == null ? new byte[0] : bytes;
        ImageTypeDetector.Detected detected = ImageTypeDetector.detect(safe);
        String contentType = detected.contentType() != null
                ? detected.contentType()
                : (declaredContentType != null && !declaredContentType.isBlank()
                        ? declaredContentType : UNKNOWN_MIME);
        String format = detected.format();

        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("format", format);
        if (safe.length > 0) {
            readTags(safe, includeGps, metadata);
        }
        return new AssetInfo(contentType, (long) safe.length, sha256Hex(safe), format, metadata);
    }

    private static void readTags(byte[] bytes, boolean includeGps, Map<String, Object> metadata) {
        try (InputStream in = new ByteArrayInputStream(bytes)) {
            Metadata md = ImageMetadataReader.readMetadata(in);
            Map<String, Object> directories = new LinkedHashMap<>();
            for (Directory directory : md.getDirectories()) {
                if (!includeGps && directory instanceof GpsDirectory) {
                    continue;
                }
                Map<String, Object> tags = new LinkedHashMap<>();
                for (Tag tag : directory.getTags()) {
                    String name = sanitizeText(tag.getTagName() == null
                            ? ("tag-" + tag.getTagType()) : tag.getTagName());
                    String value = sanitizeText(tag.getDescription() == null ? "" : tag.getDescription());
                    if (tags.containsKey(name)) {
                        name = name + " (" + tag.getTagType() + ")";
                    }
                    tags.put(name, value);
                }
                if (!tags.isEmpty()) {
                    directories.put(uniqueName(directories, sanitizeText(directory.getName())), tags);
                }
            }
            if (!directories.isEmpty()) {
                metadata.put("directories", directories);
            }
            putXmp(md, includeGps, metadata);
            putGps(md, includeGps, metadata);
        } catch (Exception e) {
            String msg = e.getMessage() == null ? "" : ": " + e.getMessage();
            metadata.put("extractError", sanitizeText(e.getClass().getSimpleName() + msg));
        }
    }

    private static void putXmp(Metadata md, boolean includeGps, Map<String, Object> metadata) {
        XmpDirectory xmp = md.getFirstDirectoryOfType(XmpDirectory.class);
        if (xmp == null) {
            return;
        }
        Map<String, String> props = xmp.getXmpProperties();
        if (props == null || props.isEmpty()) {
            return;
        }
        Map<String, Object> out = new LinkedHashMap<>();
        props.forEach((k, v) -> {
            if (k == null) {
                return;
            }
            if (!includeGps && k.toLowerCase(Locale.ROOT).contains("gps")) {
                return;
            }
            out.put(sanitizeText(k), sanitizeText(v == null ? "" : v));
        });
        if (!out.isEmpty()) {
            metadata.put("xmp", out);
        }
    }

    private static void putGps(Metadata md, boolean includeGps, Map<String, Object> metadata) {
        if (!includeGps) {
            return;
        }
        GpsDirectory gps = md.getFirstDirectoryOfType(GpsDirectory.class);
        GeoLocation loc = gps == null ? null : gps.getGeoLocation();
        if (loc == null) {
            return;
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("latitude", loc.getLatitude());
        out.put("longitude", loc.getLongitude());
        metadata.put("gps", out);
    }

    /**
     * 去掉 NUL 与其他 C0 控制字符（保留 \t \n \r）：PostgreSQL jsonb 不接受 \\u0000 转义，
     * 如 ICC Profile Description 之类的二进制标签里常带 NUL 填充，直接入库会导致整条保存失败。
     */
    static String sanitizeText(String raw) {
        if (raw == null || raw.isEmpty()) {
            return raw;
        }
        StringBuilder sb = null;
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            boolean bad = c == '\u0000' || (c < 0x20 && c != '\t' && c != '\n' && c != '\r');
            if (bad) {
                if (sb == null) {
                    sb = new StringBuilder(raw.length());
                    sb.append(raw, 0, i);
                }
            } else if (sb != null) {
                sb.append(c);
            }
        }
        return sb == null ? raw : sb.toString();
    }

    private static String uniqueName(Map<String, Object> existing, String name) {
        String base = (name == null || name.isBlank()) ? "Directory" : name;
        if (!existing.containsKey(base)) {
            return base;
        }
        int n = 2;
        while (existing.containsKey(base + " #" + n)) {
            n++;
        }
        return base + " #" + n;
    }

    static String sha256Hex(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
