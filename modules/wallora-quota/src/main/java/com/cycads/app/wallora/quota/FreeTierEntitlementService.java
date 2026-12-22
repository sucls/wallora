package com.cycads.app.wallora.quota;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 首版实现：所有人都是 free 档，仅按登录状态区分额度。
 *
 * <p>阶段 5 接入会员后，替换为查询 quota_memberships 的实现即可；
 * 届时需同时读取 {@code quota_exceeded} 埋点来决定把付费点卡在哪一档。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FreeTierEntitlementService implements EntitlementService {

    private final QuotaProperties properties;

    @Override
    public Entitlement check(Long userId) {
        int quota = userId == null ? properties.guestDaily() : properties.userDaily();
        log.trace("权益判定: userId={} tier=free quota={} maxVariant={}", userId, quota, properties.maxVariant());
        return new Entitlement("free", quota, properties.maxVariant());
    }
}
