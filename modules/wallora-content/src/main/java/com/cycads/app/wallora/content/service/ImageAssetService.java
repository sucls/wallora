package com.cycads.app.wallora.content.service;

import com.cycads.app.wallora.content.domain.ImageFile;
import com.cycads.app.wallora.content.query.ImageFileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 图片派生文件只读查询：给接口层批量取 thumb / blur 的 object key。
 *
 * <p>不依赖存储模块（只返回 key，不签名）；URL 由接入层结合 {@code StorageService} 现算。
 * 列表接口一次批量查询，避免逐图查询造成 N+1。
 */
@Service
@RequiredArgsConstructor
public class ImageAssetService {

    private final ImageFileRepository imageFileRepository;

    /** 同一张图片可用的派生文件 key；缺失的变体为 null。 */
    public record ImageAssets(String thumbKey, String blurKey) {
        public static final ImageAssets EMPTY = new ImageAssets(null, null);
    }

    @Transactional(readOnly = true)
    public Map<Long, ImageAssets> assetsByImageIds(Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return Map.of();
        }
        Set<Long> unique = new HashSet<>(ids);
        List<ImageFile> files = imageFileRepository.findByImageIdIn(unique);
        Map<Long, String> thumbs = new HashMap<>();
        Map<Long, String> blurs = new HashMap<>();
        for (ImageFile file : files) {
            switch (file.getVariant()) {
                case ImageFile.VARIANT_THUMB -> thumbs.put(file.getImageId(), file.getStorageKey());
                case ImageFile.VARIANT_BLUR -> blurs.put(file.getImageId(), file.getStorageKey());
                default -> {
                    // 未知变体忽略，保持向前兼容
                }
            }
        }
        Map<Long, ImageAssets> out = new HashMap<>();
        for (Long id : unique) {
            String thumb = thumbs.get(id);
            String blur = blurs.get(id);
            if (thumb != null || blur != null) {
                out.put(id, new ImageAssets(thumb, blur));
            }
        }
        return out;
    }

    @Transactional(readOnly = true)
    public ImageAssets assets(Long imageId) {
        if (imageId == null) {
            return ImageAssets.EMPTY;
        }
        Map<Long, ImageAssets> map = assetsByImageIds(List.of(imageId));
        return map.getOrDefault(imageId, ImageAssets.EMPTY);
    }
}
