package com.cycads.app.wallora.storage.admin;

import java.util.List;

/**
 * 本地 → S3 同步结果。
 *
 * @param scanned       扫描到的本地对象数
 * @param uploaded      本次上传数
 * @param skipped       目标已存在且大小一致而跳过数
 * @param failed        失败数
 * @param bytesUploaded 本次上传字节数
 * @param failures      失败明细（最多 50 条）
 * @param elapsedMs     耗时（毫秒）
 */
public record SyncReport(
        int scanned,
        int uploaded,
        int skipped,
        int failed,
        long bytesUploaded,
        List<String> failures,
        long elapsedMs
) {
}
