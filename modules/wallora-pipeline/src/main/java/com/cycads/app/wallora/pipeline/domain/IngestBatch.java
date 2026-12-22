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
import java.util.Map;

/**
 * 一次采集批次（ingest_batches）。对账用：发现 / 取回 / 入库 / 跳过 / 失败 各多少条。
 */
@Entity
@Table(name = "ingest_batches")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class IngestBatch {

    /** 主键（自增）。 */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 所属图源 ID。 */
    @Column(name = "source_id", nullable = false)
    private Long sourceId;

    /** 所属采集任务 ID（任务执行 / 运行采集时写入；定时、推送等无任务批次为空）。 */
    @Column(name = "task_id")
    private Long taskId;

    /** schedule|manual|upload|rescan|push */
    @Column(name = "trigger", nullable = false, length = 16)
    private String trigger;

    /** 触发参数（如 query / limit / categorySlug，jsonb 保存便于对账）。 */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> params = Map.of();

    /** 批次开始时间。 */
    @Column(name = "started_at", nullable = false)
    private OffsetDateTime startedAt;

    /** 批次结束时间；为空表示仍在进行中。 */
    @Column(name = "finished_at")
    private OffsetDateTime finishedAt;

    /** 发现条数（候选素材总数）。 */
    @Column(name = "n_discovered", nullable = false)
    private int nDiscovered;

    /** 成功取回并写入的条数（当前管道把入库成功数写入此列）。 */
    @Column(name = "n_fetched", nullable = false)
    private int nFetched;

    /** 已发布条数（审核发布流接入前恒为 0）。 */
    @Column(name = "n_published", nullable = false)
    private int nPublished;

    /** 跳过条数（幂等命中或不满足入库门槛）。 */
    @Column(name = "n_skipped", nullable = false)
    private int nSkipped;

    /** 失败条数。 */
    @Column(name = "n_failed", nullable = false)
    private int nFailed;

    public static IngestBatch start(Long sourceId, String trigger, Map<String, Object> params) {
        return start(sourceId, trigger, params, null);
    }

    /** 启动一次批次；{@code taskId} 非空时表示由采集任务执行产生（记入执行日志便于按任务回溯）。 */
    public static IngestBatch start(Long sourceId, String trigger, Map<String, Object> params, Long taskId) {
        IngestBatch b = new IngestBatch();
        b.sourceId = sourceId;
        b.taskId = taskId;
        b.trigger = trigger == null || trigger.isBlank() ? "manual" : trigger;
        b.params = params == null ? Map.of() : Map.copyOf(params);
        b.startedAt = OffsetDateTime.now();
        return b;
    }

    public void recordDiscovered(int n) {
        this.nDiscovered = Math.max(0, n);
    }

    /** 结束批次并写入计数；nPublished 由后续审核发布阶段维护，本阶段恒 0。 */
    public void finish(int fetched, int published, int skipped, int failed) {
        this.nFetched = fetched;
        this.nPublished = published;
        this.nSkipped = skipped;
        this.nFailed = failed;
        this.finishedAt = OffsetDateTime.now();
    }
}
