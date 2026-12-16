package com.cycads.app.wallora.dev;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 本地开发素材注入配置（默认关闭，绝不在生产开启）。
 *
 * @param enabled 是否执行注入
 * @param dir     素材目录（含 manifest.json 或按分类 slug 分目录的图片文件）
 * @param source  写入 images.source 的来源标识，external_id 取相对路径
 */
@ConfigurationProperties(prefix = "wallora.dev.seed")
public record LocalSeedProperties(boolean enabled, String dir, String source) {

    public LocalSeedProperties {
        dir = (dir == null || dir.isBlank()) ? "../../data/seed/ai" : dir;
        source = (source == null || source.isBlank()) ? "local-ai" : source;
    }
}
