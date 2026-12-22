package com.cycads.app.wallora.content.domain;

import com.cycads.app.wallora.content.error.ContentException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.math.BigDecimal;

/**
 * 图片与标签的关联（{@code cms_image_tags}）。
 *
 * <p>联合主键 {@code (image_id, tag_id)}；{@code origin=auto} 表示管道自动写入（如采集归一化或后续 CLIP 打标），
 * {@code manual} 表示人工维护。本轮只负责写入与公开查询，站点选择器提取/后台手工打标待后续接入。
 */
@Entity
@Table(name = "cms_image_tags")
@IdClass(ImageTag.Key.class)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ImageTag {

    /** 图片 ID（联合主键之一）。 */
    @Id
    @Column(name = "image_id")
    private Long imageId;

    /** 标签 ID（联合主键之一）。 */
    @Id
    @Column(name = "tag_id")
    private Long tagId;

    /** 自动打标置信度（0–1，人工维护时为空）。 */
    @Column(precision = 4, scale = 3)
    private BigDecimal confidence;

    /** 标签来源：{@code auto} 管道自动写入、{@code manual} 人工维护。 */
    @Column(nullable = false, length = 8)
    private String origin = "auto";

    public static ImageTag create(Long imageId, Long tagId, String origin) {
        if (imageId == null || tagId == null) {
            throw ContentException.illegalArgument("imageId 与 tagId 不可为空");
        }
        ImageTag it = new ImageTag();
        it.imageId = imageId;
        it.tagId = tagId;
        it.origin = (origin == null || origin.isBlank()) ? "auto" : origin;
        return it;
    }

    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @EqualsAndHashCode
    public static class Key implements Serializable {

        private static final long serialVersionUID = 1L;

        /** 图片 ID。 */
        private Long imageId;

        /** 标签 ID。 */
        private Long tagId;
    }
}
