package com.cycads.app.wallora.content.domain;

import com.cycads.app.wallora.content.error.ContentException;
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
@Table(name = "cms_images")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Image {

    /** 主键（自增）。 */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 标题（公开展示，最长 200 字符）。 */
    @Column(nullable = false, length = 200)
    private String title;

    /** 作者/机构：attribution_required 为 true 时客户端必须展示。 */
    @Column(length = 120)
    private String author;

    /** 作者/机构主页链接（署名跳转）。 */
    @Column(name = "author_url", length = 512)
    private String authorUrl;

    /** 所属二级分类 ID；为空表示未归类。 */
    @Column(name = "category_id")
    private Long categoryId;

    /** 媒体类型，当前固定为 {@code image}（预留视频等扩展）。 */
    @Column(name = "media_type", nullable = false, length = 16)
    private String mediaType = "image";

    /** 原图宽度（像素）。 */
    @Column(nullable = false)
    private int width;

    /** 原图高度（像素）。 */
    @Column(nullable = false)
    private int height;

    /** height / width，落库避免每次查询都算。 */
    @Column(nullable = false, precision = 6, scale = 4)
    private BigDecimal ratio;

    /** 主色（十六进制，如 #AABBCC；前端占位底色）。 */
    @Column(name = "dominant_color", length = 16)
    private String dominantColor;

    /** 许可标识（如 CC0-1.0、proprietary 等，最长 64 字符）。 */
    @Column(length = 64)
    private String license;

    /** 许可条款链接。 */
    @Column(name = "license_url", length = 255)
    private String licenseUrl;

    /** 权限位；业务只判断它，不判断来源名或许可字符串。 */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "rights_flags", nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> rightsFlags;

    /** 来源标识（图源名称或适配器 sourceKey）。 */
    @Column(nullable = false, length = 64)
    private String source;

    /** 来源侧素材 ID（与 source 组成幂等键）。 */
    @Column(name = "external_id", nullable = false, length = 128)
    private String externalId;

    /** 来源页面链接（署名与授权举证）。 */
    @Column(name = "source_page", length = 512)
    private String sourcePage;

    /** 抓取入库时间（许可快照时间点）。 */
    @Column(name = "fetched_at", nullable = false)
    private OffsetDateTime fetchedAt;

    /** 生成型记录 model / prompt / seed / attempt_count，用于复现与合规举证。 */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private Map<String, Object> provenance;

    /** 原图对象存储 key（不含 URL，由存储服务按需签发）。 */
    @Column(name = "original_key", nullable = false, length = 255)
    private String originalKey;

    /** 最初下载的原图地址（来源侧 URL，非本地存储地址；ADR-009）。 */
    @Column(name = "original_url", length = 1024)
    private String originalUrl;

    /** 按文件魔数探测的原图真实 MIME（ADR-009）。 */
    @Column(name = "content_type", length = 64)
    private String contentType;

    /** 原图字节数。 */
    @Column(name = "file_size")
    private Long fileSize;

    /** 原图内容 SHA-256（小写十六进制，跨来源去重依据）。 */
    @Column(name = "sha256", length = 64)
    private String sha256;

    /** 图片固有元信息：format / EXIF / IPTC / XMP / ICC 等全量目录（ADR-009）。 */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "image_meta", columnDefinition = "jsonb")
    private Map<String, Object> imageMeta;

    /** 审核/发布状态：待审、已发布、已驳回、已下架或私有（不可绕过的状态机）。 */
    @Convert(converter = ImageStatusConverter.class)
    @Column(nullable = false, length = 16)
    private ImageStatus status = ImageStatus.PENDING_REVIEW;

    /** 与 status 正交：PRIVATE 的素材永不对外发布（见 {@link ImageVisibility}）。 */
    @Convert(converter = ImageVisibilityConverter.class)
    @Column(nullable = false, length = 16)
    private ImageVisibility visibility = ImageVisibility.PUBLIC;

    /** 画质评分（0–10，预留用于排序与筛选）。 */
    @Column(name = "quality_score", precision = 4, scale = 2)
    private BigDecimal qualityScore;

    /** 最近一次审核（通过或驳回）时间。 */
    @Column(name = "reviewed_at")
    private OffsetDateTime reviewedAt;

    /** 审核人用户 ID（系统自动处理时为空）。 */
    @Column(name = "reviewed_by")
    private Long reviewedBy;

    /** 驳回或下架原因（审核留痕）。 */
    @Column(name = "reject_reason", length = 255)
    private String rejectReason;

    /** 记录创建时间。 */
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
            throw ContentException.illegalArgument("宽高必须为正数: " + d.width() + "x" + d.height());
        }
        requireText(d.title(), "title");
        requireText(d.source(), "source");
        requireText(d.externalId(), "externalId");
        requireText(d.originalKey(), "originalKey");
        if (d.rightsFlags() == null || d.rightsFlags().isEmpty()) {
            throw ContentException.illegalArgument("rights_flags 不可为空：它是授权判断的唯一依据");
        }
        if (d.fetchedAt() == null) {
            throw ContentException.illegalArgument("fetched_at 不可为空：许可快照需带时间");
        }
    }

    /** 按列宽截断入库字段，避免来源元数据超长导致整条入库失败。 */
    private void applyDraft(ImageDraft d) {
        this.title = clip(sanitizeText(d.title()).trim(), 200);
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
        this.provenance = copyMap(d.provenance());
        this.originalKey = clip(d.originalKey(), 255);
        this.originalUrl = clipOrNull(d.originalUrl(), 1024);
        this.contentType = clipOrNull(d.contentType(), 64);
        this.fileSize = d.fileSize();
        this.sha256 = clipOrNull(d.sha256(), 64);
        this.imageMeta = copyMap(d.imageMeta());
    }

    /** JSON 列清洗：去掉字符串里的 NUL/控制字符（PostgreSQL jsonb 不接受 \u0000），并浅拷贝容忍 null 值。 */
    @SuppressWarnings("unchecked")
    private static Map<String, Object> copyMap(Map<String, Object> raw) {
        if (raw == null || raw.isEmpty()) {
            return null;
        }
        return (Map<String, Object>) sanitizeJson(new java.util.LinkedHashMap<>(raw));
    }

    private static Object sanitizeJson(Object value) {
        if (value instanceof String s) {
            return sanitizeText(s);
        }
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> out = new java.util.LinkedHashMap<>();
            map.forEach((k, v) -> out.put(String.valueOf(k), sanitizeJson(v)));
            return out;
        }
        if (value instanceof java.util.List<?> list) {
            return list.stream().map(Image::sanitizeJson).toList();
        }
        return value;
    }

    private static String sanitizeText(String raw) {
        if (raw == null) {
            return "";
        }
        StringBuilder sb = null;
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            boolean bad = c == '\u0000' || (c < 0x20 && c != '\t' && c != '\n' && c != '\r');
            if (bad) {
                if (sb == null) {
                    sb = new StringBuilder(raw.length());
                    sb.append(raw, 0, i);
                }
            } else if (sb != null) {
                sb.append(c);
            }
        }
        return sb == null ? raw : sb.toString();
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
            throw ContentException.illegalArgument(name + " 不可为空");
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

    /** 后台编辑标题：去空白后不可为空，超长截断到列宽（200）。 */
    public void editTitle(String newTitle) {
        if (newTitle == null || newTitle.isBlank()) {
            throw ContentException.illegalArgument("标题不可为空");
        }
        this.title = clip(newTitle.trim(), 200);
    }

    /** 后台调整归类；{@code null} 表示取消归类（变为未分类）。 */
    public void assignCategory(Long categoryId) {
        this.categoryId = categoryId;
    }

    /**
     * 后台调整可见性：私有立即进入 {@code PRIVATE}（不再对外、退出公开列表）；
     * 转公开直接生效，从私有恢复时回到待审，需重新上架。
     * 权利位不再阻断管理端操作（由管理端提示版权风险），入库默认仍受 {@link #applyVisibility} 约束。
     */
    public void changeVisibility(ImageVisibility target) {
        if (target == null) {
            throw ContentException.illegalArgument("visibility 不可为空");
        }
        if (target == ImageVisibility.PRIVATE) {
            this.visibility = ImageVisibility.PRIVATE;
            this.status = ImageStatus.PRIVATE;
            return;
        }
        if (visibility == ImageVisibility.PUBLIC) {
            return;
        }
        this.visibility = ImageVisibility.PUBLIC;
        if (status == ImageStatus.PRIVATE) {
            this.status = ImageStatus.PENDING_REVIEW;
        }
    }

    /** 已驳回 / 已下架内容恢复为待审。 */
    public void resubmit() {
        if (status != ImageStatus.REJECTED && status != ImageStatus.DISABLED) {
            throw new IllegalStateException("仅已驳回或已下架内容可恢复待审，当前状态: " + status);
        }
        this.status = ImageStatus.PENDING_REVIEW;
        this.rejectReason = null;
        this.reviewedAt = null;
        this.reviewedBy = null;
    }

    /**
     * 管理端手动上架：不因状态或权利位阻断，任意非上架态都可直接上架；
     * 原为私有归档的内容会一并设为公开（风险由管理端提示用户确认）。
     */
    public void publish(Long reviewerId) {
        this.visibility = ImageVisibility.PUBLIC;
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
            throw ContentException.illegalArgument("驳回必须填写原因");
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
