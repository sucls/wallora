package com.cycads.app.wallora.pipeline.service.checks;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/** 尺寸合法性：宽高必须为正。入库前置条件（Image.create 强制宽高为正），不可停用。 */
@Component
@Order(2)
public class DimensionsValidCheck implements IngestCheck {

    @Override
    public CheckDefinition definition() {
        return new CheckDefinition("dimensions-valid", "尺寸合法性",
                "宽高必须为正数，否则无法落库与派生", true, true, List.of());
    }

    @Override
    public String check(CheckContext context, Map<String, Object> params) {
        int w = context.item().width();
        int h = context.item().height();
        return w <= 0 || h <= 0 ? "尺寸非法: " + w + "x" + h : null;
    }
}
