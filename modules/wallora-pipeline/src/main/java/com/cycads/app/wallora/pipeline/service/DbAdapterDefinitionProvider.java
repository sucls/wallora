package com.cycads.app.wallora.pipeline.service;

import com.cycads.app.wallora.pipeline.error.PipelineException;
import com.cycads.app.wallora.ingest.config.AdapterConfigParser;
import com.cycads.app.wallora.ingest.spi.AdapterDefinitionProvider;
import com.cycads.app.wallora.ingest.spi.AdapterType;
import com.cycads.app.wallora.ingest.spi.IngestAdapter;
import com.cycads.app.wallora.ingest.adapter.api.ApiAdapterFactory;
import com.cycads.app.wallora.ingest.adapter.api.ApiProfile;
import com.cycads.app.wallora.ingest.adapter.directory.DirectoryAdapterFactory;
import com.cycads.app.wallora.ingest.adapter.directory.DirectoryProfile;
import com.cycads.app.wallora.ingest.adapter.site.SiteAdapterFactory;
import com.cycads.app.wallora.ingest.adapter.site.SiteProfile;
import com.cycads.app.wallora.pipeline.domain.SourceEntity;
import com.cycads.app.wallora.pipeline.query.SourceRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 数据库适配器来源：读取 {@code sources} 中启用且 {@code config} 非空的行，
 * 按 {@code adapter_type} 解析为声明式站点 / API / 本地目录适配器。
 *
 * <p>支持声明式 {@code api} / {@code site} / {@code directory} 三类：分别解析为对应 Profile，
 * 由各自工厂校验并创建适配器，任何一行配置错误只影响该行。
 * <ul>
 *   <li>覆盖模式：同名 sourceKey 覆盖代码 Bean / YAML 定义，新 name 追加为新图源；</li>
 *   <li>单行容错：某行配置无效（缺 license、字段路径拼错、引用的环境变量未设置等）只跳过该行并记警告，
 *       不影响其他图源，也不影响同名的代码 / YAML 默认定义继续生效；</li>
 *   <li>{@code config} 为空的行是管道自动登记的运行镜像，不参与定义；</li>
 *   <li>{@code adapter_type} 非 api/site/directory 的行（upload / generate）由代码 Bean 提供，跳过。</li>
 * </ul>
 *
 * <p>声明式配置里的 {@code name} 必须与 {@code sources.name} 一致：前者决定入库对象 key 与
 * {@code images.source}，后者是管道查找适配器的键，两者不一致会造成「能注册但不能按源运行」。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DbAdapterDefinitionProvider implements AdapterDefinitionProvider {

    private final SourceRepository sourceRepository;
    private final AdapterConfigParser configParser;
    private final SiteAdapterFactory siteAdapterFactory;
    private final ApiAdapterFactory apiAdapterFactory;
    private final DirectoryAdapterFactory directoryAdapterFactory;

    @Override
    public String name() {
        return "db";
    }

    @Override
    public boolean overrides() {
        return true;
    }

    /** 优先级最高：库内配置最后应用，覆盖预设 / YAML / 代码 Bean（ADR-009）。 */
    @Override
    public int order() {
        return 100;
    }

    @Override
    public List<IngestAdapter> adapters() {
        List<IngestAdapter> out = new ArrayList<>();
        for (SourceEntity source : sourceRepository.findByEnabledTrue()) {
            if (source.getConfig() == null || source.getConfig().isEmpty()) {
                continue;
            }
            try {
                out.add(build(source));
            } catch (RuntimeException e) {
                log.warn("sources.config 无法生成适配器，已跳过: source={} 原因={}", source.getName(), e.getMessage());
            }
        }
        return out;
    }

    private IngestAdapter build(SourceEntity source) {
        String type = source.getAdapterType() == null ? "" : source.getAdapterType().toLowerCase(Locale.ROOT);
        Map<String, Object> config = source.getConfig();
        if (AdapterType.API.name().equalsIgnoreCase(type)) {
            ApiProfile profile = configParser.api(config);
            requireSameName(source.getName(), profile.name());
            return apiAdapterFactory.create(profile);
        }
        if (AdapterType.SITE.name().equalsIgnoreCase(type)) {
            SiteProfile profile = configParser.site(config);
            requireSameName(source.getName(), profile.name());
            return siteAdapterFactory.create(profile);
        }
        if (AdapterType.DIRECTORY.name().equalsIgnoreCase(type)) {
            DirectoryProfile profile = configParser.directory(config);
            requireSameName(source.getName(), profile.name());
            return directoryAdapterFactory.create(profile);
        }
        throw PipelineException.illegalArgument("非声明式适配器类型: " + type);
    }

    private static void requireSameName(String sourceName, String configName) {
        if (!sourceName.equals(configName)) {
            throw PipelineException.illegalArgument("config.name(" + configName + ") 与 sources.name(" + sourceName + ") 不一致");
        }
    }
}
