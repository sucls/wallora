package com.cycads.app.wallora.pipeline.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

/**
 * 派生图用原图解码器：优先走 JDK ImageIO（配合 classpath 中的 TwelveMonkeys WebP 插件，
 * 原生支持 JPEG / PNG / GIF / BMP / WebP）；ImageIO 无法解码的格式（如 AVIF）回退调用外部
 * {@code ffmpeg} 转成 PNG 后再读取。
 *
 * <p>ffmpeg 路径与超时分别由 {@code wallora.image.ffmpeg-path}（环境变量
 * {@code WALLORA_IMAGE_FFMPEG}，默认 {@code ffmpeg}）和
 * {@code wallora.image.ffmpeg-timeout-seconds} 配置。未安装 ffmpeg 时仅 AVIF 等格式会失败，
 * 其余格式不受影响。
 */
@Slf4j
@Component
public class ImageDerivativeDecoder {

    private final String ffmpegPath;
    private final long timeoutSeconds;

    public ImageDerivativeDecoder(
            @Value("${wallora.image.ffmpeg-path:ffmpeg}") String ffmpegPath,
            @Value("${wallora.image.ffmpeg-timeout-seconds:30}") long timeoutSeconds) {
        this.ffmpegPath = ffmpegPath == null || ffmpegPath.isBlank() ? "ffmpeg" : ffmpegPath.trim();
        this.timeoutSeconds = timeoutSeconds > 0 ? timeoutSeconds : 30;
    }

    /**
     * 解码原图字节。
     *
     * @param debugKey 日志中用于定位的存储 key
     * @throws IllegalStateException 所有解码方式均失败时抛出
     */
    public BufferedImage decode(byte[] bytes, String debugKey) {
        if (bytes == null || bytes.length == 0) {
            throw new IllegalStateException("读取原图失败（空文件）: " + debugKey);
        }
        try {
            BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(bytes));
            if (decoded != null) {
                return decoded;
            }
        } catch (IOException | RuntimeException e) {
            log.debug("ImageIO 解码失败，尝试 ffmpeg 回退: key={} 原因={}", debugKey, e.getMessage());
        }
        BufferedImage decoded = decodeWithFfmpeg(bytes, debugKey);
        if (decoded != null) {
            return decoded;
        }
        throw new IllegalStateException(
                "无法解码原图（不支持的格式；AVIF 等格式需服务器安装 ffmpeg 或配置 wallora.image.ffmpeg-path）: "
                        + debugKey);
    }

    private BufferedImage decodeWithFfmpeg(byte[] bytes, String debugKey) {
        Path input = null;
        Process process = null;
        try {
            input = Files.createTempFile("wallora-derivative-", ".bin");
            Files.write(input, bytes);
            ProcessBuilder pb = new ProcessBuilder(
                    ffmpegPath,
                    "-hide_banner",
                    "-loglevel", "error",
                    "-nostdin",
                    "-i", input.toAbsolutePath().toString(),
                    "-frames:v", "1",
                    "-f", "image2pipe",
                    "-vcodec", "png",
                    "pipe:1");
            process = pb.start();
            Process proc = process;
            try {
                proc.getOutputStream().close();
            } catch (IOException ignored) {
                // stdin 关闭失败不影响解码
            }
            ByteArrayOutputStream stdout = new ByteArrayOutputStream();
            ByteArrayOutputStream stderr = new ByteArrayOutputStream();
            Thread outReader = new Thread(() -> drain(proc.getInputStream(), stdout), "wallora-ffmpeg-out");
            Thread errReader = new Thread(() -> drain(proc.getErrorStream(), stderr), "wallora-ffmpeg-err");
            outReader.setDaemon(true);
            errReader.setDaemon(true);
            outReader.start();
            errReader.start();
            boolean finished = proc.waitFor(timeoutSeconds, TimeUnit.SECONDS);
            if (!finished) {
                proc.destroyForcibly();
                proc.waitFor(2, TimeUnit.SECONDS);
                log.warn("ffmpeg 解码超时: key={} timeout={}s", debugKey, timeoutSeconds);
                return null;
            }
            outReader.join(1000);
            errReader.join(1000);
            byte[] png = stdout.toByteArray();
            if (proc.exitValue() != 0 || png.length == 0) {
                String errText = stderr.toString(StandardCharsets.UTF_8).replaceAll("\\s+", " ").trim();
                if (errText.length() > 300) {
                    errText = errText.substring(0, 300);
                }
                log.warn("ffmpeg 解码失败: key={} exit={} stderr={}", debugKey, proc.exitValue(), errText);
                return null;
            }
            BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(png));
            if (decoded == null) {
                log.warn("ffmpeg 输出无法解析为图片: key={} bytes={}", debugKey, png.length);
            }
            return decoded;
        } catch (IOException e) {
            log.warn("执行 ffmpeg 解码失败（请确认已安装 ffmpeg 或配置 wallora.image.ffmpeg-path）: key={} 原因={}",
                    debugKey, e.getMessage());
            return null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } finally {
            if (process != null && process.isAlive()) {
                process.destroyForcibly();
            }
            if (input != null) {
                try {
                    Files.deleteIfExists(input);
                } catch (IOException ignored) {
                    // 临时文件清理失败忽略
                }
            }
        }
    }

    private static void drain(InputStream in, ByteArrayOutputStream out) {
        try (InputStream stream = in) {
            stream.transferTo(out);
        } catch (IOException ignored) {
            // 进程被强制结束时流可能异常关闭，忽略
        }
    }
}
