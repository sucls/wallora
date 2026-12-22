package com.cycads.app.wallora.pipeline.service.checks;

import com.cycads.app.wallora.pipeline.error.PipelineException;
import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.common.error.ErrorCode;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** 校验组件注册表：持有全部组件，按 @Order 顺序对启用的组件逐个执行，返回第一个拒绝原因。 */
@Component
public class IngestCheckRegistry {

    /** 管道运行时视角：组件是否启用 + 生效参数。 */
    public record EffectiveCheck(boolean enabled, Map<String, Object> params) {
    }

    private final List<IngestCheck> checks;
    private final Map<String, IngestCheck> byKey;

    public IngestCheckRegistry(List<IngestCheck> checks) {
        this.checks = List.copyOf(checks);
        this.byKey = this.checks.stream().collect(Collectors.toUnmodifiableMap(
                c -> c.definition().key(), c -> c));
    }

    public List<IngestCheck> checks() {
        return checks;
    }

    public IngestCheck require(String key) {
        IngestCheck check = byKey.get(key);
        if (check == null) {
            throw PipelineException.badRequest("未知校验组件: " + key);
        }
        return check;
    }

    /** 依次运行启用中的组件，返回第一个拒绝原因；全部通过返回 null。 */
    public String evaluate(CheckContext context, Map<String, EffectiveCheck> configs) {
        for (IngestCheck check : checks) {
            EffectiveCheck config = configs.get(check.definition().key());
            if (config == null || !config.enabled()) {
                continue;
            }
            String rejection = check.check(context, config.params());
            if (rejection != null) {
                return rejection;
            }
        }
        return null;
    }
}
