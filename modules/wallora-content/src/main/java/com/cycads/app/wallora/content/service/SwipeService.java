package com.cycads.app.wallora.content.service;

import com.cycads.app.wallora.content.domain.Image;
import com.cycads.app.wallora.content.domain.ImageStatus;
import com.cycads.app.wallora.content.domain.ImageVisibility;
import com.cycads.app.wallora.content.domain.SwipeFeedback;
import com.cycads.app.wallora.content.domain.SwipePreference;
import com.cycads.app.wallora.content.error.ContentException;
import com.cycads.app.wallora.content.query.ImageCard;
import com.cycads.app.wallora.content.query.ImageRepository;
import com.cycads.app.wallora.content.query.SwipeFeedbackRepository;
import com.cycads.app.wallora.content.query.SwipePreferenceRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 「翻看」推荐与反馈：探探式左右滑的喜欢/不喜欢写入反馈与偏好权重，并联动收藏。
 *
 * <p>偏好权重只影响本服务的 feed 队列，不改公开列表与搜索排序；游客按 deviceFp 隔离，登录用户按 userId 隔离。
 */
@Service
@RequiredArgsConstructor
public class SwipeService {

    public static final int DEFAULT_SIZE = 10;
    private static final int MAX_SIZE = 20;

    public record FeedPage(List<ImageSummary> items, String nextCursor) {
    }

    public record FeedbackResult(Long imageId, String action, boolean favorited) {
    }

    private final ImageRepository imageRepository;
    private final SwipeFeedbackRepository feedbackRepository;
    private final SwipePreferenceRepository preferenceRepository;
    private final FavoriteService favoriteService;
    private final TagService tagService;

    /**
     * 翻看队列：按 ID 降序逐页遍历全部公开上架图片，不硬排除已反馈图片，也不需要「这一批看完」的终态。
     *
     * <p>每页内按「未反馈优先 → 偏好得分降序 → ID 降序」软排序：未反馈的先出现，全部反馈过仍可继续回看；
     * 游标始终取本页窗口的最小 ID，保证不跳图、不重复，能翻遍图库。
     */
    @Transactional(readOnly = true)
    public FeedPage feed(Long userId, String deviceFp, String cursor, int size) {
        String fp = identityFp(userId, deviceFp);
        int effectiveSize = size <= 0 ? DEFAULT_SIZE : Math.min(size, MAX_SIZE);
        long lastId = parseCursor(cursor);
        Set<Long> feedbacked = new HashSet<>(userId == null
                ? feedbackRepository.findImageIdsByDeviceFp(fp)
                : feedbackRepository.findImageIdsByUserId(userId));
        Map<String, Integer> scores = preferenceScores(userId, fp);

        List<ImageCard> candidates = imageRepository.findPageByKeyset(null, null, null, lastId, effectiveSize);
        Map<Long, List<Long>> tagIdsByImage = new HashMap<>();
        if (!candidates.isEmpty()) {
            for (var row : imageRepository.findTagIds(candidates.stream().map(ImageCard::getId).toList())) {
                tagIdsByImage.computeIfAbsent(row.getImageId(), k -> new ArrayList<>()).add(row.getTagId());
            }
        }
        List<ImageCard> ranked = new ArrayList<>(candidates);
        ranked.sort(Comparator
                .comparingInt((ImageCard card) -> feedbacked.contains(card.getId()) ? 0 : 1).reversed()
                .thenComparing(Comparator.comparingInt((ImageCard card) -> scoreOf(card, scores, tagIdsByImage)).reversed())
                .thenComparing(Comparator.comparingLong(ImageCard::getId).reversed()));
        String nextCursor = candidates.size() == effectiveSize && !candidates.isEmpty()
                ? String.valueOf(candidates.get(candidates.size() - 1).getId())
                : null;
        return new FeedPage(ranked.stream().map(ImageSummary::from).toList(), nextCursor);
    }

    @Transactional
    public FeedbackResult feedback(Long userId, String deviceFp, Long imageId, String action) {
        if (!SwipeFeedback.ACTION_LIKE.equals(action) && !SwipeFeedback.ACTION_DISLIKE.equals(action)) {
            throw ContentException.badRequest("action 仅支持 like 或 dislike");
        }
        Image image = requirePublishedPublic(imageId);
        String fp = identityFp(userId, deviceFp);
        SwipeFeedback existing = findFeedback(userId, fp, imageId).orElse(null);
        int oldDelta = existing == null ? 0 : existing.scoreDelta();
        int newDelta = SwipeFeedback.ACTION_LIKE.equals(action) ? 1 : -1;
        int change = newDelta - oldDelta;

        boolean autoFavorite = false;
        if (userId != null && SwipeFeedback.ACTION_LIKE.equals(action)
                && !favoriteService.ids(userId).contains(imageId)) {
            favoriteService.add(userId, imageId);
            autoFavorite = true;
        }
        if (existing == null) {
            feedbackRepository.save(SwipeFeedback.create(userId, fp, imageId, action, autoFavorite));
        } else {
            existing.update(action, autoFavorite);
        }
        if (change != 0) {
            adjustPreference(userId, fp, SwipePreference.DIMENSION_CATEGORY, image.getCategoryId(), change);
            for (var tag : tagService.tagsOfImage(imageId)) {
                adjustPreference(userId, fp, SwipePreference.DIMENSION_TAG, tag.id(), change);
            }
        }
        return new FeedbackResult(imageId, action, userId != null && favoriteService.ids(userId).contains(imageId));
    }

    /** 撤回最近一次反馈：反向扣减偏好；若该次 like 自动创建了收藏则一并撤销（不误删用户原有收藏）。 */
    @Transactional
    public void undo(Long userId, String deviceFp, Long imageId) {
        String fp = identityFp(userId, deviceFp);
        SwipeFeedback existing = findFeedback(userId, fp, imageId).orElse(null);
        if (existing == null) {
            return;
        }
        Image image = imageRepository.findById(imageId).orElse(null);
        int revert = -existing.scoreDelta();
        feedbackRepository.delete(existing);
        if (image != null && revert != 0) {
            adjustPreference(userId, fp, SwipePreference.DIMENSION_CATEGORY, image.getCategoryId(), revert);
            for (var tag : tagService.tagsOfImage(imageId)) {
                adjustPreference(userId, fp, SwipePreference.DIMENSION_TAG, tag.id(), revert);
            }
        }
        if (existing.isAutoFavorite() && userId != null) {
            favoriteService.remove(userId, imageId);
        }
    }

    private java.util.Optional<SwipeFeedback> findFeedback(Long userId, String fp, Long imageId) {
        return userId == null
                ? feedbackRepository.findByUserIdIsNullAndDeviceFpAndImageId(fp, imageId)
                : feedbackRepository.findByUserIdAndImageId(userId, imageId);
    }

    private Map<String, Integer> preferenceScores(Long userId, String fp) {
        List<SwipePreference> rows = userId == null
                ? preferenceRepository.findByUserIdIsNullAndDeviceFp(fp)
                : preferenceRepository.findByUserId(userId);
        Map<String, Integer> map = new HashMap<>();
        for (SwipePreference row : rows) {
            map.put(row.getDimension() + ":" + row.getRefId(), row.getScore());
        }
        return map;
    }

    private static int scoreOf(ImageCard card, Map<String, Integer> scores, Map<Long, List<Long>> tagIdsByImage) {
        int score = card.getCategoryId() == null ? 0
                : scores.getOrDefault(SwipePreference.DIMENSION_CATEGORY + ":" + card.getCategoryId(), 0);
        for (Long tagId : tagIdsByImage.getOrDefault(card.getId(), List.of())) {
            score += scores.getOrDefault(SwipePreference.DIMENSION_TAG + ":" + tagId, 0);
        }
        return score;
    }

    private void adjustPreference(Long userId, String fp, String dimension, Long refId, int delta) {
        if (refId == null || delta == 0) {
            return;
        }
        var existing = userId == null
                ? preferenceRepository.findByUserIdIsNullAndDeviceFpAndDimensionAndRefId(fp, dimension, refId)
                : preferenceRepository.findByUserIdAndDimensionAndRefId(userId, dimension, refId);
        if (existing.isPresent()) {
            existing.get().adjust(delta);
        } else {
            preferenceRepository.save(SwipePreference.create(userId, fp, dimension, refId, delta));
        }
    }

    private Image requirePublishedPublic(Long imageId) {
        return imageRepository.findById(imageId)
                .filter(i -> i.getStatus() == ImageStatus.PUBLISHED && i.getVisibility() == ImageVisibility.PUBLIC)
                .orElseThrow(() -> ContentException.notPublished());
    }

    private static String identityFp(Long userId, String deviceFp) {
        if (userId != null) {
            return "user:" + userId;
        }
        if (deviceFp == null || deviceFp.isBlank()) {
            throw ContentException.badRequest("游客缺少设备指纹 deviceFp");
        }
        return deviceFp.trim().length() > 64 ? deviceFp.trim().substring(0, 64) : deviceFp.trim();
    }

    private static long parseCursor(String cursor) {
        if (cursor == null || cursor.isBlank()) {
            return Long.MAX_VALUE;
        }
        try {
            long value = Long.parseLong(cursor.trim());
            if (value <= 0) {
                throw ContentException.badRequest("游标必须为正整数");
            }
            return value;
        } catch (NumberFormatException e) {
            throw ContentException.badRequest("游标格式非法");
        }
    }
}
