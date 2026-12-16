package com.cycads.app.wallora.ingest.support;

import java.util.regex.Pattern;

/**
 * 图源标识（sourceKey / sources.name）规则。
 *
 * <p>同一份约束用于 YAML 配置、数据库配置与名称校验：name 会进入对象存储 key
 * （{@code images/{source}/...}）与外部引用，必须限制为小写字母、数字、{@code -}、{@code _}，
 * 2–63 位，首字符为字母或数字，避免路径穿越与大小写歧义。
 */
public final class SourceKeys {

    public static final Pattern PATTERN = Pattern.compile("^[a-z0-9][a-z0-9_-]{1,62}$");

    private SourceKeys() {
    }

    public static boolean isValid(String name) {
        return name != null && PATTERN.matcher(name).matches();
    }
}
