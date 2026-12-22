package com.cycads.app.wallora.api.content;

import com.cycads.app.wallora.content.service.ImageAssetService;
import com.cycads.app.wallora.storage.StorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Base64;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 把派生文件 key 组装成对外可用的地址（缩略图签名 URL 与模糊占位 data URL）；详情大图直接用原图。
 *
 * <p>派生文件缺失时对应字段为 null（客户端回退原图 / 纯色占位）。
 * 模糊占位是 20px 左右的极小 JPEG，直接内联为 {@code data:image/jpeg;base64,...}，一次列表请求即可全部拿到，
 * 无需额外网络请求；按存储 key 在内存缓存，避免重复读文件与 base64 编码。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ImageAssetUrls {

    private static final long ASSET_URL_TTL_SECONDS = 21_600L;
    private static final String BLUR_MISSING = "";

    private final ImageAssetService imageAssetService;
    private final StorageService storageService;
    private final Map<String, String> blurDataCache = new ConcurrentHashMap<>();

    /** 单张图片可用的派生地址；未生成的字段为 null。 */
    public record Assets(String thumbUrl, String blurDataUrl) {
        public static final Assets EMPTY = new Assets(null, null);
    }

    public Map<Long, Assets> forImages(Collection<Long> imageIds) {
        if (imageIds == null || imageIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, ImageAssetService.ImageAssets> keys = imageAssetService.assetsByImageIds(imageIds);
        if (keys.isEmpty()) {
            return Map.of();
        }
        Map<Long, Assets> out = new HashMap<>(keys.size());
        keys.forEach((id, asset) -> out.put(id, toAssets(asset)));
        return out;
    }

    public Assets forImage(Long imageId) {
        if (imageId == null) {
            return Assets.EMPTY;
        }
        return toAssets(imageAssetService.assets(imageId));
    }

    private Assets toAssets(ImageAssetService.ImageAssets keys) {
        if (keys == null) {
            return Assets.EMPTY;
        }
        String thumbUrl = keys.thumbKey() == null ? null
                : storageService.signedUrl(keys.thumbKey(), ASSET_URL_TTL_SECONDS);
        String blurDataUrl = keys.blurKey() == null ? null : blurData(keys.blurKey());
        return new Assets(thumbUrl, blurDataUrl);
    }

    private String blurData(String key) {
        String cached = blurDataCache.computeIfAbsent(key, this::loadBlurData);
        return cached.isEmpty() ? null : cached;
    }

    private String loadBlurData(String key) {
        try {
            byte[] bytes = storageService.read(key);
            if (bytes == null || bytes.length == 0) {
                return BLUR_MISSING;
            }
            return "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(bytes);
        } catch (RuntimeException e) {
            // S3 等不支持服务端读取的提供方：降级为无模糊占位（客户端用主色占位）
            log.debug("读取模糊占位失败，已跳过: key={} 原因={}", key, e.getMessage());
            return BLUR_MISSING;
        }
    }
}
