package com.cycads.app.wallora.ingest.model;


/**
 * 声明式图源的定时采集策略：写在 YAML 或 {@code sources.config} 的 {@code sync} 块里。
 *
 * <p>语义：存在 {@code sync} 块且未显式 {@code enabled=false} 的图源，参与调度器每一轮采集；
 * 每轮各跑一个批次（触发方式 {@code schedule}），检索词与条数取自这里。
 * 代码 Bean 适配器（Cleveland 等）默认不参与调度，需要时可在适配器内覆盖 <code>IngestAdapter#syncPolicy()</code>。
 *
 * @param enabled 是否参与定时采集；缺省视为 true（写了 sync 块即开启）
 * @param query   检索词，缺省空串
 * @param limit   每轮处理条数上限，缺省 20，钳制到 [1, 100]
 */
public record SyncPolicy(Boolean enabled, String query, Integer limit) {

    public static final int DEFAULT_LIMIT = 20;
    public static final int MAX_LIMIT = 100;

    public SyncPolicy {
        query = query == null ? "" : query.trim();
        limit = limit == null || limit <= 0 ? DEFAULT_LIMIT : Math.min(limit, MAX_LIMIT);
    }

    public boolean isEnabled() {
        return enabled == null || enabled;
    }
}
