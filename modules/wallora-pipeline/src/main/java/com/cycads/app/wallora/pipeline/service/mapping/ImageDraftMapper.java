package com.cycads.app.wallora.pipeline.service.mapping;

import com.cycads.app.wallora.content.domain.ImageDraft;
import com.cycads.app.wallora.ingest.model.NormalizedItem;
import com.cycads.app.wallora.ingest.model.RightsFlags;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ReportingPolicy;

import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 入库模型映射：{@link NormalizedItem} → 内容域 {@link ImageDraft}。
 *
 * <p>用 MapStruct 生成实现，业务侧不再手写逐字段拷贝。字段映射规则集中在本接口：
 * <ul>
 *   <li>同名字段（source / externalId / width / height / mediaType / license 等）自动映射；</li>
 *   <li>{@code rightsFlags}（RightsFlags）→ JSON 契约 Map，键名与内容域判断位一致；</li>
 *   <li>{@code provenance}（JSON 字符串）→ Map，非 JSON 原文时按 {@code raw} 留存；</li>
 *   <li>title 为空时给 "Untitled"，其余列宽截断交给 {@code Image.create} 统一处理。</li>
 * </ul>
 */
@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.IGNORE)
public interface ImageDraftMapper {

    @Mapping(target = "title", source = "item.title", defaultValue = "Untitled")
    @Mapping(target = "rightsFlags", source = "item.rightsFlags")
    @Mapping(target = "provenance", source = "item.provenance")
    @Mapping(target = "fetchedAt", source = "fetchedAt")
    @Mapping(target = "originalKey", source = "originalKey")
    @Mapping(target = "categoryId", source = "categoryId")
    ImageDraft toDraft(NormalizedItem item, String originalKey, OffsetDateTime fetchedAt, Long categoryId);

    /** 兼容旧调用：不带分类归档。 */
    default ImageDraft toDraft(NormalizedItem item, String originalKey, OffsetDateTime fetchedAt) {
        return toDraft(item, originalKey, fetchedAt, null);
    }

    /** 权限位转存库/快照用的键值对；业务判断只看这些布尔位。 */
    default Map<String, Object> toRightsMap(RightsFlags r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("canCommercial", r.canCommercial());
        m.put("canRedistribute", r.canRedistribute());
        m.put("canModify", r.canModify());
        m.put("attributionRequired", r.attributionRequired());
        putIfPresent(m, "territory", r.territory());
        putIfPresent(m, "channelLimit", r.channelLimit());
        putIfPresent(m, "expiresAt", r.expiresAt());
        return m;
    }

    /** provenance 字符串解析为 Map；非 JSON 时按 raw 原文留存，不丢举证信息。 */
    default Map<String, Object> toProvenanceMap(String provenanceJson) {
        if (provenanceJson == null || provenanceJson.isBlank()) {
            return null;
        }
        try {
            Object parsed = JsonHolder.MAPPER.readValue(provenanceJson, Object.class);
            if (parsed instanceof Map<?, ?> raw) {
                Map<String, Object> out = new LinkedHashMap<>();
                raw.forEach((k, v) -> out.put(String.valueOf(k), v));
                return out;
            }
        } catch (Exception ignored) {
            // 落到下面的原文留存
        }
        return Map.of("raw", provenanceJson);
    }

    /** 写入 {@code ingest_items.normalized} 的快照：适配器输出契约的完整留档。 */
    default Map<String, Object> snapshot(NormalizedItem n) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("source", n.source());
        m.put("externalId", n.externalId());
        putIfPresent(m, "title", n.title());
        putIfPresent(m, "author", n.author());
        putIfPresent(m, "sourcePage", n.sourcePage());
        m.put("width", n.width());
        m.put("height", n.height());
        m.put("mediaType", n.mediaType());
        putIfPresent(m, "license", n.license());
        putIfPresent(m, "licenseUrl", n.licenseUrl());
        putIfPresent(m, "categoryHint", n.categoryHint());
        if (n.tags() != null && !n.tags().isEmpty()) {
            m.put("tags", n.tags());
        }
        m.put("rightsFlags", toRightsMap(n.rightsFlags()));
        return m;
    }

    private static void putIfPresent(Map<String, Object> m, String key, String value) {
        if (value != null && !value.isBlank()) {
            m.put(key, value);
        }
    }

    /** 懒加载共享 ObjectMapper，避免每次映射都新建。 */
    final class JsonHolder {
        static final ObjectMapper MAPPER = new ObjectMapper();

        private JsonHolder() {
        }
    }
}
