package com.cycads.app.wallora.pipeline.service.mapping;

import com.cycads.app.wallora.content.domain.ImageDraft;
import com.cycads.app.wallora.ingest.model.NormalizedItem;
import com.cycads.app.wallora.ingest.model.RightsFlags;
import com.cycads.app.wallora.ingest.support.ImageMetadataExtractor;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;
import org.mapstruct.ReportingPolicy;

import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 入库模型映射：{@link NormalizedItem} + 元信息富化结果 → 内容域 {@link ImageDraft}。
 *
 * <p>用 MapStruct 生成实现，业务侧不再手写逐字段拷贝。字段映射规则集中在本接口：
 * <ul>
 *   <li>同名字段（source / externalId / width / height / mediaType / license 等）自动映射；</li>
 *   <li>{@code rightsFlags}（RightsFlags）→ JSON 契约 Map，键名与内容域判断位一致；</li>
 *   <li>{@code provenance}（JSON 字符串 + extra）→ Map，exclude extra 写入 {@code remote}；
 *       非 JSON 原文时按 {@code raw} 留存；</li>
 *   <li>{@code originalUrl / contentType / fileSize / sha256 / imageMeta} 来自适配器与
 *       {@link ImageMetadataExtractor} 的富化结果（ADR-009）；</li>
 *   <li>title 为空时给 "Untitled"，其余列宽截断交给 {@code Image.create} 统一处理。</li>
 * </ul>
 */
@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.IGNORE)
public interface ImageDraftMapper {

    @Mapping(target = "title", source = "item.title", defaultValue = "Untitled")
    @Mapping(target = "rightsFlags", source = "item.rightsFlags")
    @Mapping(target = "provenance", source = "item", qualifiedByName = "provenanceWithExtra")
    @Mapping(target = "originalUrl", source = "item.originalUrl")
    @Mapping(target = "fetchedAt", source = "fetchedAt")
    @Mapping(target = "originalKey", source = "originalKey")
    @Mapping(target = "categoryId", source = "categoryId")
    @Mapping(target = "contentType", source = "asset.contentType")
    @Mapping(target = "fileSize", source = "asset.sizeBytes")
    @Mapping(target = "sha256", source = "asset.sha256")
    @Mapping(target = "imageMeta", source = "asset.metadata")
    ImageDraft toDraft(NormalizedItem item, String originalKey, OffsetDateTime fetchedAt, Long categoryId,
                       ImageMetadataExtractor.AssetInfo asset);

    /** 兼容旧调用：不带元信息富化。 */
    default ImageDraft toDraft(NormalizedItem item, String originalKey, OffsetDateTime fetchedAt, Long categoryId) {
        return toDraft(item, originalKey, fetchedAt, categoryId, null);
    }

    /** 兼容旧调用：不带分类归档与元信息富化。 */
    default ImageDraft toDraft(NormalizedItem item, String originalKey, OffsetDateTime fetchedAt) {
        return toDraft(item, originalKey, fetchedAt, null, null);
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

    /** 适配器 provenance + 来源侧扩展属性 extra → 最终 provenance（extra 进 remote 子对象）。 */
    @Named("provenanceWithExtra")
    default Map<String, Object> provenanceWithExtra(NormalizedItem item) {
        Map<String, Object> base = toProvenanceMap(item.provenance());
        Map<String, Object> out = base == null ? new LinkedHashMap<>() : new LinkedHashMap<>(base);
        if (item.extra() != null && !item.extra().isEmpty()) {
            out.put("remote", new LinkedHashMap<>(item.extra()));
        }
        return out.isEmpty() ? null : out;
    }

    /** 写入 {@code ingest_items.normalized} 的快照：适配器输出契约的完整留档。 */
    default Map<String, Object> snapshot(NormalizedItem n) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("source", n.source());
        m.put("externalId", n.externalId());
        putIfPresent(m, "title", n.title());
        putIfPresent(m, "author", n.author());
        putIfPresent(m, "sourcePage", n.sourcePage());
        putIfPresent(m, "originalUrl", n.originalUrl());
        m.put("width", n.width());
        m.put("height", n.height());
        m.put("mediaType", n.mediaType());
        putIfPresent(m, "license", n.license());
        putIfPresent(m, "licenseUrl", n.licenseUrl());
        putIfPresent(m, "categoryHint", n.categoryHint());
        putIfPresent(m, "provenance", n.provenance());
        if (n.extra() != null && !n.extra().isEmpty()) {
            m.put("extra", n.extra());
        }
        if (n.tags() != null && !n.tags().isEmpty()) {
            m.put("tags", n.tags());
        }
        m.put("rightsFlags", toRightsMap(n.rightsFlags()));
        return (Map<String, Object>) sanitizeJson(m);
    }

    /** PostgreSQL jsonb 不接受 \u0000：清洗快照里的控制字符，避免单条脏数据让整批事务回滚。 */
    @SuppressWarnings("unchecked")
    private static Object sanitizeJson(Object value) {
        if (value instanceof String s) {
            StringBuilder sb = null;
            for (int i = 0; i < s.length(); i++) {
                char c = s.charAt(i);
                boolean bad = c == '\u0000' || (c < 0x20 && c != '\t' && c != '\n' && c != '\r');
                if (bad) {
                    if (sb == null) {
                        sb = new StringBuilder(s.length());
                        sb.append(s, 0, i);
                    }
                } else if (sb != null) {
                    sb.append(c);
                }
            }
            return sb == null ? s : sb.toString();
        }
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> out = new LinkedHashMap<>();
            map.forEach((k, v) -> out.put(String.valueOf(k), sanitizeJson(v)));
            return out;
        }
        if (value instanceof java.util.List<?> list) {
            return list.stream().map(ImageDraftMapper::sanitizeJson).toList();
        }
        return value;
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
