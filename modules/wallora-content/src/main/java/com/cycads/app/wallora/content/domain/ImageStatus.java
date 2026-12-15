package com.cycads.app.wallora.content.domain;

/**
 * 内容状态。上架前必须经审核闸门，适配器不得直接把内容置为 PUBLISHED。
 *
 * <p>{@link #PRIVATE} 是非公开归档态：权利不可分发的素材（如禁止在壁纸平台再分发的图库来源）
 * 入库即进入此态，不参与审核，也永不可上架。
 */
public enum ImageStatus {
    PENDING_REVIEW,
    PUBLISHED,
    REJECTED,
    DISABLED,
    PRIVATE
}
