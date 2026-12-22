package com.cycads.app.wallora.ingest.config;

import com.cycads.app.wallora.ingest.error.IngestException;
import com.cycads.app.wallora.ingest.adapter.api.ApiProfile;
import com.cycads.app.wallora.ingest.adapter.directory.DirectoryProfile;
import com.cycads.app.wallora.ingest.adapter.site.SiteProfile;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 把 {@code sources.config}（jsonb）解析为声明式适配器配置。
 *
 * <p>键名与 YAML 保持一致（kebab-case），字段语义、必填校验、默认值全部复用
 * {@link SiteProfile} / {@link ApiProfile} 的紧凑构造器，避免「YAML 一套规则、数据库另一套规则」。
 * 未知键直接报错：运营在库里改配置时，拼错的键不应被静默忽略。
 */
@Component
public class AdapterConfigParser {

    private final ObjectMapper mapper;

    public AdapterConfigParser() {
        this.mapper = new ObjectMapper()
                .setPropertyNamingStrategy(PropertyNamingStrategies.KEBAB_CASE)
                .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, true);
    }

    /** 解析站点配置；配置为空或不合法抛 {@link IllegalArgumentException}。 */
    public SiteProfile site(Map<String, Object> config) {
        return convert(config, SiteProfile.class, "site");
    }

    /** 解析 API 配置；配置为空或不合法抛 {@link IllegalArgumentException}。 */
    public ApiProfile api(Map<String, Object> config) {
        return convert(config, ApiProfile.class, "api");
    }

    /** 解析本地目录配置；配置为空或不合法抛 {@link IllegalArgumentException}。 */
    public DirectoryProfile directory(Map<String, Object> config) {
        return convert(config, DirectoryProfile.class, "directory");
    }

    private <T> T convert(Map<String, Object> config, Class<T> type, String label) {
        if (config == null || config.isEmpty()) {
            throw IngestException.illegalArgument(label + " 配置不可为空");
        }
        try {
            return mapper.convertValue(config, type);
        } catch (IllegalArgumentException e) {
            throw IngestException.illegalArgument(label + " 配置不合法: " + describe(e), e);
        }
    }

    private static String describe(IllegalArgumentException e) {
        Throwable cause = e.getCause();
        if (cause instanceof JsonMappingException mapping) {
            return mapping.getPathReference() + " " + mapping.getOriginalMessage();
        }
        if (cause != null && cause.getMessage() != null) {
            return cause.getMessage();
        }
        return e.getMessage();
    }
}
