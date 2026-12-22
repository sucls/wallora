package com.cycads.app.wallora.ingest.spi;

import java.util.List;
import java.util.Map;

/**
 * Push 通道收件箱端口（ADR-009）：由 {@code ingest} 模块定义，{@code pipeline} 模块基于
 * {@code ingest_push_inbox} 表与对象存储实现并经 Spring 注入。
 *
 * <p>端口倒置保证 {@code ingest} 不依赖 JPA / 存储模块，与 {@code AdapterDefinitionProvider} 同构。
 */
public interface PushInboxPort {

    /** 待处理条目（按 id 升序，最多 limit 条）。 */
    List<PushItem> findPending(int limit);

    /** 读取上传模式下暂存的图片字节；不存在时返回 null。 */
    byte[] loadStagedBytes(String stagedKey);

    /** 条目已成功取回图片：标记处理完成并清理暂存对象（幂等，不存在则忽略）。 */
    void markProcessed(Long id, String stagedKey);

    /** 条目取图失败：记录最近错误并保留待处理状态（下次采集重试）。 */
    void markFailed(Long id, String error);

    /**
     * 收件箱条目。
     *
     * @param id           收件箱行 ID（作为 Candidate.ref）
     * @param externalId   幂等键：bytes 模式为图片内容 SHA-256，URL 模式为 pageUrl+originalUrl 的 SHA-256
     * @param originalUrl  原图地址（URL 模式必填；bytes 模式为来源页图片地址，可为空）
     * @param contentType  声明的 MIME（可为空，管道会用魔数再次探测）
     * @param stagedKey    bytes 模式暂存对象 key；URL 模式为空
     * @param payload      扩展元信息（pageUrl / pageTitle / alt / naturalWidth / naturalHeight /
     *                     referrer / capturedAt / extensionVersion / mode）
     */
    record PushItem(Long id, String externalId, String originalUrl, String contentType,
                    String stagedKey, Map<String, Object> payload) {
    }
}
