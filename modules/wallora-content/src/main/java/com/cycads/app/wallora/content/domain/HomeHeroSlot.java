package com.cycads.app.wallora.content.domain;

import com.cycads.app.wallora.content.error.ContentException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;
import java.util.Objects;

/**
 * 首页主视觉槽位：门户首页首屏右侧 3 张图片的人工配置（管理端维护）。
 *
 * <p>主键即图片 ID（删除图片时数据库级联清理）；{@code sortOrder} 决定展示顺序（0 起）。
 * 表为空表示「自动模式」：公开接口回退为最新上架 3 张。
 */
@Entity
@Table(name = "cms_home_hero_slots")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class HomeHeroSlot {

    /** 图片 ID（主键，引用 images.id，级联删除）。 */
    @Id
    @Column(name = "image_id")
    private Long imageId;

    /** 展示顺序（0 起，升序）。 */
    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    /** 配置时间。 */
    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    public static HomeHeroSlot create(Long imageId, int sortOrder) {
        Objects.requireNonNull(imageId, "imageId 不可为空");
        if (sortOrder < 0) {
            throw ContentException.illegalArgument("sortOrder 不可为负");
        }
        HomeHeroSlot slot = new HomeHeroSlot();
        slot.imageId = imageId;
        slot.sortOrder = sortOrder;
        slot.createdAt = OffsetDateTime.now();
        return slot;
    }
}
