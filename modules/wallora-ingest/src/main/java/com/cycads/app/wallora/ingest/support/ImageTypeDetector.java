package com.cycads.app.wallora.ingest.support;

/**
 * 按文件魔数探测图片真实格式与 MIME，不信任 URL 后缀或上游声明的 Content-Type。
 *
 * <p>位于 {@code support} 层（无内部依赖），供 {@link ImageMetadataExtractor} 与管道调用。
 */
public final class ImageTypeDetector {

    /** {@code contentType}/{@code format} 为空表示未识别。 */
    public record Detected(String contentType, String format) {
    }

    private ImageTypeDetector() {
    }

    public static Detected detect(byte[] bytes) {
        if (bytes == null || bytes.length < 12) {
            return new Detected(null, "unknown");
        }
        if (startsWith(bytes, 0, 0xFF, 0xD8, 0xFF)) {
            return new Detected("image/jpeg", "jpeg");
        }
        if (startsWith(bytes, 0, 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)) {
            return new Detected("image/png", "png");
        }
        if (startsWithAscii(bytes, 0, "GIF87a") || startsWithAscii(bytes, 0, "GIF89a")) {
            return new Detected("image/gif", "gif");
        }
        if (startsWithAscii(bytes, 0, "RIFF") && startsWithAscii(bytes, 8, "WEBP")) {
            return new Detected("image/webp", "webp");
        }
        if (startsWithAscii(bytes, 0, "BM")) {
            return new Detected("image/bmp", "bmp");
        }
        if (startsWithAscii(bytes, 4, "ftyp")) {
            String brand = new String(bytes, 8, 4, java.nio.charset.StandardCharsets.US_ASCII).trim();
            if (brand.equals("avif") || brand.equals("avis")) {
                return new Detected("image/avif", "avif");
            }
            if (brand.equals("heic") || brand.equals("heix") || brand.equals("mif1") || brand.equals("msf1")) {
                return new Detected("image/heic", "heic");
            }
        }
        return new Detected(null, "unknown");
    }

    private static boolean startsWith(byte[] bytes, int offset, int... magic) {
        if (bytes.length < offset + magic.length) {
            return false;
        }
        for (int i = 0; i < magic.length; i++) {
            if ((bytes[offset + i] & 0xFF) != magic[i]) {
                return false;
            }
        }
        return true;
    }

    private static boolean startsWithAscii(byte[] bytes, int offset, String ascii) {
        byte[] expected = ascii.getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        if (bytes.length < offset + expected.length) {
            return false;
        }
        for (int i = 0; i < expected.length; i++) {
            if (bytes[offset + i] != expected[i]) {
                return false;
            }
        }
        return true;
    }
}
