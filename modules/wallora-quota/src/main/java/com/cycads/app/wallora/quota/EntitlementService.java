package com.cycads.app.wallora.quota;

/**
 * 权益判定（方案 5.5 预留口子）。
 *
 * <p>首版恒返回 free 档，但接口形态一次做对：客户端只按 {@link Entitlement#tier()} 渲染，
 * 不硬编码「是否 VIP」的判断分支；阶段 5 只替换实现，不改接口、不改包结构、不改客户端。
 */
public interface EntitlementService {

    /**
     * @param userId 已登录用户 id；游客传 null
     * @return 当前档位与额度
     */
    Entitlement check(Long userId);

    /**
     * @param tier         档位标识：free | vip
     * @param dailyQuota   每日下载额度
     * @param maxVariant   可下载的最高分辨率档位
     */
    record Entitlement(String tier, int dailyQuota, String maxVariant) {
    }
}
