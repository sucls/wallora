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

/** 「翻看」偏好聚合：维度为 category 或 tag，score 为喜欢(+1)/不喜欢(-1)的累计值。 */
@Entity
@Table(name = "cms_swipe_preferences")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SwipePreference {

    public static final String DIMENSION_CATEGORY = "category";
    public static final String DIMENSION_TAG = "tag";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id")
    private Long userId;

    @Column(name = "device_fp", nullable = false, length = 64)
    private String deviceFp;

    @Column(name = "dimension", nullable = false, length = 16)
    private String dimension;

    @Column(name = "ref_id", nullable = false)
    private Long refId;

    @Column(name = "score", nullable = false)
    private int score;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    public static SwipePreference create(Long userId, String deviceFp, String dimension, Long refId, int delta) {
        SwipePreference preference = new SwipePreference();
        preference.userId = userId;
        preference.deviceFp = deviceFp;
        preference.dimension = dimension;
        preference.refId = refId;
        preference.score = delta;
        preference.updatedAt = OffsetDateTime.now();
        return preference;
    }

    public void adjust(int delta) {
        this.score += delta;
        this.updatedAt = OffsetDateTime.now();
    }
}
