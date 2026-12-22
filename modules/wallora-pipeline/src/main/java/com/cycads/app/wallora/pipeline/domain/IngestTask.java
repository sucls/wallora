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

import java.time.OffsetDateTime;

/**
 * 采集任务定义（ingest_tasks）：可复用的采集配置（图源 / 检索词 / 归入分类 / 最多处理条数）。
 *
 * <p>执行任务（或「运行采集」快速触发）都会生成一条 {@code ingest_batches} 执行日志并回填
 * {@code task_id}；任务行只保存最近一次执行的时间与批次引用，供任务列表展示。
 */
@Entity
@Table(name = "ingest_tasks")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class IngestTask {

    /** 单次最多处理条数上限（与管道 limit 钳制范围一致）。 */
    public static final int MAX_ITEMS_LIMIT = 100;

    /** 单次最多处理条数默认值。 */
    public static final int DEFAULT_MAX_ITEMS = 20;

    /** 主键（自增）。 */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 任务名称（便于运营识别，可重名）。 */
    @Column(nullable = false, length = 120)
    private String name;

    /** 图源 ID（ingest_sources.id）。 */
    @Column(name = "source_id", nullable = false)
    private Long sourceId;

    /** 检索词（可为空串；为空且指定分类时执行期回退分类的 searchKeyword / slug）。 */
    @Column(nullable = false, length = 255)
    private String query = "";

    /** 归入分类 ID（可空）。 */
    @Column(name = "category_id")
    private Long categoryId;

    /** 单次最多处理条数（1–100）。 */
    @Column(name = "max_items", nullable = false)
    private int maxItems = DEFAULT_MAX_ITEMS;

    /** 是否启用；停用的任务不参与执行。 */
    @Column(nullable = false)
    private boolean enabled = true;

    /** 最近一次执行时间；为空表示从未执行。 */
    @Column(name = "last_run_at")
    private OffsetDateTime lastRunAt;

    /** 最近一次执行生成的批次 ID。 */
    @Column(name = "last_batch_id")
    private Long lastBatchId;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    public static IngestTask create(String name, Long sourceId, String query, Long categoryId,
                                    int maxItems, boolean enabled) {
        IngestTask task = new IngestTask();
        task.name = name;
        task.sourceId = sourceId;
        task.query = query == null ? "" : query;
        task.categoryId = categoryId;
        task.maxItems = clamp(maxItems);
        task.enabled = enabled;
        OffsetDateTime now = OffsetDateTime.now();
        task.createdAt = now;
        task.updatedAt = now;
        return task;
    }

    public void update(String name, Long sourceId, String query, Long categoryId,
                       int maxItems, boolean enabled) {
        this.name = name;
        this.sourceId = sourceId;
        this.query = query == null ? "" : query;
        this.categoryId = categoryId;
        this.maxItems = clamp(maxItems);
        this.enabled = enabled;
        this.updatedAt = OffsetDateTime.now();
    }

    /** 记录一次执行结果。 */
    public void markRun(OffsetDateTime at, Long batchId) {
        this.lastRunAt = at;
        this.lastBatchId = batchId;
        this.updatedAt = at;
    }

    private static int clamp(int maxItems) {
        return Math.max(1, Math.min(maxItems, MAX_ITEMS_LIMIT));
    }
}
