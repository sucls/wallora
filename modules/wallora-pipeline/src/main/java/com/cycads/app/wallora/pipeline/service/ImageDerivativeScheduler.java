package com.cycads.app.wallora.pipeline.service;

import com.cycads.app.wallora.content.domain.Image;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 派生图后台生成器：入库请求返回后，在独立线程池中异步生成 thumb / preview / blur。
 *
 * <p>动机：JPEG（尤其渐进式）完整解码是入库链路里最耗 CPU 的一步；若在推送/采集请求内同步生成，
 * API 响应会被拖到数十秒。图片落库并提交后把派生任务投入后台队列，接口只等待图片本身入库；
 * 派生图生成完成前，公开接口对应字段为空（客户端回退原图），生成后自然可见。
 *
 * <p>生成失败只告警不回滚入库；可随时调用 {@code POST /api/admin/images/derivatives/backfill}
 * 幂等补齐（已存在且文件在的会跳过）。线程数取 {@code wallora.ingest.derivative-threads}（默认 2）。
 */
@Slf4j
@Component
public class ImageDerivativeScheduler {

    private final ImageDerivativeService derivativeService;
    private final IngestTransactions transactions;
    private final Executor executor;
    private final ExecutorService owned;

    @Autowired
    public ImageDerivativeScheduler(ImageDerivativeService derivativeService,
                                    IngestTransactions transactions,
                                    IngestProperties properties) {
        int threads = properties.derivativeThreads();
        AtomicInteger seq = new AtomicInteger();
        this.owned = Executors.newFixedThreadPool(threads, runnable -> {
            Thread thread = new Thread(runnable, "wallora-derivative-" + seq.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        });
        this.executor = owned;
        this.derivativeService = derivativeService;
        this.transactions = transactions;
        log.info("初始化派生图后台线程池: threads={}", threads);
    }

    /** 测试用：注入同步/自定义执行器。 */
    ImageDerivativeScheduler(ImageDerivativeService derivativeService,
                             IngestTransactions transactions, Executor executor) {
        this.derivativeService = derivativeService;
        this.transactions = transactions;
        this.executor = executor;
        this.owned = null;
    }

    /**
     * 异步生成单张图片的派生文件；必须在图片事务提交之后调用（避免后台线程查不到图片行）。
     */
    public void schedule(Image image) {
        if (image == null || image.getId() == null) {
            return;
        }
        Long imageId = image.getId();
        Map<String, String> mdc = MDC.getCopyOfContextMap();
        Runnable task = () -> {
            applyMdc(mdc);
            try {
                transactions.requiredNewVoid(() -> derivativeService.ensureForImage(image));
            } catch (RuntimeException e) {
                log.warn("后台生成派生图失败（可用 backfill 补齐）: imageId={} 原因={}", imageId, e.getMessage());
            } finally {
                MDC.clear();
            }
        };
        try {
            executor.execute(task);
        } catch (RejectedExecutionException e) {
            log.warn("派生图线程池不可用，跳过后台生成: imageId={}", imageId);
        }
    }

    private static void applyMdc(Map<String, String> context) {
        if (context == null || context.isEmpty()) {
            MDC.clear();
        } else {
            MDC.setContextMap(context);
        }
    }

    @PreDestroy
    public void shutdown() {
        if (owned == null) {
            return;
        }
        owned.shutdown();
        try {
            if (!owned.awaitTermination(60, TimeUnit.SECONDS)) {
                owned.shutdownNow();
            }
        } catch (InterruptedException e) {
            owned.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}
