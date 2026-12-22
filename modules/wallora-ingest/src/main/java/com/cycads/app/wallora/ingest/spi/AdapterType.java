package com.cycads.app.wallora.ingest.spi;

/** 适配器类型（方案 6.2 + ADR-009 新增 PUSH），与 sources.adapter_type 取值一致。 */
public enum AdapterType {
    /** 官方 API 检索：Cleveland、NASA、The Met。 */
    API,
    /** 站点 HTML 解析：需可配置选择器，容忍结构变更。 */
    SITE,
    /** 用户或运营上传：必须人工确权，不接受自动上架。 */
    UPLOAD,
    /** 本地/挂载目录扫描：无元数据，需人工补标。 */
    DIRECTORY,
    /** 模型生成：差异仅在 acquire 段，必须记录 provenance。 */
    GENERATE,
    /** Push 推送通道（ADR-009）：Chrome 扩展等客户端上传字节或提交图片 URL，入库为 PRIVATE。 */
    PUSH
}
