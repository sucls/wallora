package com.cycads.app.wallora.pipeline.service;

import com.cycads.app.wallora.ingest.spi.IngestAdapter;
import com.cycads.app.wallora.ingest.spi.IngestAdapterRegistry;
import com.cycads.app.wallora.ingest.model.SyncPolicy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

/**
 * 定时增量采集：每个 tick 为每个「声明了 sync 策略且启用」的图源跑一个批次（触发方式 {@code schedule}）。
 *
 * <p>幂等由管道保证：已成功入库的条目再次出现会被跳过，所以即使上一轮的部分条目失败，
 * 下一轮也只会补那些未成功的条目，不会重复入库。单个图源失败只记日志，不影响本轮其他图源。
 *
 * <p>首版是全局固定间隔（{@code fixedDelay}，单线程），不做按源分频与分布式锁；
 * 多实例部署时需改为分布式调度或外部 cron 触发。
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "wallora.ingest.schedule", name = "enabled", havingValue = "true", matchIfMissing = true)
public class IngestScheduler {

    /** 一轮调度的结果摘要，便于测试与日志对账。 */
    public record RoundResult(int ran, int skipped, int failed) {
    }

    private final IngestAdapterRegistry registry;
    private final IngestPipeline pipeline;

    @Scheduled(
            fixedDelayString = "${wallora.ingest.schedule.interval-seconds:1800}",
            initialDelayString = "${wallora.ingest.schedule.initial-delay-seconds:60}",
            timeUnit = TimeUnit.SECONDS)
    public void scheduledTick() {
        runScheduledSources();
    }

    /** 执行一轮：遍历当前注册快照，逐个按 sync 策略触发；返回本轮计数。 */
    public RoundResult runScheduledSources() {
        List<String> keys = List.copyOf(registry.sourceKeys());
        int ran = 0;
        int skipped = 0;
        int failed = 0;
        for (String key : keys) {
            Optional<SyncPolicy> policy = registry.find(key)
                    .flatMap(IngestAdapter::syncPolicy)
                    .filter(SyncPolicy::isEnabled);
            if (policy.isEmpty()) {
                skipped++;
                continue;
            }
            ran++;
            SyncPolicy sync = policy.get();
            try {
                IngestPipeline.BatchSummary summary =
                        pipeline.runScheduled(key, sync.query(), sync.limit());
                if (summary == null) {
                    log.debug("定时扫描无新增: source={}", key);
                } else {
                    log.info("定时采集完成: source={} batchId={} discovered={} stored={} skipped={} failed={}",
                            key, summary.batchId(), summary.discovered(), summary.stored(),
                            summary.skipped(), summary.failed());
                }
            } catch (RuntimeException e) {
                failed++;
                log.warn("定时采集失败: source={} 原因={}", key, e.getMessage());
            }
        }
        if (ran == 0) {
            log.debug("定时采集轮次：没有声明 sync 策略的图源（跳过 {} 个）", skipped);
        } else {
            log.info("定时采集轮次结束: ran={} skipped={} failed={}", ran, skipped, failed);
        }
        return new RoundResult(ran, skipped, failed);
    }
}
