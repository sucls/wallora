package com.cycads.app.wallora.pipeline.service;

import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.util.Base64;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class ImageDerivativeDecoderTest {

    /** 80x60 红色 WebP（有损）。 */
    private static final String WEBP_BASE64 =
            "UklGRlIAAABXRUJQVlA4IEYAAADwAwCdASpQADwAPp1Oo02lpCMiIagAsBOJaQB2AAAbZ70kCBAgQICQAP7uQx//xbSOhTIf//tLP/qWf/Us/zTEhy4QAAAA";

    /** 80x60 红色 AVIF。 */
    private static final String AVIF_BASE64 =
            "AAAAIGZ0eXBhdmlmAAAAAGF2aWZtaWYxbWlhZk1BMUIAAAD5bWV0YQAAAAAAAAAvaGRscgAAAAAAAAAAcGljdAAAAAAAAAAAAAAAAFBpY3R1cmVIYW5kbGVyAAAAAA5waXRtAAAAAAABAAAAHmlsb2MAAAAARAAAAQABAAAAAQAAASEAAAAdAAAAKGlpbmYAAAAAAAEAAAAaaW5mZQIAAAAAAQAAYXYwMUNvbG9yAAAAAGppcHJwAAAAS2lwY28AAAAUaXNwZQAAAAAAAABQAAAAPAAAABBwaXhpAAAAAAMICAgAAAAMYXYxQ4EADAAAAAATY29scm5jbHgAAgACAAIAAAAAF2lwbWEAAAAAAAAAAQABBAECgwQAAAAlbWRhdAoGGBln9tgEMhMWQAAALAAAIAHFfCRI2UOFrdSQ";

    private static byte[] bytes(String base64) {
        return Base64.getDecoder().decode(base64);
    }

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
    void decodesWebpThroughImageIOPlugin() {
        ImageDerivativeDecoder decoder = new ImageDerivativeDecoder("definitely-no-such-ffmpeg", 5);

        BufferedImage image = decoder.decode(bytes(WEBP_BASE64), "images/test/original.webp");

        assertThat(image.getWidth()).isEqualTo(80);
        assertThat(image.getHeight()).isEqualTo(60);
    }

    @Test
    void decodesAvifByFfmpegFallback() {
        assumeTrue(ffmpegAvailable(), "本机未安装 ffmpeg，跳过 AVIF 解码测试");
        ImageDerivativeDecoder decoder = new ImageDerivativeDecoder("ffmpeg", 30);

        BufferedImage image = decoder.decode(bytes(AVIF_BASE64), "images/test/original.avif");

        assertThat(image.getWidth()).isEqualTo(80);
        assertThat(image.getHeight()).isEqualTo(60);
    }

    @Test
    void failsWithClearMessageWhenAvifAndFfmpegMissing() {
        ImageDerivativeDecoder decoder = new ImageDerivativeDecoder("definitely-no-such-ffmpeg", 5);

        assertThatThrownBy(() -> decoder.decode(bytes(AVIF_BASE64), "images/test/original.avif"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("无法解码原图")
                .hasMessageContaining("ffmpeg");
    }
}
