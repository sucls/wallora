package com.cycads.app.wallora.content.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;

/** 「翻看」单张图片的喜欢 / 不喜欢反馈；autoFavorite 标记该次 like 是否自动创建了收藏（供撤回精准撤销）。 */
@Entity
@Table(name = "cms_swipe_feedbacks")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SwipeFeedback {

    public static final String ACTION_LIKE = "like";
    public static final String ACTION_DISLIKE = "dislike";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id")
    private Long userId;

    @Column(name = "device_fp", nullable = false, length = 64)
    private String deviceFp;

    @Column(name = "image_id", nullable = false)
    private Long imageId;

    @Column(name = "action", nullable = false, length = 16)
    private String action;

    @Column(name = "auto_favorite", nullable = false)
    private boolean autoFavorite;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    public static SwipeFeedback create(Long userId, String deviceFp, Long imageId, String action, boolean autoFavorite) {
        SwipeFeedback feedback = new SwipeFeedback();
        feedback.userId = userId;
        feedback.deviceFp = deviceFp;
        feedback.imageId = imageId;
        feedback.action = action;
        feedback.autoFavorite = autoFavorite;
        feedback.createdAt = OffsetDateTime.now();
        feedback.updatedAt = feedback.createdAt;
        return feedback;
    }

    public void update(String action, boolean autoFavorite) {
        this.action = action;
        this.autoFavorite = autoFavorite;
        this.updatedAt = OffsetDateTime.now();
    }

    public int scoreDelta() {
        return ACTION_LIKE.equals(action) ? 1 : -1;
    }
}
