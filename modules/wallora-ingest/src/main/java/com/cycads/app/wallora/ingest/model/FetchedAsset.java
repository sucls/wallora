package com.cycads.app.wallora.ingest.model;

/**
 * 取回的二进制与原始元数据。
 *
 * @param bytes       原图字节
 * @param contentType MIME，未知时给 application/octet-stream
 * @param rawMeta     原始响应（序列化后落 raw_key），用于规则变更后重放
 */
public record FetchedAsset(
        byte[] bytes,
        String contentType,
        String rawMeta
) {
}
