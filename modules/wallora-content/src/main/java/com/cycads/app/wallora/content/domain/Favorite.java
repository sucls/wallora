package com.cycads.app.wallora.content.domain;

import com.cycads.app.wallora.content.error.ContentException;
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

/**
 * 用户收藏。仅登录用户可产生收藏；游客浏览与下载不需要登录（方案 5.3）。
 */
@Entity
@Table(name = "cms_favorites")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Favorite {

    /** 主键（自增）。 */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 收藏用户 ID。 */
    @Column(name = "user_id", nullable = false)
    private Long userId;

    /** 被收藏图片 ID。 */
    @Column(name = "image_id", nullable = false)
    private Long imageId;

    /** 收藏夹 ID（预留字段，当前未启用）。 */
    @Column(name = "folder_id")
    private Long folderId;

    /** 收藏时间。 */
    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt = OffsetDateTime.now();

    public static Favorite create(Long userId, Long imageId) {
        if (userId == null || imageId == null) {
            throw ContentException.illegalArgument("userId 与 imageId 不可为空");
        }
        Favorite favorite = new Favorite();
        favorite.userId = userId;
        favorite.imageId = imageId;
        favorite.createdAt = OffsetDateTime.now();
        return favorite;
    }
}
