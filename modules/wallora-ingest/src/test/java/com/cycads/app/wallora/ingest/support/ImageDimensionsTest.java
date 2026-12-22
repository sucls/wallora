package com.cycads.app.wallora.ingest.support;

import com.cycads.app.wallora.common.error.BusinessException;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ImageDimensionsTest {

    @Test
    void readsJpegPngViaImageIo() throws Exception {
        BufferedImage img = new BufferedImage(32, 24, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        ImageIO.write(img, "png", png);
        assertThat(ImageDimensions.of(png.toByteArray())).isEqualTo(new ImageDimensions.Size(32, 24));

        ByteArrayOutputStream jpg = new ByteArrayOutputStream();
        ImageIO.write(img, "jpg", jpg);
        assertThat(ImageDimensions.of(jpg.toByteArray())).isEqualTo(new ImageDimensions.Size(32, 24));
    }

    @Test
    void readsWebpVp8xHeader() {
        byte[] webp = webpVp8x(640, 1263);
        assertThat(ImageDimensions.of(webp)).isEqualTo(new ImageDimensions.Size(640, 1263));
    }

    @Test
    void readsWebpVp8lAndVp8Headers() {
        assertThat(ImageDimensions.of(webpVp8l(800, 600)))
                .isEqualTo(new ImageDimensions.Size(800, 600));
        assertThat(ImageDimensions.of(webpVp8(320, 240)))
                .isEqualTo(new ImageDimensions.Size(320, 240));
    }

    @Test
    void readsAvifIspeAndPicksLargestCandidate() {
        byte[] avif = avif(640, 1263, true);
        assertThat(ImageDimensions.of(avif)).isEqualTo(new ImageDimensions.Size(640, 1263));

        byte[] plain = avif(872, 640, false);
        assertThat(ImageDimensions.of(plain)).isEqualTo(new ImageDimensions.Size(872, 640));
    }

    @Test
    void rejectsUnknownBytesWithSameMessage() {
        assertThatThrownBy(() -> ImageDimensions.of("not an image".getBytes(StandardCharsets.UTF_8)))
                .isInstanceOf(BusinessException.class)
                .hasMessage("无法识别图片格式");
    }

    // ------------------------------------------------------------------ builders

    private static byte[] webpVp8x(int width, int height) {
        byte[] payload = new byte[10];
        payload[0] = 0;
        putLe24(payload, 4, width - 1);
        putLe24(payload, 7, height - 1);
        return riff("VP8X", payload);
    }

    private static byte[] webpVp8l(int width, int height) {
        byte[] payload = new byte[9];
        payload[0] = 0x2F;
        long bits = (long) (width - 1) | ((long) (height - 1) << 14);
        for (int i = 0; i < 4; i++) {
            payload[1 + i] = (byte) (bits >>> (8 * i));
        }
        return riff("VP8L", payload);
    }

    private static byte[] webpVp8(int width, int height) {
        byte[] payload = new byte[12];
        payload[3] = (byte) 0x9D;
        payload[4] = 0x01;
        payload[5] = 0x2A;
        payload[6] = (byte) (width & 0xFF);
        payload[7] = (byte) ((width >> 8) & 0x3F);
        payload[8] = (byte) (height & 0xFF);
        payload[9] = (byte) ((height >> 8) & 0x3F);
        return riff("VP8 ", payload);
    }

    private static byte[] riff(String fourcc, byte[] payload) {
        int chunkSize = payload.length;
        int padded = chunkSize + (chunkSize & 1);
        int riffSize = 4 + 8 + padded;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        writeAscii(out, "RIFF");
        writeLe32(out, riffSize);
        writeAscii(out, "WEBP");
        writeAscii(out, fourcc);
        writeLe32(out, chunkSize);
        out.writeBytes(payload);
        if ((chunkSize & 1) == 1) {
            out.write(0);
        }
        return out.toByteArray();
    }

    /** 构造 ftyp + meta{iprp{ipco{ispe…}}}；withThumbnail 时额外放一个 100×100 的 ispe。 */
    private static byte[] avif(int width, int height, boolean withThumbnail) {
        ByteArrayOutputStream ispes = new ByteArrayOutputStream();
        if (withThumbnail) {
            ispes.writeBytes(ispe(100, 100));
        }
        ispes.writeBytes(ispe(width, height));
        byte[] ipco = box("ipco", ispes.toByteArray());
        byte[] iprp = box("iprp", ipco);
        byte[] metaPayload = new byte[4 + iprp.length];
        System.arraycopy(iprp, 0, metaPayload, 4, iprp.length);
        byte[] meta = box("meta", metaPayload);

        ByteArrayOutputStream ftypPayload = new ByteArrayOutputStream();
        ftypPayload.writeBytes("avif".getBytes(StandardCharsets.US_ASCII));
        writeLe32(ftypPayload, 0); // minor version
        ftypPayload.writeBytes("avif".getBytes(StandardCharsets.US_ASCII));
        ftypPayload.writeBytes("mif1".getBytes(StandardCharsets.US_ASCII));
        byte[] ftyp = box("ftyp", ftypPayload.toByteArray());

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes(ftyp);
        out.writeBytes(meta);
        return out.toByteArray();
    }

    private static byte[] ispe(int width, int height) {
        ByteArrayOutputStream p = new ByteArrayOutputStream();
        writeLe32(p, 0); // version/flags
        writeBe32(p, width);
        writeBe32(p, height);
        return box("ispe", p.toByteArray());
    }

    private static byte[] box(String type, byte[] payload) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        writeBe32(out, 8 + payload.length);
        writeAscii(out, type);
        out.writeBytes(payload);
        return out.toByteArray();
    }

    private static void putLe24(byte[] buf, int off, int value) {
        buf[off] = (byte) (value & 0xFF);
        buf[off + 1] = (byte) ((value >> 8) & 0xFF);
        buf[off + 2] = (byte) ((value >> 16) & 0xFF);
    }

    private static void writeAscii(ByteArrayOutputStream out, String text) {
        out.writeBytes(text.getBytes(StandardCharsets.US_ASCII));
    }

    private static void writeLe32(ByteArrayOutputStream out, int v) {
        out.write(v & 0xFF);
        out.write((v >> 8) & 0xFF);
        out.write((v >> 16) & 0xFF);
        out.write((v >> 24) & 0xFF);
    }

    private static void writeBe32(ByteArrayOutputStream out, int v) {
        out.write((v >> 24) & 0xFF);
        out.write((v >> 16) & 0xFF);
        out.write((v >> 8) & 0xFF);
        out.write(v & 0xFF);
    }
}
