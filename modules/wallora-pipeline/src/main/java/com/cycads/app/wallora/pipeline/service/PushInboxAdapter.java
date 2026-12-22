package com.cycads.app.wallora.pipeline.service;

import com.cycads.app.wallora.ingest.spi.PushInboxPort;
import com.cycads.app.wallora.pipeline.domain.IngestPushInbox;
import com.cycads.app.wallora.pipeline.query.IngestPushInboxRepository;
import com.cycads.app.wallora.storage.StorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;

/**
 * {@link PushInboxPort} 的持久化实现：读 {@code ingest_push_inbox} 待处理行，
 * 字节读写走 {@link StorageService}（暂存对象在条目处理后清理）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PushInboxAdapter implements PushInboxPort {

    private static final int MAX_PENDING = 200;

    private final IngestPushInboxRepository repository;
    private final StorageService storageService;

    @Override
    @Transactional
    public List<PushItem> findPending(int limit) {
        int size = Math.max(1, Math.min(limit, MAX_PENDING));
        List<PushItem> out = new java.util.ArrayList<>();
        for (IngestPushInbox row : repository.findByStatusOrderByIdAsc(
                IngestPushInbox.STATUS_PENDING, PageRequest.of(0, size))) {
            String stagedKey = row.getStagedKey();
            if (stagedKey != null && !stagedKey.isBlank() && !stagedExists(stagedKey)) {
                // 暂存字节已丢失（例如被提前清理）的条目无法恢复：标记处理并记录原因，避免永久占住队首
                row.markProcessed();
                row.recordFailure("推送暂存文件缺失，已跳过: " + stagedKey);
                repository.save(row);
                log.warn("Push 待处理条目暂存文件缺失，已跳过: id={} externalId={} stagedKey={}",
                        row.getId(), row.getExternalId(), stagedKey);
                continue;
            }
            out.add(new PushItem(row.getId(), row.getExternalId(), row.getOriginalUrl(),
                    row.getContentType(), stagedKey, row.getPayload()));
        }
        return out;
    }

    private boolean stagedExists(String stagedKey) {
        try {
            return storageService.exists(stagedKey);
        } catch (RuntimeException e) {
            return true; // 无法判断时交给 acquire 阶段处理
        }
    }

    @Override
    public byte[] loadStagedBytes(String stagedKey) {
        return stagedKey == null || stagedKey.isBlank() ? null : storageService.read(stagedKey);
    }

    @Override
    @Transactional
    public void markProcessed(Long id, String stagedKey) {
        repository.findById(id).ifPresent(row -> {
            if (!IngestPushInbox.STATUS_PROCESSED.equals(row.getStatus())) {
                row.markProcessed();
                repository.save(row);
            }
            deleteStagedQuietly(stagedKey);
        });
    }

    @Override
    @Transactional
    public void markFailed(Long id, String error) {
        repository.findById(id).ifPresent(row -> {
            row.recordFailure(error);
            repository.save(row);
        });
    }

    /**
     * 暂存对象只在事务提交成功后才删除：若管道后续发生异常/回滚，收件箱行回到 pending 时暂存字节仍在，
     * 可重试；否则会出现「行是 pending 但 staging 文件已被删」的僵尸条目。
     */
    private void deleteStagedQuietly(String stagedKey) {
        if (stagedKey == null || stagedKey.isBlank()) {
            return;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    doDeleteStagedQuietly(stagedKey);
                }
            });
            return;
        }
        doDeleteStagedQuietly(stagedKey);
    }

    private void doDeleteStagedQuietly(String stagedKey) {
        try {
            storageService.delete(stagedKey);
        } catch (RuntimeException e) {
            log.warn("清理 Push 暂存对象失败: key={} 原因={}", stagedKey, e.getMessage());
        }
    }
}
