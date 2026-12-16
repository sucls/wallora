package com.cycads.app.wallora.storage.admin;

/**
 * 存储概览：当前生效的提供方、本地对象统计、S3 目标配置（不回显密钥）。
 *
 * @param provider    当前生效的存储实现（local / s3）
 * @param localRoot   本地存储根目录
 * @param localObjects 本地对象总数
 * @param localBytes  本地对象总字节数
 * @param imageObjects 本地 images/ 前缀对象数
 * @param imageBytes  本地 images/ 前缀字节数
 * @param rawObjects  本地 raw/ 前缀对象数
 * @param rawBytes    本地 raw/ 前缀字节数
 * @param s3          S3 目标配置概览
 */
public record StorageInventory(
        String provider,
        String localRoot,
        long localObjects,
        long localBytes,
        long imageObjects,
        long imageBytes,
        long rawObjects,
        long rawBytes,
        S3Info s3
) {
    /**
     * S3 配置概览。
     *
     * @param configured     是否已配置可用的 bucket 与密钥
     * @param endpoint       服务端点
     * @param region         区域
     * @param bucket         存储桶
     * @param pathStyle           是否 path-style 寻址
     * @param accessKeyHint       Access Key 脱敏提示（只显示前 4 位）
     * @param accessKeyConfigured 是否已配置 Access Key（在线表单留空表示保持不变）
     * @param secretKeyConfigured 是否已配置 Secret Key（接口永不回显）
     */
    public record S3Info(
            boolean configured,
            String endpoint,
            String region,
            String bucket,
            boolean pathStyle,
            String accessKeyHint,
            boolean accessKeyConfigured,
            boolean secretKeyConfigured
    ) {
    }
}
