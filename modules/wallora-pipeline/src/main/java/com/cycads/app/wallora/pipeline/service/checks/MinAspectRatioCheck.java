package com.cycads.app.wallora.pipeline.service.checks;

import com.cycads.app.wallora.pipeline.service.IngestProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/** 最小高宽比：h/w 低于阈值拒绝；默认值取 wallora.ingest.min-aspect-ratio。 */
@Component
@Order(4)
@RequiredArgsConstructor
public class MinAspectRatioCheck implements IngestCheck {

    private final IngestProperties properties;

    @Override
    public CheckDefinition definition() {
        return new CheckDefinition("min-aspect-ratio", "最小高宽比",
                "h/w 低于阈值拒绝；手机竖版画布（9:19.5）建议 ≥ 0.85",
                false, true,
                List.of(new ParamDef("min-aspect-ratio", "double", properties.minAspectRatio(), 0.0001, null)));
    }

    @Override
    public String check(CheckContext context, Map<String, Object> params) {
        double min = Params.toDouble(params, "min-aspect-ratio", properties.minAspectRatio());
        double ratio = context.item().aspectRatio();
        return ratio < min ? String.format("比例不符: h/w=%.2f < %.2f", ratio, min) : null;
    }
}
