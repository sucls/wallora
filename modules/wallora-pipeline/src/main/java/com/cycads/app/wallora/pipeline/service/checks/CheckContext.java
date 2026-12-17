package com.cycads.app.wallora.pipeline.service.checks;

import com.cycads.app.wallora.ingest.model.FetchedAsset;
import com.cycads.app.wallora.ingest.model.NormalizedItem;

/** 校验上下文：规范化条目 + 取回的原图（文件大小校验需要字节）。 */
public record CheckContext(NormalizedItem item, FetchedAsset asset) {
}
