package com.cycads.app.wallora.api.content;

import com.cycads.app.wallora.content.domain.ImageFile;
import com.cycads.app.wallora.content.service.ImageDeletedEvent;
import com.cycads.app.wallora.storage.StorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 图片删除后的对象文件清理：监听内容模块发布的 {@link ImageDeletedEvent}，
 * 在数据库事务提交后删除对象存储（本地磁盘 / S3 兼容对象存储）中的原图文件。
 *
 * <p>删除文件失败只记录告警，不影响已提交的删除结果（遗留对象可由存储同步/巡检清理）。
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class ImageObjectCleanup {

    /** 已取消的预览图变体名，仅用于删除历史遗留文件（V25 已清理存量）。 */
    private static final String LEGACY_PREVIEW_VARIANT = "preview";

    private final StorageService storageService;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onImageDeleted(ImageDeletedEvent event) {
        if (event == null || event.originalKey() == null || event.originalKey().isBlank()) {
            return;
        }
        try {
            storageService.delete(event.originalKey());
        } catch (RuntimeException e) {
            log.warn("删除图片对象文件失败: imageId={}, key={}, error={}",
                    event.imageId(), event.originalKey(), e.getMessage());
        }
        // 同步清理同目录的派生文件（thumb / blur），不存在视为成功；legacyPreview 用于清理 V25 之前残留的预览图文件
        for (String variant : new String[]{
                ImageFile.VARIANT_THUMB, ImageFile.VARIANT_BLUR, LEGACY_PREVIEW_VARIANT}) {
            String derivedKey = ImageFile.derivativeKey(event.originalKey(), variant);
            try {
                storageService.delete(derivedKey);
            } catch (RuntimeException e) {
                log.warn("删除派生图片文件失败: imageId={}, key={}, error={}",
                        event.imageId(), derivedKey, e.getMessage());
            }
        }
    }
}
