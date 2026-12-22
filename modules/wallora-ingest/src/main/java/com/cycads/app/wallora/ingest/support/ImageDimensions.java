package com.cycads.app.wallora.ingest.support;

import com.cycads.app.wallora.ingest.error.IngestException;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

/**
 * 从图片字节读取宽高（只读文件头，不整图解码）。站点列表页通常拿不到尺寸，
 * 必须在 normalize 前解析，否则 {@code Image.create} 的尺寸校验无法通过。
 *
 * <p>优先走 JDK ImageIO（JPEG / PNG / GIF / BMP）；JDK 17 的 ImageIO 不支持 WebP 与 AVIF/HEIC，
 * 因此对这两种格式提供轻量头部解析（ADR-009）：WebP 支持 VP8X / VP8L / VP8；AVIF/HEIC 解析
 * ISO BMFF 的 {@code ispe} 盒并取面积最大的项。顺带这也解开了 QQ 频道等 CDN 默认返回 AVIF 的入库阻塞。
 */
public final class ImageDimensions {

    public record Size(int width, int height) {
    }

    private static final Set<String> AVIF_BRANDS = Set.of("avif", "avis", "heic", "heix", "mif1", "msf1");
    private static final Set<String> ISO_BMFF_CONTAINERS = Set.of("iprp", "ipco");

    private ImageDimensions() {
    }

    public static Size of(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            throw IngestException.illegalArgument("图片字节为空");
        }
        Size size = readWithImageIo(bytes);
        if (size != null) {
            return size;
        }
        size = webpSize(bytes);
        if (size != null) {
            return size;
        }
        size = isoBmffImageSize(bytes);
        if (size != null) {
            return size;
        }
        throw IngestException.illegalArgument("无法识别图片格式");
    }

    private static Size readWithImageIo(byte[] bytes) {
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            if (in == null) {
                return null;
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) {
                return null;
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(in, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                return width > 0 && height > 0 ? new Size(width, height) : null;
            } finally {
                reader.dispose();
            }
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    // ------------------------------------------------------------------ WebP

    private static Size webpSize(byte[] b) {
        if (b.length < 20 || !ascii(b, 0, "RIFF") || !ascii(b, 8, "WEBP")) {
            return null;
        }
        int pos = 12;
        while (pos + 8 <= b.length) {
            String type = fourcc(b, pos);
            long size = le32(b, pos + 4);
            int data = pos + 8;
            if (size < 0 || data + size > b.length) {
                size = Math.max(0, b.length - data);
            }
            Size found = null;
            if ("VP8X".equals(type) && size >= 10) {
                found = new Size(1 + le24(b, data + 4), 1 + le24(b, data + 7));
            } else if ("VP8L".equals(type) && size >= 5 && (b[data] & 0xFF) == 0x2F) {
                long bits = le32(b, data + 1);
                found = new Size((int) (bits & 0x3FFF) + 1, (int) ((bits >>> 14) & 0x3FFF) + 1);
            } else if ("VP8 ".equals(type) && size >= 10
                    && (b[data + 3] & 0xFF) == 0x9D
                    && (b[data + 4] & 0xFF) == 0x01
                    && (b[data + 5] & 0xFF) == 0x2A) {
                found = new Size(le16(b, data + 6) & 0x3FFF, le16(b, data + 8) & 0x3FFF);
            }
            if (found != null && found.width() > 0 && found.height() > 0) {
                return found;
            }
            long next = data + size + (size & 1);
            if (next <= pos || next > b.length) {
                break;
            }
            pos = (int) next;
        }
        return null;
    }

    // ------------------------------------------------------------------ AVIF / HEIC（ISO BMFF）

    private static Size isoBmffImageSize(byte[] b) {
        if (b.length < 16 || !ascii(b, 4, "ftyp")) {
            return null;
        }
        if (!AVIF_BRANDS.contains(fourcc(b, 8))) {
            return null;
        }
        List<Size> sizes = new ArrayList<>();
        collectIsoBmffSizes(b, 0, b.length, sizes, 0);
        return sizes.stream()
                .max(Comparator.comparingLong(s -> (long) s.width() * s.height()))
                .orElse(null);
    }

    private static void collectIsoBmffSizes(byte[] b, int start, int end, List<Size> out, int depth) {
        if (depth > 8) {
            return;
        }
        int pos = start;
        while (pos + 8 <= end) {
            long size = be32(b, pos);
            String type = fourcc(b, pos + 4);
            int header = 8;
            if (size == 1) {
                if (pos + 16 > end) {
                    return;
                }
                long hi = be32(b, pos + 8);
                if (hi != 0) {
                    return;
                }
                size = be32(b, pos + 12);
                header = 16;
            } else if (size == 0) {
                size = end - pos;
            }
            if (size < header || pos + size > end) {
                return;
            }
            int payloadStart = pos + header;
            int payloadEnd = (int) (pos + size);
            if ("ispe".equals(type)) {
                if (payloadEnd - payloadStart >= 12) {
                    long width = be32(b, payloadStart + 4);
                    long height = be32(b, payloadStart + 8);
                    if (width > 0 && height > 0 && width <= Integer.MAX_VALUE && height <= Integer.MAX_VALUE) {
                        out.add(new Size((int) width, (int) height));
                    }
                }
            } else if ("meta".equals(type)) {
                // meta 是 FullBox：先跳过 version/flags 4 字节
                collectIsoBmffSizes(b, payloadStart + 4, payloadEnd, out, depth + 1);
            } else if (ISO_BMFF_CONTAINERS.contains(type)) {
                collectIsoBmffSizes(b, payloadStart, payloadEnd, out, depth + 1);
            }
            pos = payloadEnd;
        }
    }

    // ------------------------------------------------------------------ 字节工具

    private static boolean ascii(byte[] b, int off, String text) {
        if (off < 0 || b.length < off + text.length()) {
            return false;
        }
        for (int i = 0; i < text.length(); i++) {
            if (b[off + i] != (byte) text.charAt(i)) {
                return false;
            }
        }
        return true;
    }

    private static String fourcc(byte[] b, int off) {
        return new String(b, off, 4, StandardCharsets.US_ASCII);
    }

    private static int le16(byte[] b, int off) {
        return (b[off] & 0xFF) | ((b[off + 1] & 0xFF) << 8);
    }

    private static int le24(byte[] b, int off) {
        return (b[off] & 0xFF) | ((b[off + 1] & 0xFF) << 8) | ((b[off + 2] & 0xFF) << 16);
    }

    private static long le32(byte[] b, int off) {
        return (b[off] & 0xFFL)
                | ((b[off + 1] & 0xFFL) << 8)
                | ((b[off + 2] & 0xFFL) << 16)
                | ((b[off + 3] & 0xFFL) << 24);
    }

    private static long be32(byte[] b, int off) {
        return ((b[off] & 0xFFL) << 24)
                | ((b[off + 1] & 0xFFL) << 16)
                | ((b[off + 2] & 0xFFL) << 8)
                | (b[off + 3] & 0xFFL);
    }
}
