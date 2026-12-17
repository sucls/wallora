package com.cycads.app.wallora.pipeline.service.checks;

import com.cycads.app.wallora.pipeline.service.IngestProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/** 最小长边：长边低于阈值拒绝入库；默认值取 wallora.ingest.min-long-side。 */
@Component
@Order(3)
@RequiredArgsConstructor
public class MinLongSideCheck implements IngestCheck {

    private final IngestProperties properties;

    @Override
    public CheckDefinition definition() {
        return new CheckDefinition("min-long-side", "最小长边",
                "长边低于阈值拒绝入库；做 1080p 派生建议 ≥ 1200",
                false, true,
                List.of(new ParamDef("min-long-side", "int", properties.minLongSide(), 1, null)));
    }

    @Override
    public String check(CheckContext context, Map<String, Object> params) {
        int min = Params.toInt(params, "min-long-side", properties.minLongSide());
        int longSide = context.item().longSide();
        return longSide < min ? "分辨率不足: 长边 " + longSide + " < " + min : null;
    }
}
