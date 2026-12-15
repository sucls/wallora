package com.cycads.app.wallora.storage;

/**
 * 存储抽象（方案 7.7）。业务代码只经此接口读写文件，不直接调 OSS SDK、不拼本地路径。
 *
 * <p>两条必须守住的规则：
 * <ol>
 *   <li>数据库只存 object key，不存 URL —— URL 一律由 {@link #signedUrl} 现算；</li>
 *   <li>切换 OSS 只换实现与配置，不改调用方。</li>
 * </ol>
 */
public interface StorageService {

    /** 写入并返回 object key。key 由调用方给定，实现不得改写。 */
    String put(String key, byte[] bytes, String contentType);

    /** 生成有时效的可访问地址；本地用 HMAC 签名，OSS 用厂商签名。 */
    String signedUrl(String key);

    /** 生成指定有效期的地址。 */
    String signedUrl(String key, long ttlSeconds);

    /** 删除；不存在视为成功（幂等）。 */
    void delete(String key);

    /** 是否存在。 */
    boolean exists(String key);

    /** 提供方标识，写入 image_files.storage_provider。 */
    String provider();
}
