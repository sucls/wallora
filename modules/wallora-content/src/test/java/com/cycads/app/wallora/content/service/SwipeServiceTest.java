package com.cycads.app.wallora.content.service;

import com.cycads.app.wallora.content.domain.Image;
import com.cycads.app.wallora.content.domain.ImageStatus;
import com.cycads.app.wallora.content.domain.ImageVisibility;
import com.cycads.app.wallora.content.domain.SwipeFeedback;
import com.cycads.app.wallora.content.domain.SwipePreference;
import com.cycads.app.wallora.content.query.ImageCard;
import com.cycads.app.wallora.content.query.ImageRepository;
import com.cycads.app.wallora.content.query.SwipeFeedbackRepository;
import com.cycads.app.wallora.content.query.SwipePreferenceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SwipeServiceTest {

    private ImageRepository imageRepository;
    private SwipeFeedbackRepository feedbackRepository;
    private SwipePreferenceRepository preferenceRepository;
    private FavoriteService favoriteService;
    private TagService tagService;
    private SwipeService service;
    private final List<SwipeFeedback> feedbacks = new ArrayList<>();
    private final Map<String, SwipePreference> preferences = new HashMap<>();

    @BeforeEach
    void setUp() {
        feedbacks.clear();
        preferences.clear();
        imageRepository = mock(ImageRepository.class);
        feedbackRepository = mock(SwipeFeedbackRepository.class);
        preferenceRepository = mock(SwipePreferenceRepository.class);
        favoriteService = mock(FavoriteService.class);
        tagService = mock(TagService.class);

        when(feedbackRepository.findByUserIdAndImageId(anyLong(), anyLong())).thenAnswer(inv ->
                feedbacks.stream().filter(f -> f.getUserId() != null
                        && f.getUserId().equals(inv.getArgument(0)) && f.getImageId().equals(inv.getArgument(1))).findFirst());
        when(feedbackRepository.findByUserIdIsNullAndDeviceFpAndImageId(anyString(), anyLong())).thenAnswer(inv ->
                feedbacks.stream().filter(f -> f.getUserId() == null
                        && f.getDeviceFp().equals(inv.getArgument(0)) && f.getImageId().equals(inv.getArgument(1))).findFirst());
        when(feedbackRepository.findImageIdsByUserId(anyLong())).thenAnswer(inv ->
                feedbacks.stream().filter(f -> f.getUserId() != null && f.getUserId().equals(inv.getArgument(0)))
                        .map(SwipeFeedback::getImageId).toList());
        when(feedbackRepository.findImageIdsByDeviceFp(anyString())).thenAnswer(inv ->
                feedbacks.stream().filter(f -> f.getUserId() == null && f.getDeviceFp().equals(inv.getArgument(0)))
                        .map(SwipeFeedback::getImageId).toList());
        when(feedbackRepository.save(any(SwipeFeedback.class))).thenAnswer(inv -> {
            feedbacks.add(inv.getArgument(0));
            return inv.getArgument(0);
        });
        org.mockito.Mockito.doAnswer(inv -> {
            feedbacks.remove(inv.getArgument(0));
            return null;
        }).when(feedbackRepository).delete(any(SwipeFeedback.class));

        when(preferenceRepository.findByUserId(anyLong())).thenAnswer(inv ->
                preferences.values().stream().filter(p -> p.getUserId() != null && p.getUserId().equals(inv.getArgument(0))).toList());
        when(preferenceRepository.findByUserIdIsNullAndDeviceFp(anyString())).thenAnswer(inv ->
                preferences.values().stream().filter(p -> p.getUserId() == null && p.getDeviceFp().equals(inv.getArgument(0))).toList());
        when(preferenceRepository.findByUserIdAndDimensionAndRefId(anyLong(), anyString(), anyLong())).thenAnswer(inv ->
                Optional.ofNullable(preferences.get("u" + inv.getArgument(0) + ":" + inv.getArgument(1) + ":" + inv.getArgument(2))));
        when(preferenceRepository.findByUserIdIsNullAndDeviceFpAndDimensionAndRefId(anyString(), anyString(), anyLong()))
                .thenAnswer(inv -> Optional.ofNullable(preferences.get("g" + inv.getArgument(0) + ":" + inv.getArgument(1) + ":" + inv.getArgument(2))));
        when(preferenceRepository.save(any(SwipePreference.class))).thenAnswer(inv -> {
            SwipePreference p = inv.getArgument(0);
            preferences.put(key(p), p);
            return p;
        });
        java.util.Set<Long> favorites = new java.util.HashSet<>();
        org.mockito.Mockito.doAnswer(inv -> {
            favorites.add(inv.getArgument(1));
            return null;
        }).when(favoriteService).add(anyLong(), anyLong());
        org.mockito.Mockito.doAnswer(inv -> {
            favorites.remove(inv.getArgument(1));
            return null;
        }).when(favoriteService).remove(anyLong(), anyLong());
        when(favoriteService.ids(anyLong())).thenAnswer(inv -> List.copyOf(favorites));
        when(tagService.tagsOfImage(anyLong())).thenReturn(List.of(new ImageTagInfo(7L, "动漫", "subject")));
        when(imageRepository.findTagIds(any())).thenReturn(List.of());

        service = new SwipeService(imageRepository, feedbackRepository, preferenceRepository, favoriteService, tagService);
    }

    private static String key(SwipePreference p) {
        return (p.getUserId() == null ? "g" + p.getDeviceFp() : "u" + p.getUserId())
                + ":" + p.getDimension() + ":" + p.getRefId();
    }

    private static Image publishedImage(Long id, Long categoryId) {
        Image image = mock(Image.class);
        when(image.getId()).thenReturn(id);
        when(image.getCategoryId()).thenReturn(categoryId);
        when(image.getStatus()).thenReturn(ImageStatus.PUBLISHED);
        when(image.getVisibility()).thenReturn(ImageVisibility.PUBLIC);
        return image;
    }

    private static ImageCard card(Long id, Long categoryId) {
        ImageCard card = mock(ImageCard.class);
        when(card.getId()).thenReturn(id);
        when(card.getCategoryId()).thenReturn(categoryId);
        return card;
    }

    @Test
    void likeAutoFavoritesAndDownstreamDislikeReversesPreference() {
        Image image1 = publishedImage(1L, 11L);
        when(imageRepository.findById(1L)).thenReturn(Optional.of(image1));

        var liked = service.feedback(5L, "fp-a", 1L, "like");
        assertThat(liked.favorited()).isTrue();
        verify(favoriteService).add(5L, 1L);
        assertThat(preferences.get("u5:category:11").getScore()).isEqualTo(1);
        assertThat(preferences.get("u5:tag:7").getScore()).isEqualTo(1);

        var disliked = service.feedback(5L, "fp-a", 1L, "dislike");
        assertThat(disliked.favorited()).isTrue(); // dislike 不删已有收藏
        assertThat(preferences.get("u5:category:11").getScore()).isEqualTo(-1);
        assertThat(preferences.get("u5:tag:7").getScore()).isEqualTo(-1);

        service.undo(5L, "fp-a", 1L);
        assertThat(feedbacks).isEmpty();
        assertThat(preferences.get("u5:category:11").getScore()).isEqualTo(0);
        // like 自动创建的收藏在撤回 dislike 时不应误删
        verify(favoriteService, org.mockito.Mockito.never()).remove(5L, 1L);
    }

    @Test
    void guestFeedbackIsolatedByDeviceAndCannotFavorite() {
        Image image2 = publishedImage(2L, 12L);
        when(imageRepository.findById(2L)).thenReturn(Optional.of(image2));

        service.feedback(null, "guest-1", 2L, "like");
        assertThat(feedbacks).hasSize(1);
        assertThat(feedbacks.get(0).isAutoFavorite()).isFalse();
        assertThat(preferences.get("gguest-1:category:12").getScore()).isEqualTo(1);

        service.feedback(null, "guest-2", 2L, "dislike");
        assertThat(preferences.get("gguest-2:category:12").getScore()).isEqualTo(-1);
        assertThat(preferences.get("gguest-1:category:12").getScore()).isEqualTo(1);
    }

    @Test
    void feedPrefersUnfeedbackedAndStillReturnsAllImages() {
        ImageCard c1 = card(1L, 11L);
        ImageCard c2 = card(2L, 12L);
        ImageCard c3 = card(3L, 13L);
        when(imageRepository.findPageByKeyset(null, null, null, Long.MAX_VALUE, 10))
                .thenReturn(List.of(c1, c2, c3));
        when(imageRepository.findTagIds(any())).thenReturn(List.of(
                imageTagRow(1L, 7L), imageTagRow(3L, 8L)));
        feedbacks.add(SwipeFeedback.create(5L, "user:5", 2L, "like", false));
        preferences.put("u5:category:13", SwipePreference.create(5L, "user:5", "category", 13L, 3));

        var page = service.feed(5L, "fp-a", null, 10);
        // 已反馈的 2 仍在队列中（排最后），未反馈按偏好分 3 > 0 排序
        assertThat(page.items()).extracting(com.cycads.app.wallora.content.service.ImageSummary::id).containsExactly(3L, 1L, 2L);
        assertThat(page.nextCursor()).isNull();
    }

    @Test
    void feedCursorAdvancesByWindowEndWithoutSkippingImages() {
        ImageCard c10 = card(10L, 11L);
        ImageCard c9 = card(9L, 11L);
        ImageCard c8 = card(8L, 11L);
        ImageCard c7 = card(7L, 11L);
        ImageCard c6 = card(6L, 11L);
        when(imageRepository.findPageByKeyset(null, null, null, Long.MAX_VALUE, 5))
                .thenReturn(List.of(c10, c9, c8, c7, c6));
        ImageCard c5 = card(5L, 11L);
        ImageCard c4 = card(4L, 11L);
        when(imageRepository.findPageByKeyset(null, null, null, 6L, 5))
                .thenReturn(List.of(c5, c4));

        var first = service.feed(5L, "fp-a", null, 5);
        assertThat(first.nextCursor()).isEqualTo("6");
        assertThat(first.items()).hasSize(5);
        var second = service.feed(5L, "fp-a", "6", 5);
        assertThat(second.items()).extracting(com.cycads.app.wallora.content.service.ImageSummary::id).containsExactly(5L, 4L);
        assertThat(second.nextCursor()).isNull();
    }

    @Test
    void invalidActionOrMissingDeviceFpRejected() {
        Image image1 = publishedImage(1L, 11L);
        when(imageRepository.findById(1L)).thenReturn(Optional.of(image1));
        assertThatThrownBy(() -> service.feedback(5L, "fp", 1L, "maybe"))
                .hasMessageContaining("like 或 dislike");
        assertThatThrownBy(() -> service.feedback(null, "", 1L, "like"))
                .hasMessageContaining("设备指纹");
    }

    private static ImageRepository.TagIdRow imageTagRow(Long imageId, Long tagId) {
        return new ImageRepository.TagIdRow() {
            @Override public Long getImageId() { return imageId; }
            @Override public Long getTagId() { return tagId; }
        };
    }
}
