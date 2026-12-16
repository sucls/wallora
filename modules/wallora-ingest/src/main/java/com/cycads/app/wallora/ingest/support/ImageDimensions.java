package com.cycads.app.wallora.ingest.support;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Iterator;

/**
 * 从图片字节读取宽高（只读文件头，不整图解码）。站点列表页通常拿不到尺寸，
 * 必须在 normalize 前解析，否则 {@code Image.create} 的尺寸校验无法通过。
 */
public final class ImageDimensions {

    public record Size(int width, int height) {
    }

    private ImageDimensions() {
    }

    public static Size of(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            throw new IllegalArgumentException("图片字节为空");
        }
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            if (in == null) {
                throw new IllegalArgumentException("无法创建图片输入流");
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) {
                throw new IllegalArgumentException("无法识别图片格式");
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(in, true, true);
                return new Size(reader.getWidth(0), reader.getHeight(0));
            } finally {
                reader.dispose();
            }
        } catch (IOException e) {
            throw new IllegalArgumentException("解析图片尺寸失败", e);
        }
    }
}
