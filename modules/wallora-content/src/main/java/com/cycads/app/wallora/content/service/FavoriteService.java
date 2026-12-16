package com.cycads.app.wallora.content.service;

import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.common.error.ErrorCode;
import com.cycads.app.wallora.content.domain.Favorite;
import com.cycads.app.wallora.content.domain.Image;
import com.cycads.app.wallora.content.domain.ImageStatus;
import com.cycads.app.wallora.content.domain.ImageVisibility;
import com.cycads.app.wallora.content.query.FavoriteCard;
import com.cycads.app.wallora.content.query.FavoriteRepository;
import com.cycads.app.wallora.content.query.ImageRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 收藏服务：只允许收藏「已上架且公开」的图片；重复收藏幂等。
 *
 * <p>浏览、查看大图、下载原图均不需要登录；收藏、收藏列表属于账号能力，由接入层从令牌取 userId。
 */
@Service
@RequiredArgsConstructor
public class FavoriteService {

    private static final int MIN_SIZE = 1;
    private static final int MAX_SIZE = 60;
    private static final int DEFAULT_SIZE = 24;

    private final FavoriteRepository favoriteRepository;
    private final ImageRepository imageRepository;

    @Transactional
    public void add(Long userId, Long imageId) {
        requirePublishedPublic(imageId);
        if (favoriteRepository.existsByUserIdAndImageId(userId, imageId)) {
            return;
        }
        favoriteRepository.save(Favorite.create(userId, imageId));
    }

    @Transactional
    public void remove(Long userId, Long imageId) {
        favoriteRepository.deleteByUserIdAndImageId(userId, imageId);
    }

    @Transactional(readOnly = true)
    public List<Long> ids(Long userId) {
        return favoriteRepository.findImageIdsByUserId(userId);
    }

    @Transactional(readOnly = true)
    public FavoritePage page(Long userId, String cursor, int size) {
        int effectiveSize = size <= 0 ? DEFAULT_SIZE : Math.min(Math.max(size, MIN_SIZE), MAX_SIZE);
        long lastId = parseCursor(cursor);

        List<FavoriteCard> rows = favoriteRepository.findPageByUser(userId, lastId, effectiveSize + 1);
        boolean hasMore = rows.size() > effectiveSize;
        List<FavoriteCard> pageRows = hasMore ? rows.subList(0, effectiveSize) : rows;
        String next = hasMore && !pageRows.isEmpty()
                ? String.valueOf(pageRows.get(pageRows.size() - 1).getFavoriteId())
                : null;
        List<ImageSummary> items = pageRows.stream().map(ImageSummary::from).toList();
        return new FavoritePage(items, next, hasMore);
    }

    private void requirePublishedPublic(Long imageId) {
        Image image = imageRepository.findById(imageId)
                .filter(i -> i.getStatus() == ImageStatus.PUBLISHED && i.getVisibility() == ImageVisibility.PUBLIC)
                .orElseThrow(() -> new BusinessException(ErrorCode.CONTENT_NOT_PUBLISHED));
        if (!image.isDistributable()) {
            throw new BusinessException(ErrorCode.CONTENT_NOT_PUBLISHED);
        }
    }

    private long parseCursor(String cursor) {
        if (cursor == null || cursor.isBlank()) {
            return Long.MAX_VALUE;
        }
        try {
            long value = Long.parseLong(cursor.trim());
            if (value <= 0) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "游标必须为正整数");
            }
            return value;
        } catch (NumberFormatException e) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "游标格式非法");
        }
    }
}
