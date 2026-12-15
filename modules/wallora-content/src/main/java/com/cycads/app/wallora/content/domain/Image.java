package com.cycads.app.wallora.content.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.Objects;

/**
 * 图片实体。许可快照与 provenance 是举证核心，不可为空、不可后补（方案 6.1）。
 *
 * <p>{@code originalKey} 只存 object key，不存 URL —— URL 由 StorageService 现算。
 * 实例只能经 {@link #create(ImageDraft)} 构造，保证必填字段与 ratio 一次算对；
 * 状态迁移只允许 {@link #publish(Long)} / {@link #reject(Long, String)} / {@link #disable(String)}，
 * 业务方不得直接改状态。
 *
 * <p>只开放 getter（Lombok @Getter），不开放 setter：状态与校验都走领域方法，避免绕过规则。
 */
@Entity
@Table(name = "images")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Image {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 200)
    private String title;

    /** 作者/机构：attribution_required 为 true 时客户端必须展示。 */
    @Column(length = 120)
    private String author;

    @Column(name = "author_url", length = 512)
    private String authorUrl;

    @Column(name = "category_id")
    private Long categoryId;

    @Column(name = "media_type", nullable = false, length = 16)
    private String mediaType = "image";

    @Column(nullable = false)
    private int width;

    @Column(nullable = false)
    private int height;

    /** height / width，落库避免每次查询都算。 */
    @Column(nullable = false, precision = 6, scale = 4)
    private BigDecimal ratio;

    @Column(name = "dominant_color", length = 16)
    private String dominantColor;

    @Column(length = 64)
    private String license;

    @Column(name = "license_url", length = 255)
    private String licenseUrl;

    /** 权限位；业务只判断它，不判断来源名或许可字符串。 */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "rights_flags", nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> rightsFlags;

    @Column(nullable = false, length = 64)
    private String source;

    @Column(name = "external_id", nullable = false, length = 128)
    private String externalId;

    @Column(name = "source_page", length = 512)
    private String sourcePage;

    @Column(name = "fetched_at", nullable = false)
    private OffsetDateTime fetchedAt;

    /** 生成型记录 model / prompt / seed / attempt_count，用于复现与合规举证。 */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private Map<String, Object> provenance;

    @Column(name = "original_key", nullable = false, length = 255)
    private String originalKey;

    @Convert(converter = ImageStatusConverter.class)
    @Column(nullable = false, length = 16)
    private ImageStatus status = ImageStatus.PENDING_REVIEW;

    /** 与 status 正交：PRIVATE 的素材永不对外发布（见 {@link ImageVisibility}）。 */
    @Convert(converter = ImageVisibilityConverter.class)
    @Column(nullable = false, length = 16)
    private ImageVisibility visibility = ImageVisibility.PUBLIC;

    @Column(name = "quality_score", precision = 4, scale = 2)
    private BigDecimal qualityScore;

    @Column(name = "reviewed_at")
    private OffsetDateTime reviewedAt;

    @Column(name = "reviewed_by")
    private Long reviewedBy;

    @Column(name = "reject_reason", length = 255)
    private String rejectReason;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt = OffsetDateTime.now();

    /**
     * 唯一构造入口：校验必填项并计算 ratio。
     *
     * @throws IllegalArgumentException 必填字段缺失或尺寸非法
     */
    public static Image create(ImageDraft d) {
        validate(d);
        Image img = new Image();
        img.applyDraft(d);
        img.applyVisibility(d.visibility());
        return img;
    }

    private static void validate(ImageDraft d) {
        Objects.requireNonNull(d, "draft 不可为空");
        if (d.width() <= 0 || d.height() <= 0) {
            throw new IllegalArgumentException("宽高必须为正数: " + d.width() + "x" + d.height());
        }
        requireText(d.title(), "title");
        requireText(d.source(), "source");
        requireText(d.externalId(), "externalId");
        requireText(d.originalKey(), "originalKey");
        if (d.rightsFlags() == null || d.rightsFlags().isEmpty()) {
            throw new IllegalArgumentException("rights_flags 不可为空：它是授权判断的唯一依据");
        }
        if (d.fetchedAt() == null) {
            throw new IllegalArgumentException("fetched_at 不可为空：许可快照需带时间");
        }
    }

    /** 按列宽截断入库字段，避免来源元数据超长导致整条入库失败。 */
    private void applyDraft(ImageDraft d) {
        this.title = clip(d.title().trim(), 200);
        this.author = clipOrNull(d.author(), 120);
        this.authorUrl = clipOrNull(d.authorUrl(), 512);
        this.categoryId = d.categoryId();
        this.mediaType = (d.mediaType() == null || d.mediaType().isBlank()) ? "image" : d.mediaType();
        this.width = d.width();
        this.height = d.height();
        this.ratio = BigDecimal.valueOf(d.height()).divide(BigDecimal.valueOf(d.width()), 4, RoundingMode.HALF_UP);
        this.dominantColor = clipOrNull(d.dominantColor(), 16);
        this.license = clipOrNull(d.license(), 64);
        this.licenseUrl = clipOrNull(d.licenseUrl(), 255);
        this.rightsFlags = Map.copyOf(d.rightsFlags());
        this.source = d.source();
        this.externalId = clip(d.externalId(), 128);
        this.sourcePage = clipOrNull(d.sourcePage(), 512);
        this.fetchedAt = d.fetchedAt();
        this.provenance = d.provenance() == null ? null : Map.copyOf(d.provenance());
        this.originalKey = clip(d.originalKey(), 255);
    }

    /**
     * 可见性默认 PUBLIC；显式 PRIVATE 或权利位不允许分发时，直接进入非公开态，
     * 不进审核队列、不产生公开访问路径。
     */
    private void applyVisibility(ImageVisibility requested) {
        ImageVisibility effective = requested == null ? ImageVisibility.PUBLIC : requested;
        if (!isDistributable()) {
            effective = ImageVisibility.PRIVATE;
        }
        this.visibility = effective;
        this.status = effective == ImageVisibility.PRIVATE ? ImageStatus.PRIVATE : ImageStatus.PENDING_REVIEW;
    }

    /** 权利位是否允许对外分发（wallpaper 平台对外展示属再分发）。 */
    public boolean isDistributable() {
        return Boolean.TRUE.equals(rightsFlags.get("canRedistribute"))
                && Boolean.TRUE.equals(rightsFlags.get("canCommercial"));
    }

    private static void requireText(String v, String name) {
        if (v == null || v.isBlank()) {
            throw new IllegalArgumentException(name + " 不可为空");
        }
    }

    private static String clip(String v, int max) {
        return v.length() <= max ? v : v.substring(0, max);
    }

    private static String clipOrNull(String v, int max) {
        if (v == null) {
            return null;
        }
        String t = v.trim();
        return t.isEmpty() ? null : clip(t, max);
    }

    /** 上架：仅待审态 + 公开可见 + 权利可分发时才允许，防止绕过审核或误发受限素材。 */
    public void publish(Long reviewerId) {
        if (visibility != ImageVisibility.PUBLIC || !isDistributable()) {
            throw new IllegalStateException("非公开或权利不可分发的内容不得上架");
        }
        requirePending("上架");
        this.status = ImageStatus.PUBLISHED;
        this.reviewedAt = OffsetDateTime.now();
        this.reviewedBy = reviewerId;
        this.rejectReason = null;
    }

    public void publish() {
        publish(null);
    }

    /** 驳回：仅待审态可驳回，必须给出原因（写入审核留痕）。 */
    public void reject(Long reviewerId, String reason) {
        requirePending("驳回");
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("驳回必须填写原因");
        }
        this.status = ImageStatus.REJECTED;
        this.reviewedAt = OffsetDateTime.now();
        this.reviewedBy = reviewerId;
        this.rejectReason = reason.trim();
    }

    public void reject() {
        reject(null, "未说明原因");
    }

    /** 下架：已发布内容可下架（投诉、授权到期），保留原记录可追溯。 */
    public void disable(String reason) {
        if (status != ImageStatus.PUBLISHED) {
            throw new IllegalStateException("仅已上架内容可下架，当前状态: " + status);
        }
        this.status = ImageStatus.DISABLED;
        this.rejectReason = reason == null ? null : reason.trim();
    }

    private void requirePending(String action) {
        if (status != ImageStatus.PENDING_REVIEW) {
            throw new IllegalStateException("仅待审内容可" + action + "，当前状态: " + status);
        }
    }
}
