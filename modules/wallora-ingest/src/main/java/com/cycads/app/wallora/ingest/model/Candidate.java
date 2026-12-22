package com.cycads.app.wallora.ingest.model;

import com.cycads.app.wallora.ingest.error.IngestException;
import java.util.Map;

/**
 * 采集候选：只描述「要取什么」，不含已取回的内容。
 *
 * <p>刻意与 {@link NormalizedItem} 分开：API 型只需给出外部 ID，目录型给出文件路径，
 * 生成型给出 prompt 与 seed，九段管道才能对所有来源一视同仁（见方案 6.2）。
 *
 * @param externalId 源内唯一标识；与 source 组成幂等键
 * @param ref        适配器自行解释的引用（objectID / 路径 / 生成任务 id）
 * @param hints      轻量元数据（标题、作者、比例等），可为空
 */
public record Candidate(
        String externalId,
        String ref,
        Map<String, String> hints
) {
    public Candidate {
        if (externalId == null || externalId.isBlank()) {
            throw IngestException.illegalArgument("externalId 不可为空：它是幂等键的一半");
        }
        hints = hints == null ? Map.of() : Map.copyOf(hints);
    }
}
