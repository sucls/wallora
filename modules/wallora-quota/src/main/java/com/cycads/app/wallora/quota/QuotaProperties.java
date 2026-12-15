package com.cycads.app.wallora.quota;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 配额与档位配置。首版免费，值集中在此，阶段 5 改数据不改代码（方案 5.5）。
 *
 * @param guestDaily 游客每日可下载张数
 * @param userDaily  注册用户每日可下载张数
 * @param maxVariant 免费档最高分辨率档位
 */
@ConfigurationProperties(prefix = "wallora.quota")
public record QuotaProperties(
        int guestDaily,
        int userDaily,
        String maxVariant
) {
    public QuotaProperties {
        guestDaily = guestDaily <= 0 ? 3 : guestDaily;
        userDaily = userDaily <= 0 ? 10 : userDaily;
        maxVariant = (maxVariant == null || maxVariant.isBlank()) ? "hd1080" : maxVariant;
    }
}
