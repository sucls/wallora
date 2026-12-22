package com.cycads.app.wallora.pipeline.service;

import com.cycads.app.wallora.content.query.ImageRepository;
import com.cycads.app.wallora.ingest.model.Candidate;
import com.cycads.app.wallora.ingest.model.DiscoverRequest;
import com.cycads.app.wallora.ingest.spi.IngestAdapter;
import com.cycads.app.wallora.ingest.spi.IngestAdapterRegistry;
import com.cycads.app.wallora.pipeline.domain.IngestBatch;
import com.cycads.app.wallora.pipeline.domain.IngestItem;
import com.cycads.app.wallora.pipeline.domain.SourceEntity;
import com.cycads.app.wallora.pipeline.error.PipelineException;
import com.cycads.app.wallora.pipeline.query.IngestBatchRepository;
import com.cycads.app.wallora.pipeline.query.IngestItemRepository;
import com.cycads.app.wallora.pipeline.query.SourceRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.Future;
import java.util.concurrent.FutureTask;
import java.util.concurrent.RejectedExecutionException;

/**
 * 入库管道（方案 6.2）：编排 {@code discover → 并行处理候选 → 批次收尾}。
 *
 * <p>批次与图源状态在主线程用短事务维护；每条候选交给 {@link IngestItemProcessor}
 * 在工作线程池（{@link IngestWorkerPool}）中并行处理，单条独立事务。候选并发数由
 * {@code wallora.ingest.worker-threads} 控制（默认 4）。幂等、校验、存储与落库规则
 * 对所有来源一致，详见 {@link IngestItemProcessor}。
 *
 * <p>limit 约束的是「本次真正尝试处理的新条目」：已成功的重复条目只计入 skipped，
 * 不占配额；因此先按发现顺序预扫描候选（只读判断），凑满 limit 个待处理候选后再并行提交。
 *
 * <p>适配器声明 {@code autoPublish=true} 且权利位可分发时（如本地目录源）入库即上架，
 * 其余来源保持待审/私有；权利位不允许分发的素材不会被拒绝入库，而是强制置为 {@code PRIVATE}。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class IngestPipeline {

    /** 一次批次的汇总，供调用方与对账使用。 */
    public record BatchSummary(
            long batchId,
            String source,
            int discovered,
            int stored,
            int skipped,
            int failed
    ) {
    }

    private static final int MAX_LIMIT = 200;

    private final IngestAdapterRegistry registry;
    private final SourceRepository sourceRepository;
    private final IngestBatchRepository batchRepository;
    private final IngestItemRepository itemRepository;
    private final ImageRepository imageRepository;
    private final IngestItemProcessor itemProcessor;
    private final IngestWorkerPool workerPool;
    private final IngestTransactions transactions;

    private record CandidateScan(int examined, int skipped, List<Candidate> work) {
    }

    private record OutcomeCounts(int stored, int skipped, int failed) {
    }

    public BatchSummary run(String sourceKey, String query, int limit) {
        return run(sourceKey, query, limit, "manual");
    }

    /**
     * 跑一次采集批次。
     *
     * @param sourceKey 适配器 sourceKey
     * @param query     检索词
     * @param limit     本次最多处理多少条候选（钳制到 [1, 200]）
     * @param trigger   批次触发方式：manual|schedule|rescan
     */
    public BatchSummary run(String sourceKey, String query, int limit, String trigger) {
        return run(sourceKey, query, limit, trigger, null);
    }

    /**
     * 跑一次采集批次，并把新入库图片归到指定分类（按分类采集时使用）。
     *
     * @param categoryId 目标分类 id；为空时不归类
     */
    public BatchSummary run(String sourceKey, String query, int limit, String trigger, Long categoryId) {
        return run(sourceKey, query, limit, trigger, categoryId, null);
    }

    /**
     * 跑一次采集批次，并关联采集任务（任务执行 / 运行采集时使用）。
     *
     * @param categoryId 目标分类 id；为空时不归类
     * @param taskId     所属采集任务 id；为空表示定时、推送等无任务批次
     */
    public BatchSummary run(String sourceKey, String query, int limit, String trigger,
                            Long categoryId, Long taskId) {
        return runInternal(sourceKey, query, limit, trigger, categoryId, taskId, false);
    }

    /**
     * 定时扫描（监听目录 / 定时增量拉取）：流程同 {@link #run(String, String, int, String, Long, Long)}，
     * 但先扫描候选并过滤掉已成功入库的条目；若没有待处理的新条目则直接返回 {@code null}，
     * 不创建批次与执行日志，避免定时轮询把「目录没有新增」写成大量空日志。
     */
    public BatchSummary runScheduled(String sourceKey, String query, int limit) {
        return runInternal(sourceKey, query, limit, "schedule", null, null, true);
    }

    private BatchSummary runInternal(String sourceKey, String query, int limit, String trigger,
                                     Long categoryId, Long taskId, boolean skipWhenNoNew) {
        IngestAdapter adapter = registry.require(sourceKey);
        SourceEntity source = transactions.requiredNew(() -> resolveSource(adapter, sourceKey));
        Long sourceId = source.getId();
        int effectiveLimit = clampLimit(limit);
        if (log.isTraceEnabled()) {
            log.trace("开始采集: source={} trigger={} query={} limit={} categoryId={} taskId={} skipWhenNoNew={}",
                    sourceKey, trigger, query, effectiveLimit, categoryId, taskId, skipWhenNoNew);
        }
        List<Candidate> candidates = adapter.discover(new DiscoverRequest(query, effectiveLimit, null));
        log.trace("候选发现完成: source={} 候选数={} limit={}", sourceKey, candidates.size(), effectiveLimit);

        CandidateScan scan = transactions.requiredNew(
                () -> scanCandidates(adapter, sourceId, candidates, effectiveLimit));
        if (skipWhenNoNew && scan.work().isEmpty()) {
            log.trace("定时扫描无新增，跳过建批次: source={} 候选数={}", sourceKey, candidates.size());
            markSourceSynced(source, sourceId);
            return null;
        }

        IngestBatch batch = transactions.requiredNew(() -> batchRepository.save(IngestBatch.start(
                sourceId, trigger, batchParams(query, effectiveLimit, categoryId), taskId)));
        long batchId = batch.getId() == null ? 0L : batch.getId();

        OutcomeCounts counts = processCandidates(adapter, sourceId, batchId, scan.work(), categoryId);
        int skipped = scan.skipped() + counts.skipped();
        int stored = counts.stored();
        int failed = counts.failed();
        int examined = scan.examined();

        transactions.requiredNewVoid(() -> finishBatch(batch, batchId, source, sourceId,
                examined, stored, skipped, failed));

        log.info("采集批次完成: source={} trigger={} batchId={} discovered={} stored={} skipped={} failed={}",
                sourceKey, trigger, batchId, examined, stored, skipped, failed);
        return new BatchSummary(batchId, sourceKey, examined, stored, skipped, failed);
    }

    private SourceEntity resolveSource(IngestAdapter adapter, String sourceKey) {
        SourceEntity source = sourceRepository.findByName(sourceKey)
                .orElseGet(() -> sourceRepository.save(SourceEntity.forAdapter(adapter)));
        if (!source.isEnabled()) {
            throw PipelineException.sourceDisabled("图源已停用: " + sourceKey);
        }
        return source;
    }

    /**
     * 按发现顺序预扫描：已入库（条目成功或图片已存在）的候选只计入 skipped，不占 limit；
     * 收集最多 limit 个待处理候选交给线程池。发现图片已存在但条目未成功时补记为 skipped。
     */
    private CandidateScan scanCandidates(IngestAdapter adapter, Long sourceId,
                                         List<Candidate> candidates, int limit) {
        List<Candidate> work = new ArrayList<>();
        int examined = 0;
        int skipped = 0;
        for (Candidate candidate : candidates) {
            if (work.size() >= limit) {
                break;
            }
            examined++;
            if (alreadyIngested(adapter, sourceId, candidate)) {
                skipped++;
                continue;
            }
            work.add(candidate);
        }
        return new CandidateScan(examined, skipped, work);
    }

    private boolean alreadyIngested(IngestAdapter adapter, Long sourceId, Candidate candidate) {
        Optional<IngestItem> existing =
                itemRepository.findBySourceIdAndExternalId(sourceId, candidate.externalId());
        if (existing.isPresent() && existing.get().isSuccess()) {
            return true;
        }
        if (!imageRepository.existsBySourceAndExternalId(adapter.sourceKey(), candidate.externalId())) {
            return false;
        }
        existing.ifPresent(item -> {
            item.skip();
            itemRepository.save(item);
        });
        return true;
    }

    /**
     * 并行处理待处理候选：每个候选一个任务，各线程独立事务；汇总成功/跳过/失败数。
     * 线程池关闭等拒绝场景退化为调用线程直接执行，保证条目不被丢弃。
     */
    private OutcomeCounts processCandidates(IngestAdapter adapter, Long sourceId, long batchId,
                                            List<Candidate> work, Long categoryId) {
        if (work.isEmpty()) {
            return new OutcomeCounts(0, 0, 0);
        }
        Executor executor = workerPool.executor();
        Map<String, String> mdc = MDC.getCopyOfContextMap();
        List<Future<IngestItemProcessor.Outcome>> futures = new ArrayList<>(work.size());
        for (Candidate candidate : work) {
            FutureTask<IngestItemProcessor.Outcome> task = new FutureTask<>(() -> {
                applyMdc(mdc);
                try {
                    return itemProcessor.process(adapter, sourceId, batchId, candidate, categoryId);
                } catch (RuntimeException e) {
                    String message = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                    log.warn("入库条目处理异常: source={} externalId={} 原因={}",
                            adapter.sourceKey(), candidate.externalId(), message);
                    return IngestItemProcessor.Outcome.FAILED;
                } finally {
                    MDC.clear();
                }
            });
            try {
                executor.execute(task);
            } catch (RejectedExecutionException e) {
                log.warn("采集线程池不可用，改为当前线程处理: source={} externalId={}",
                        adapter.sourceKey(), candidate.externalId());
                task.run();
            }
            futures.add(task);
        }
        int stored = 0;
        int skipped = 0;
        int failed = 0;
        for (Future<IngestItemProcessor.Outcome> future : futures) {
            IngestItemProcessor.Outcome outcome;
            try {
                outcome = future.get();
            } catch (InterruptedException e) {
                futures.forEach(f -> f.cancel(true));
                Thread.currentThread().interrupt();
                throw PipelineException.adapterFailed("采集被中断");
            } catch (ExecutionException e) {
                log.warn("入库条目工作线程异常: source={} 原因={}", adapter.sourceKey(),
                        e.getCause() == null ? e.getMessage() : e.getCause().getMessage());
                outcome = IngestItemProcessor.Outcome.FAILED;
            }
            if (outcome == IngestItemProcessor.Outcome.STORED) {
                stored++;
            } else if (outcome == IngestItemProcessor.Outcome.SKIPPED) {
                skipped++;
            } else {
                failed++;
            }
        }
        return new OutcomeCounts(stored, skipped, failed);
    }

    private void finishBatch(IngestBatch batch, long batchId, SourceEntity source, Long sourceId,
                             int examined, int stored, int skipped, int failed) {
        transactions.requiredNewVoid(() -> {
            IngestBatch target = batchId > 0 ? batchRepository.findById(batchId).orElse(batch) : batch;
            target.recordDiscovered(examined);
            target.finish(stored, 0, skipped, failed);
            batchRepository.save(target);
            SourceEntity sourceTarget = sourceRepository.findById(sourceId).orElse(source);
            sourceTarget.markSynced(OffsetDateTime.now());
            sourceRepository.save(sourceTarget);
        });
    }

    private void markSourceSynced(SourceEntity source, Long sourceId) {
        transactions.requiredNewVoid(() -> {
            SourceEntity target = sourceRepository.findById(sourceId).orElse(source);
            target.markSynced(OffsetDateTime.now());
            sourceRepository.save(target);
        });
    }

    private static void applyMdc(Map<String, String> context) {
        if (context == null || context.isEmpty()) {
            MDC.clear();
        } else {
            MDC.setContextMap(context);
        }
    }

    private static int clampLimit(int limit) {
        return Math.max(1, Math.min(limit, MAX_LIMIT));
    }

    private static Map<String, Object> batchParams(String query, int limit, Long categoryId) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("query", query == null ? "" : query);
        params.put("limit", limit);
        if (categoryId != null) {
            params.put("categoryId", categoryId);
        }
        return params;
    }
}
