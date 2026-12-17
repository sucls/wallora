package com.cycads.app.wallora.pipeline.service.checks;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/** 权利位检查：缺权利位无法判断能否分发。入库前置条件（Image.create 强制 rightsFlags 非空），不可停用。 */
@Component
@Order(1)
public class RightsPresentCheck implements IngestCheck {

    @Override
    public CheckDefinition definition() {
        return new CheckDefinition("rights-present", "权利位检查",
                "缺少权利位时无法判断能否分发，拒绝入库", true, true, List.of());
    }

    @Override
    public String check(CheckContext context, Map<String, Object> params) {
        return context.item().rightsFlags() == null ? "缺少权利位：无法判断能否分发" : null;
    }
}
