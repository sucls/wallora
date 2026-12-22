package com.cycads.app.wallora.pipeline.service;

import com.cycads.app.wallora.pipeline.error.PipelineException;
import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.common.error.ErrorCode;
import com.cycads.app.wallora.pipeline.domain.IngestCheckConfigEntity;
import com.cycads.app.wallora.pipeline.query.IngestCheckConfigRepository;
import com.cycads.app.wallora.pipeline.service.checks.IngestCheck;
import com.cycads.app.wallora.pipeline.service.checks.IngestCheckRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 校验组件配置：解析「库内行 > 组件默认值」的生效配置，并做带校验的写入。
 *
 * <p>PUT 语义：enabled/params 为 null 表示保持不变；params 一旦提供即整体替换
 * （必须是该组件全部定义参数的完整合法集合），只传 enabled 不触发参数校验。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class IngestCheckConfigService {

    /** 管理端列表视图：元数据 + 生效值 + 默认值。 */
    public record CheckView(
            String key,
            String name,
            String description,
            boolean mandatory,
            boolean enabled,
            Map<String, Object> params,
            Map<String, Object> defaults,
            List<IngestCheck.ParamDef> paramDefs,
            OffsetDateTime updatedAt
    ) {
    }

    private final IngestCheckConfigRepository repository;
    private final IngestCheckRegistry registry;

    public List<CheckView> list() {
        Map<String, IngestCheckConfigEntity> rows = rowsByKey();
        return registry.checks().stream()
                .map(check -> toView(check, rows.get(check.definition().key())))
                .toList();
    }

    /** 每个批次开始时解析一次：库内配置覆盖组件默认值（缺行用默认）。 */
    public Map<String, IngestCheckRegistry.EffectiveCheck> effectiveConfigs() {
        log.trace("读取入库校验生效配置");
        Map<String, IngestCheckConfigEntity> rows = rowsByKey();
        Map<String, IngestCheckRegistry.EffectiveCheck> out = new LinkedHashMap<>();
        for (IngestCheck check : registry.checks()) {
            IngestCheckConfigEntity row = rows.get(check.definition().key());
            IngestCheck.CheckDefinition def = check.definition();
            boolean enabled = row != null ? row.isEnabled() : def.enabledByDefault();
            Map<String, Object> params = row != null && !row.getParams().isEmpty()
                    ? row.getParams() : defaultsOf(def);
            out.put(def.key(), new IngestCheckRegistry.EffectiveCheck(enabled, params));
        }
        return Collections.unmodifiableMap(out);
    }

    @Transactional
    public CheckView update(String key, Boolean enabled, Map<String, Object> params) {
        IngestCheck check = registry.require(key);
        IngestCheck.CheckDefinition def = check.definition();
        IngestCheckConfigEntity row = repository.findById(key).orElse(null);

        boolean newEnabled = enabled != null
                ? enabled
                : row != null ? row.isEnabled() : def.enabledByDefault();
        if (def.mandatory() && !newEnabled) {
            throw bad("该组件为入库前置条件，不可停用: " + key);
        }
        Map<String, Object> base = row != null ? row.getParams() : Map.<String, Object>of();
        Map<String, Object> newParams = params != null
                ? validateParams(def, params)
                : base.isEmpty() ? defaultsOf(def) : base;

        IngestCheckConfigEntity saved;
        if (row == null) {
            saved = repository.save(IngestCheckConfigEntity.of(key, newEnabled, newParams));
        } else {
            row.update(newEnabled, newParams);
            saved = repository.save(row);
        }
        return toView(check, saved);
    }

    private CheckView toView(IngestCheck check, IngestCheckConfigEntity row) {
        IngestCheck.CheckDefinition def = check.definition();
        Map<String, Object> defaults = defaultsOf(def);
        boolean enabled = row != null ? row.isEnabled() : def.enabledByDefault();
        Map<String, Object> params = row != null && !row.getParams().isEmpty() ? row.getParams() : defaults;
        return new CheckView(def.key(), def.name(), def.description(), def.mandatory(),
                enabled, params, defaults, def.params(),
                row != null ? row.getUpdatedAt() : null);
    }

    private Map<String, IngestCheckConfigEntity> rowsByKey() {
        return repository.findAll().stream()
                .collect(Collectors.toMap(IngestCheckConfigEntity::getCheckKey, e -> e));
    }

    static Map<String, Object> defaultsOf(IngestCheck.CheckDefinition def) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (IngestCheck.ParamDef param : def.params()) {
            out.put(param.name(), param.defaultValue());
        }
        return Collections.unmodifiableMap(out);
    }

    /** 整体替换校验：参数集合必须与定义完全对齐（不多不少），逐个做类型/范围检查。 */
    private Map<String, Object> validateParams(IngestCheck.CheckDefinition def, Map<String, Object> provided) {
        Set<String> known = def.params().stream()
                .map(IngestCheck.ParamDef::name)
                .collect(Collectors.toSet());
        for (String name : provided.keySet()) {
            if (!known.contains(name)) {
                throw bad("未知参数: " + name + "（组件 " + def.key() + "）");
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        for (IngestCheck.ParamDef param : def.params()) {
            Object value = provided.get(param.name());
            if (value == null) {
                throw bad("缺少参数: " + param.name());
            }
            out.put(param.name(), coerce(def, param, value));
        }
        return Collections.unmodifiableMap(out);
    }

    private Object coerce(IngestCheck.CheckDefinition def, IngestCheck.ParamDef param, Object value) {
        if (!(value instanceof Number number)) {
            throw bad("参数 " + param.name() + " 必须是数字: " + value);
        }
        double v = number.doubleValue();
        if (param.min() != null && v < param.min().doubleValue()) {
            throw bad("参数 " + param.name() + " 不能小于 " + param.min());
        }
        if (param.max() != null && v > param.max().doubleValue()) {
            throw bad("参数 " + param.name() + " 不能大于 " + param.max());
        }
        return switch (param.type()) {
            case "int" -> number.intValue();
            case "long" -> number.longValue();
            case "double" -> number.doubleValue();
            default -> throw bad("未知参数类型: " + param.type() + "（组件 " + def.key() + "）");
        };
    }

    private static BusinessException bad(String message) {
        return PipelineException.badRequest(message);
    }
}
