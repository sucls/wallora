package com.cycads.app.wallora.pipeline.domain;

import com.cycads.app.wallora.ingest.spi.IngestStage;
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

import java.time.OffsetDateTime;
import java.util.Map;

/**
 * 逐条状态机（ingest_items）：断点续跑与幂等的权威依据。
 *
 * <p>唯一键 {@code (source_id, external_id)} 保证同一来源的同一条素材只会有一行；
 * 重跑时若已成功则跳过，失败则重置为 running 递增 attempts 后重试。
 */
@Entity
@Table(name = "ingest_items")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class IngestItem {

    public static final String STATUS_RUNNING = "running";
    public static final String STATUS_SUCCESS = "success";
    public static final String STATUS_FAILED = "failed";
    public static final String STATUS_SKIPPED = "skipped";

    /** 主键（自增）。 */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 最近一次处理该条目的批次 ID。 */
    @Column(name = "batch_id", nullable = false)
    private Long batchId;

    /** 图源 ID（与 externalId 组成唯一键，保证幂等）。 */
    @Column(name = "source_id", nullable = false)
    private Long sourceId;

    /** 来源侧素材 ID。 */
    @Column(name = "external_id", nullable = false, length = 128)
    private String externalId;

    /** 当前所处管道阶段（枚举按小写持久化）。 */
    @Convert(converter = IngestStageConverter.class)
    @Column(nullable = false, length = 24)
    private IngestStage stage;

    /** 条目状态：{@code running} 处理中、{@code success} 成功、{@code failed} 失败、{@code skipped} 跳过。 */
    @Column(nullable = false, length = 16)
    private String status = STATUS_RUNNING;

    /** 已尝试次数（重试递增，用于识别反复失败条目）。 */
    @Column(nullable = false)
    private int attempts;

    /** 最近一次失败原因（成功后清空）。 */
    @Column(name = "last_error")
    private String lastError;

    /** 原图落盘对象存储 key。 */
    @Column(name = "raw_key", length = 255)
    private String rawKey;

    /** 归一化后的图片字段快照（jsonb）。 */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private Map<String, Object> normalized;

    /** 首次发现时间。 */
    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    /** 最近更新时间。 */
    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    public static IngestItem start(Long batchId, Long sourceId, String externalId) {
        IngestItem it = new IngestItem();
        it.batchId = batchId;
        it.sourceId = sourceId;
        it.externalId = externalId;
        it.stage = IngestStage.DISCOVERED;
        it.status = STATUS_RUNNING;
        it.attempts = 1;
        it.createdAt = OffsetDateTime.now();
        it.updatedAt = it.createdAt;
        return it;
    }

    /** 复用已有行重试：保留 attempts 计数，便于识别反复失败的条目。 */
    public void retry(Long batchId) {
        this.batchId = batchId;
        this.status = STATUS_RUNNING;
        this.lastError = null;
        this.attempts++;
        this.updatedAt = OffsetDateTime.now();
    }

    public void advance(IngestStage next) {
        this.stage = next;
        this.status = STATUS_RUNNING;
        this.updatedAt = OffsetDateTime.now();
    }

    public void succeed(IngestStage terminalStage, String rawKey, Map<String, Object> normalized) {
        this.stage = terminalStage;
        this.status = STATUS_SUCCESS;
        this.rawKey = rawKey;
        this.normalized = normalized == null ? null : Map.copyOf(normalized);
        this.lastError = null;
        this.updatedAt = OffsetDateTime.now();
    }

    public void fail(String error) {
        this.status = STATUS_FAILED;
        this.lastError = error;
        this.updatedAt = OffsetDateTime.now();
    }

    public void skip() {
        this.status = STATUS_SKIPPED;
        this.updatedAt = OffsetDateTime.now();
    }

    public boolean isSuccess() {
        return STATUS_SUCCESS.equals(status);
    }
}
