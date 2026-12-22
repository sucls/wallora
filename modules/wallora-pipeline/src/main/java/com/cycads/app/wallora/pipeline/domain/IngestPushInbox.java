package com.cycads.app.wallora.pipeline.domain;

import jakarta.persistence.Column;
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

import java.time.OffsetDateTime;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Push 通道收件箱（ingest_push_inbox，ADR-009）：Chrome 扩展等客户端推送的图片先入队，
 * 再由 {@code PushAdapter} 经统一入库管道消费。
 *
 * <p>状态机：{@code pending}（待处理，含取图失败待重试）→ {@code processed}（已取回图片）。
 * 幂等键 {@code externalId} 全局唯一：bytes 模式为内容 SHA-256，URL 模式为 pageUrl+originalUrl 摘要。
 */
@Entity
@Table(name = "ingest_push_inbox")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class IngestPushInbox {

    public static final String STATUS_PENDING = "pending";
    public static final String STATUS_PROCESSED = "processed";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 幂等键：bytes 模式 = SHA-256(bytes)；URL 模式 = SHA-256(pageUrl + "\n" + originalUrl)。 */
    @Column(name = "external_id", nullable = false, unique = true, length = 128)
    private String externalId;

    /** pending | processed。 */
    @Column(nullable = false, length = 16)
    private String status = STATUS_PENDING;

    /** 原图地址（URL 模式必填；bytes 模式为来源页图片地址，可为空）。 */
    @Column(name = "original_url", length = 1024)
    private String originalUrl;

    /** 声明或探测的 MIME。 */
    @Column(name = "content_type", length = 64)
    private String contentType;

    /** bytes 模式暂存对象 key（对象存储）。 */
    @Column(name = "staged_key", length = 255)
    private String stagedKey;

    /** 扩展元信息：pageUrl / pageTitle / alt / naturalWidth / naturalHeight / referrer /
     *  capturedAt / extensionVersion / mode / originalUrl。 */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> payload = Map.of();

    /** 最近一次取图失败原因（成功后清空）。 */
    @Column(name = "last_error", length = 500)
    private String lastError;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    public static IngestPushInbox create(String externalId, String originalUrl, String contentType,
                                         String stagedKey, Map<String, Object> payload) {
        IngestPushInbox row = new IngestPushInbox();
        row.externalId = externalId;
        row.status = STATUS_PENDING;
        row.originalUrl = originalUrl;
        row.contentType = contentType;
        row.stagedKey = stagedKey;
        row.payload = payload == null || payload.isEmpty()
                ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(payload));
        row.createdAt = OffsetDateTime.now();
        row.updatedAt = row.createdAt;
        return row;
    }

    public void markProcessed() {
        this.status = STATUS_PROCESSED;
        this.lastError = null;
        this.updatedAt = OffsetDateTime.now();
    }

    /** 重新入队：已处理但图片未落库（如格式/校验失败）的同一幂等键再次推送时复用该行。 */
    public void reopen(String originalUrl, String contentType, String stagedKey,
                       Map<String, Object> payload) {
        this.status = STATUS_PENDING;
        this.originalUrl = originalUrl;
        this.contentType = contentType;
        this.stagedKey = stagedKey;
        this.payload = payload == null || payload.isEmpty()
                ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(payload));
        this.lastError = null;
        this.updatedAt = OffsetDateTime.now();
    }

    public void recordFailure(String error) {
        String msg = error == null ? "取图失败" : error;
        this.lastError = msg.length() <= 500 ? msg : msg.substring(0, 500);
        this.updatedAt = OffsetDateTime.now();
    }
}
