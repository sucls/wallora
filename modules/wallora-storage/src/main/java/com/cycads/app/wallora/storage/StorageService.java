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

    /**
     * 生成带「下载」语义的地址：本地实现复用签名地址并追加 {@code download=1}（由 /files 接口设置附件头），
     * S3 实现改用 response-content-disposition 预签名，保证切换存储后下载链路自动生效。
     */
    default String downloadUrl(String key, long ttlSeconds) {
        String url = signedUrl(key, ttlSeconds);
        return url + (url.contains("?") ? "&" : "?") + "download=1";
    }

    /** 删除；不存在视为成功（幂等）。 */
    void delete(String key);

    /** 是否存在。 */
    boolean exists(String key);

    /** 提供方标识，写入 cms_image_files.storage_provider。 */
    String provider();

    /**
     * 校验有时效访问地址的签名（本地 HMAC 实现）。非本地直出实现返回 false。
     * 供 {@code /files/**} 文件下发接口调用。
     */
    default boolean verifySignature(String key, long exp, String sig) {
        return false;
    }

    /**
     * 服务端代理下发时读取对象字节。默认不支持（OSS/CDN 场景由客户端直连签名地址，不经服务端）。
     */
    default byte[] read(String key) {
        throw new UnsupportedOperationException("当前存储实现不支持直接读取: " + provider());
    }
}
