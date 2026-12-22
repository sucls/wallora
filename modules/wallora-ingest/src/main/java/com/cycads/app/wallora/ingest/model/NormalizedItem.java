package com.cycads.app.wallora.ingest.model;

import lombok.Builder;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 规范化条目：所有适配器的唯一输出契约。
 *
 * <p>适配器不得自定义字段。分类不放这里——归档口径统一由管道第 8 段决定，
 * 适配器最多通过 {@code categoryHint} 提供线索（见方案 6.2）。
 *
 * @param source        对应 sources.name
 * @param externalId    源内唯一标识，与 source 组成幂等键
 * @param title         标题，可空
 * @param author        作者或机构，可空
 * @param sourcePage    来源页 URL，用于举证与回查
 * @param width         像素宽
 * @param height        像素高
 * @param mediaType     目前恒为 image；为视频壁纸预留但不做分支
 * @param license       许可名称，仅作展示，判断一律用 rightsFlags
 * @param licenseUrl    许可条款地址
 * @param rightsFlags   权限位
 * @param categoryHint  分类线索，可为空；最终归类权在管道
 * @param provenance    溯源信息（生成型必填 model / prompt / seed / attempt_count）
 * @param tags          标签线索：{@code "type:name"}（type ∈ style/subject/color/place），
 *                      未带类型前缀按 subject；由管道统一入库，适配器可为空
 * @param originalUrl   原图下载地址（来源侧 URL，可为空；目录源无此字段）
 * @param extra         来源侧扩展属性（任意键值，映射时并入 {@code provenance.remote}）
 */
@Builder
public record NormalizedItem(
        String source,
        String externalId,
        String title,
        String author,
        String sourcePage,
        int width,
        int height,
        String mediaType,
        String license,
        String licenseUrl,
        RightsFlags rightsFlags,
        String categoryHint,
        String provenance,
        List<String> tags,
        String originalUrl,
        Map<String, Object> extra
) {
    public NormalizedItem {
        mediaType = (mediaType == null || mediaType.isBlank()) ? "image" : mediaType;
        tags = tags == null ? List.of()
                : tags.stream().filter(t -> t != null && !t.isBlank()).toList();
        originalUrl = (originalUrl == null || originalUrl.isBlank()) ? null : originalUrl.trim();
        extra = extra == null || extra.isEmpty()
                ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(extra));
    }

    /** 长边像素，用于分辨率门槛判断。 */
    public int longSide() {
        return Math.max(width, height);
    }

    /** 高宽比，0.85 以上视为竖版或近方形（见方案 3.3 第 9 条）。 */
    public double aspectRatio() {
        return width <= 0 ? 0d : (double) height / (double) width;
    }
}
