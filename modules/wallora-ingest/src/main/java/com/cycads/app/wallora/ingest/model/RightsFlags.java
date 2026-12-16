package com.cycads.app.wallora.ingest.model;

/**
 * 许可权限位（见方案 6.1）。
 *
 * <p>业务层只判断这些布尔位，永不判断来源名或许可字符串。这样接入商业采购授权、
 * 自有生成、UGC 时只需要填数据，不需要改业务代码。
 *
 * @param canCommercial      能否用于付费产品
 * @param canRedistribute    能否作为内容库对外分发；壁纸业务的核心位
 * @param canModify          能否裁切、调色、二次创作
 * @param attributionRequired 是否强制署名，客户端据此展示作者
 * @param territory          地域限制，null 表示全球
 * @param channelLimit       渠道限制，null 表示不限
 * @param expiresAt          授权到期时间（ISO-8601），null 表示永久
 */
public record RightsFlags(
        boolean canCommercial,
        boolean canRedistribute,
        boolean canModify,
        boolean attributionRequired,
        String territory,
        String channelLimit,
        String expiresAt
) {
    /** 公有领域 / CC0：全集权限，无署名要求。 */
    public static RightsFlags publicDomain() {
        return new RightsFlags(true, true, true, false, null, null, null);
    }

    /** 自有创作（AI 生成、自摄）：全集权限，版权归己。 */
    public static RightsFlags ownWork() {
        return new RightsFlags(true, true, true, false, null, null, null);
    }

    /**
     * 权利不明的第三方素材（上传、目录扫描的默认值）。
     * 刻意不给分发权：必须人工确权后才能上架。
     */
    public static RightsFlags unknown() {
        return new RightsFlags(false, false, false, true, null, null, null);
    }

    /**
     * 禁止再分发的图库来源（Unsplash / Pexels / Pixabay 等）：
     * 允许内部留存与参考，但不得对外分发、不得商业使用、不得二次创作。
     *
     * <p>配合内容域的 visibility=PRIVATE 使用：入库即非公开，永不进入审核与公开列表。
     */
    public static RightsFlags restricted() {
        return new RightsFlags(false, false, false, true, null, null, null);
    }

    /** 是否满足壁纸业务的最低上架条件。 */
    public boolean distributable() {
        return canCommercial && canRedistribute && canModify;
    }
}
