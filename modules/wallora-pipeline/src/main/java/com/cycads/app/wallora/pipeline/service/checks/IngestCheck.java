package com.cycads.app.wallora.pipeline.service.checks;

import java.util.List;
import java.util.Map;

/**
 * 入库校验组件：一段可独立启停、可配参数的校验。
 * check 返回 null 表示通过，否则为拒绝原因（写入 ingest_items.last_error）。
 */
public interface IngestCheck {

    CheckDefinition definition();

    String check(CheckContext context, Map<String, Object> params);

    /** 组件元数据：管理端列表与参数表单的来源。 */
    record CheckDefinition(
            String key,
            String name,
            String description,
            boolean mandatory,
            boolean enabledByDefault,
            List<ParamDef> params
    ) {
    }

    /** 参数定义；min/max 为 null 表示不限。defaultValue 绑定 IngestProperties。 */
    record ParamDef(String name, String type, Number defaultValue, Number min, Number max) {
    }
}
