package com.cycads.app.wallora.ingest.adapter.site;

import com.cycads.app.wallora.ingest.support.SourceKeys;
import com.cycads.app.wallora.ingest.model.SyncPolicy;

/**
 * 站点型适配器的声明式配置：一个站点一份配置，不写一个 Java 类。
 *
 * <p>字段含义见方案 6.2.1。默认值刻意保守：
 * 权利默认为「不可再分发」（{@code redistributable=false}）、需署名、单页抓取、带抓取间隔；
 * 且 {@code license} 必填——不允许「忘记填许可」的站点上线抓取。
 */
public record SiteProfile(
        String name,
        String displayName,
        String listUrlTemplate,
        String itemSelector,
        String linkSelector,
        String linkAttr,
        String imageSelector,
        String imageAttr,
        String titleSelector,
        String authorSelector,
        String detailImageSelector,
        String detailImageAttr,
        int maxPages,
        String userAgent,
        String license,
        String licenseUrl,
        boolean redistributable,
        Boolean attributionRequired,
        Long delayMs,
        /** 定时采集策略（可选）；写了 sync 块即参与调度，enabled=false 可关闭。 */
        SyncPolicy sync
) {
    public static final String DEFAULT_USER_AGENT = "WalloraBot/0.1 (+https://wallora.example/bot)";

    public SiteProfile {
        if (!SourceKeys.isValid(name)) {
            throw new IllegalArgumentException("站点 name 不合法（小写字母/数字/-/_，2-63 位）: " + name);
        }
        if (listUrlTemplate == null || listUrlTemplate.isBlank()) {
            throw new IllegalArgumentException("站点 " + name + " 缺少 listUrlTemplate");
        }
        if (itemSelector == null || itemSelector.isBlank()) {
            throw new IllegalArgumentException("站点 " + name + " 缺少 itemSelector");
        }
        if (license == null || license.isBlank()) {
            throw new IllegalArgumentException("站点 " + name + " 必须填写 license（用于举证与展示）");
        }
        displayName = (displayName == null || displayName.isBlank()) ? name : displayName;
        linkSelector = (linkSelector == null || linkSelector.isBlank()) ? "a[href]" : linkSelector;
        linkAttr = (linkAttr == null || linkAttr.isBlank()) ? "href" : linkAttr;
        imageSelector = (imageSelector == null || imageSelector.isBlank()) ? "img" : imageSelector;
        imageAttr = (imageAttr == null || imageAttr.isBlank()) ? "src" : imageAttr;
        detailImageAttr = (detailImageAttr == null || detailImageAttr.isBlank()) ? "src" : detailImageAttr;
        maxPages = maxPages <= 0 ? 1 : maxPages;
        userAgent = (userAgent == null || userAgent.isBlank()) ? DEFAULT_USER_AGENT : userAgent;
    }

    /** 是否要求署名：未显式配置时默认 true。 */
    public boolean requiresAttribution() {
        return attributionRequired == null || attributionRequired;
    }

    /** 两次请求的间隔；未配置默认 800ms，显式配 0 可用于测试。 */
    public long pauseMs() {
        return delayMs == null ? 800L : Math.max(0L, delayMs);
    }
}
