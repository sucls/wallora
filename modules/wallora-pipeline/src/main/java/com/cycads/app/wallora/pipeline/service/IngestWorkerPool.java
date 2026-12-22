package com.cycads.app.wallora.pipeline.service;

import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 采集入库工作线程池：同一批次内的候选条目（取图 / 元信息 / 派生图 / 落库）并行处理。
 *
 * <p>线程数由 {@code wallora.ingest.worker-threads} 控制（默认 4，1–16）。每个工作线程处理
 * 单条候选并在独立事务中落库，避免整批串行时单张图片耗时叠加、长事务占住连接。
 * 应用关闭时等待在途任务收尾（最多 30s）再强制停止。
 */
@Slf4j
@Component
public class IngestWorkerPool {

    private final Executor executor;
    private final ExecutorService owned;

    @Autowired
    public IngestWorkerPool(IngestProperties properties) {
        int threads = properties.workerThreads();
        AtomicInteger seq = new AtomicInteger();
        this.owned = Executors.newFixedThreadPool(threads, runnable -> {
            Thread thread = new Thread(runnable, "wallora-ingest-" + seq.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        });
        this.executor = owned;
        log.info("初始化采集工作线程池: threads={}", threads);
    }

    /** 测试用：注入同步/自定义执行器，不创建真实线程池。 */
    IngestWorkerPool(Executor executor) {
        this.executor = executor;
        this.owned = null;
    }

    public Executor executor() {
        return executor;
    }

    @PreDestroy
    public void shutdown() {
        if (owned == null) {
            return;
        }
        owned.shutdown();
        try {
            if (!owned.awaitTermination(30, TimeUnit.SECONDS)) {
                owned.shutdownNow();
            }
        } catch (InterruptedException e) {
            owned.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}
