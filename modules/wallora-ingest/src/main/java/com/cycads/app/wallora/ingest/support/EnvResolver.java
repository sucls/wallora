package com.cycads.app.wallora.ingest.support;

import com.cycads.app.wallora.ingest.error.IngestException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 把配置里的 {@code ${ENV_NAME}} 解析为环境变量值（API 与 HTML 声明式适配器共用）。
 *
 * <p>密钥（API Key、Token、Cookie）只以环境变量名出现在 YAML / 预设文件 / 数据库配置中，
 * 不落库明文；引用了未设置的变量时立即抛错，而不是把占位符原样发出去。
 */
public final class EnvResolver {

    private static final Pattern ENV = Pattern.compile("\\$\\{([A-Za-z_][A-Za-z0-9_]*)}");

    private EnvResolver() {
    }

    public static Map<String, String> resolve(Map<String, String> raw, String section, String sourceName,
                                              Function<String, String> env) {
        if (raw == null || raw.isEmpty()) {
            return Map.of();
        }
        Map<String, String> out = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : raw.entrySet()) {
            out.put(e.getKey(), resolveValue(e.getValue(), section + "." + e.getKey(), sourceName, env));
        }
        return Collections.unmodifiableMap(out);
    }

    public static String resolveValue(String template, String where, String sourceName,
                                      Function<String, String> env) {
        if (template == null || !template.contains("${")) {
            return template;
        }
        Matcher m = ENV.matcher(template);
        StringBuilder sb = new StringBuilder();
        int last = 0;
        while (m.find()) {
            sb.append(template, last, m.start());
            String var = m.group(1);
            String value = env.apply(var);
            if (value == null) {
                throw IngestException.illegalArgument("图源 " + sourceName + " 的 " + where
                        + " 引用了未设置的环境变量: " + var);
            }
            sb.append(value);
            last = m.end();
        }
        sb.append(template.substring(last));
        return sb.toString();
    }
}
