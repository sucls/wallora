package com.cycads.app.wallora.ingest.support;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

class ImageMetadataExtractorTest {

    @Test
    void detectsPngByMagicBytesAndIgnoresWrongDeclaredContentType() {
        byte[] png = png(20, 10);

        ImageMetadataExtractor.AssetInfo info =
                ImageMetadataExtractor.extract(png, "image/jpeg", false);

        assertThat(info.contentType()).isEqualTo("image/png");
        assertThat(info.format()).isEqualTo("png");
        assertThat(info.sizeBytes()).isEqualTo(png.length);
        assertThat(info.sha256()).hasSize(64).matches("[0-9a-f]{64}");
        assertThat(info.sha256()).isEqualTo(ImageMetadataExtractor.extract(png, null, false).sha256());
        assertThat(info.metadata()).containsEntry("format", "png");
    }

    @Test
    void capturesAllExifDirectoriesAndTagsWithoutGpsByDefault() throws Exception {
        byte[] jpeg = jpegWithExif(jpeg(32, 32), "TestCam", "ModelX");

        ImageMetadataExtractor.AssetInfo info = ImageMetadataExtractor.extract(jpeg, null, false);

        assertThat(info.contentType()).isEqualTo("image/jpeg");
        assertThat(info.format()).isEqualTo("jpeg");
        assertThat(info.metadata()).doesNotContainKey("gps");
        String flattened = String.valueOf(info.metadata().get("directories"));
        assertThat(flattened).contains("TestCam").contains("ModelX");
    }

    @Test
    void detectsGifAndWebpMagics() {
        byte[] gif = new byte[16];
        System.arraycopy("GIF89a".getBytes(StandardCharsets.US_ASCII), 0, gif, 0, 6);
        ImageMetadataExtractor.AssetInfo gifInfo = ImageMetadataExtractor.extract(gif, null, false);
        assertThat(gifInfo.contentType()).isEqualTo("image/gif");
        assertThat(gifInfo.format()).isEqualTo("gif");

        byte[] webp = new byte[16];
        System.arraycopy("RIFF".getBytes(StandardCharsets.US_ASCII), 0, webp, 0, 4);
        System.arraycopy("WEBP".getBytes(StandardCharsets.US_ASCII), 0, webp, 8, 4);
        ImageMetadataExtractor.AssetInfo webpInfo = ImageMetadataExtractor.extract(webp, null, false);
        assertThat(webpInfo.contentType()).isEqualTo("image/webp");
        assertThat(webpInfo.format()).isEqualTo("webp");
    }

    @Test
    void unknownFormatFallsBackToDeclaredTypeOrOctetStreamAndNeverThrows() {
        byte[] garbage = "not an image at all, just bytes".getBytes(StandardCharsets.UTF_8);

        ImageMetadataExtractor.AssetInfo fallback = ImageMetadataExtractor.extract(garbage, "image/jpeg", false);
        assertThat(fallback.contentType()).isEqualTo("image/jpeg");
        assertThat(fallback.format()).isEqualTo("unknown");
        assertThat(fallback.metadata()).containsKey("extractError");
        assertThat(fallback.sha256()).hasSize(64);

        ImageMetadataExtractor.AssetInfo empty = ImageMetadataExtractor.extract(new byte[0], null, false);
        assertThat(empty.contentType()).isEqualTo("application/octet-stream");
        assertThat(empty.sizeBytes()).isZero();
        assertThat(empty.sha256())
                .isEqualTo("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855");
    }

    // ------------------------------------------------------------------ helpers

    private static byte[] png(int w, int h) {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        return write(img, "png");
    }

    private static byte[] jpeg(int w, int h) {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        return write(img, "jpg");
    }

    private static byte[] write(BufferedImage img, String format) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            ImageIO.write(img, format, out);
            return out.toByteArray();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** 在 JPEG 的 SOI 后插入最小 EXIF APP1 段（IFD0 只含 Make / Model 两个 ASCII 标签）。 */
    private static byte[] jpegWithExif(byte[] jpeg, String make, String model) {
        byte[] makeBytes = (make + "\0").getBytes(StandardCharsets.US_ASCII);
        byte[] modelBytes = (model + "\0").getBytes(StandardCharsets.US_ASCII);
        int ifdOffset = 8;
        int ifdSize = 2 + 2 * 12 + 4;
        int makeOffset = ifdOffset + ifdSize;
        int modelOffset = makeOffset + makeBytes.length;

        ByteArrayOutputStream tiff = new ByteArrayOutputStream();
        tiff.write('I');
        tiff.write('I');
        le16(tiff, 42);
        le32(tiff, ifdOffset);
        le16(tiff, 2);
        le16(tiff, 0x010F);
        le16(tiff, 2);
        le32(tiff, makeBytes.length);
        le32(tiff, makeOffset);
        le16(tiff, 0x0110);
        le16(tiff, 2);
        le32(tiff, modelBytes.length);
        le32(tiff, modelOffset);
        le32(tiff, 0);
        tiff.write(makeBytes, 0, makeBytes.length);
        tiff.write(modelBytes, 0, modelBytes.length);

        ByteArrayOutputStream payload = new ByteArrayOutputStream();
        payload.write('E');
        payload.write('x');
        payload.write('i');
        payload.write('f');
        payload.write(0);
        payload.write(0);
        payload.write(tiff.toByteArray(), 0, tiff.size());
        byte[] body = payload.toByteArray();
        int segLen = body.length + 2;

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(jpeg, 0, 2);
        out.write(0xFF);
        out.write(0xE1);
        out.write((segLen >> 8) & 0xFF);
        out.write(segLen & 0xFF);
        out.write(body, 0, body.length);
        out.write(jpeg, 2, jpeg.length - 2);
        return out.toByteArray();
    }

    private static void le16(ByteArrayOutputStream out, int v) {
        out.write(v & 0xFF);
        out.write((v >> 8) & 0xFF);
    }

    private static void le32(ByteArrayOutputStream out, int v) {
        out.write(v & 0xFF);
        out.write((v >> 8) & 0xFF);
        out.write((v >> 16) & 0xFF);
        out.write((v >> 24) & 0xFF);
    }
}
