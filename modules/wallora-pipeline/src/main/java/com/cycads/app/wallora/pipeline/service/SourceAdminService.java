package com.cycads.app.wallora.pipeline.service;

import com.cycads.app.wallora.pipeline.error.PipelineException;
import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.common.error.ErrorCode;
import com.cycads.app.wallora.ingest.config.AdapterConfigParser;
import com.cycads.app.wallora.ingest.spi.IngestAdapterRegistry;
import com.cycads.app.wallora.ingest.support.SourceKeys;
import com.cycads.app.wallora.ingest.adapter.api.ApiAdapterFactory;
import com.cycads.app.wallora.ingest.adapter.api.ApiProfile;
import com.cycads.app.wallora.ingest.adapter.api.DeclarativeApiAdapter;
import com.cycads.app.wallora.ingest.adapter.directory.DirectoryAdapter;
import com.cycads.app.wallora.ingest.adapter.directory.DirectoryAdapterFactory;
import com.cycads.app.wallora.ingest.adapter.directory.DirectoryProfile;
import com.cycads.app.wallora.ingest.adapter.site.SiteAdapter;
import com.cycads.app.wallora.ingest.adapter.site.SiteAdapterFactory;
import com.cycads.app.wallora.ingest.adapter.site.SiteProfile;
import com.cycads.app.wallora.pipeline.domain.SourceEntity;
import com.cycads.app.wallora.pipeline.query.SourceRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 图源管理：运营在库里新增 / 修改 / 停用声明式适配器（api / site / directory）。
 *
 * <p>写入前先按与运行时相同的解析链路校验配置（必填字段、未知键、模板变量、${ENV} 是否可解析），
 * 校验不通过直接返回 400，不写入无效配置；写入成功后调用 {@link IngestAdapterRegistry#reload()}
 * 让新配置立即生效，无需重启。
 *
 * <p>名称不可修改：它是 {@code images.source} 与对象存储 key 的组成部分，改名等价于换源。
 * 代码 Bean 与 YAML 定义的源也可在此查看 / 停用；在此为其配置非空 {@code config} 即启用库内覆盖。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SourceAdminService {

    private static final String TYPE_API = "api";
    private static final String TYPE_SITE = "site";
    private static final String TYPE_DIRECTORY = "directory";

    public record SourceView(
            Long id,
            String name,
            String adapterType,
            String adapterBean,
            boolean enabled,
            boolean configured,
            Map<String, Object> config,
            String homepageUrl,
            OffsetDateTime lastSyncAt
    ) {
        /** 兼容旧调用（不含官网地址）。 */
        public SourceView(Long id, String name, String adapterType, String adapterBean,
                          boolean enabled, boolean configured, Map<String, Object> config,
                          OffsetDateTime lastSyncAt) {
            this(id, name, adapterType, adapterBean, enabled, configured, config, null, lastSyncAt);
        }

        static SourceView of(SourceEntity s) {
            Map<String, Object> config = s.getConfig() == null ? Map.of() : s.getConfig();
            return new SourceView(s.getId(), s.getName(), s.getAdapterType(), s.getAdapterBean(),
                    s.isEnabled(), !config.isEmpty(), config, s.getHomepageUrl(), s.getLastSyncAt());
        }
    }

    /** 新增库内声明式图源；config 与 YAML 同构（kebab-case），name 可省略（服务端补齐）。 */
    public record CreateSource(String name, String adapterType, Map<String, Object> config,
                               Boolean enabled, String homepageUrl) {
        /** 兼容旧调用（不含官网地址）。 */
        public CreateSource(String name, String adapterType, Map<String, Object> config, Boolean enabled) {
            this(name, adapterType, config, enabled, null);
        }
    }

    /** 修改图源：字段为 null 表示保持不变；config 一旦提供必须完整且合法；homepageUrl 传空串表示清除。 */
    public record UpdateSource(String adapterType, Map<String, Object> config, Boolean enabled,
                               String homepageUrl) {
        /** 兼容旧调用（不含官网地址）。 */
        public UpdateSource(String adapterType, Map<String, Object> config, Boolean enabled) {
            this(adapterType, config, enabled, null);
        }
    }

    private final SourceRepository sourceRepository;
    private final AdapterConfigParser configParser;
    private final SiteAdapterFactory siteAdapterFactory;
    private final ApiAdapterFactory apiAdapterFactory;
    private final DirectoryAdapterFactory directoryAdapterFactory;
    private final IngestAdapterRegistry registry;

    public List<SourceView> list() {
        return sourceRepository.findAll(Sort.by(Sort.Direction.ASC, "id")).stream()
                .map(SourceView::of)
                .toList();
    }

    public SourceView create(CreateSource command) {
        String name = command.name() == null ? "" : command.name().trim();
        if (!SourceKeys.isValid(name)) {
            throw bad("图源 name 不合法（小写字母/数字/-/_，2-63 位）: " + command.name());
        }
        String type = normalizeType(command.adapterType());
        if (sourceRepository.existsByName(name)) {
            throw bad("图源已存在: " + name);
        }
        Map<String, Object> config = withName(command.config(), name);
        validate(type, config);
        String homepage = normalizeHomepage(command.homepageUrl());
        boolean enabled = command.enabled() == null || command.enabled();
        SourceEntity entity = SourceEntity.declared(name, type, adapterBean(type), enabled, config);
        entity.changeHomepage(homepage);
        SourceEntity saved = sourceRepository.save(entity);
        registry.reload();
        log.info("新增库内图源: name={} type={} enabled={}", name, type, enabled);
        return SourceView.of(saved);
    }

    public SourceView update(Long id, UpdateSource command) {
        SourceEntity source = sourceRepository.findById(id)
                .orElseThrow(() -> PipelineException.notFound("图源不存在: " + id));
        boolean definitionChanged = command.config() != null || command.adapterType() != null;
        String type = command.adapterType() == null ? source.getAdapterType() : normalizeType(command.adapterType());
        Map<String, Object> config = command.config() == null
                ? source.getConfig() : withName(command.config(), source.getName());
        boolean enabled = command.enabled() == null ? source.isEnabled() : command.enabled();
        boolean enabling = enabled && !source.isEnabled();
        boolean hasConfig = config != null && !config.isEmpty();
        String bean = definitionChanged ? adapterBean(type) : source.getAdapterBean();
        if (enabling && !hasConfig && registry.find(source.getName()).isEmpty()) {
            // 占位行 / 空配置且无注册适配器（如待接入的 X、QQ 频道）：不允许启用，避免静默无效
            throw bad("该图源尚未注册适配器（占位或待接入），暂不能启用: " + source.getName());
        }
        if (definitionChanged || (enabling && hasConfig)) {
            validate(type, config);
        }
        if (command.homepageUrl() != null) {
            source.changeHomepage(normalizeHomepage(command.homepageUrl()));
        }
        source.reconfigure(type, bean, enabled, config);
        SourceEntity saved = sourceRepository.save(source);
        registry.reload();
        log.info("更新图源: id={} name={} type={} enabled={} configured={}",
                id, saved.getName(), type, enabled, !config.isEmpty());
        return SourceView.of(saved);
    }

    private void validate(String type, Map<String, Object> config) {
        try {
            if (TYPE_API.equals(type)) {
                ApiProfile profile = configParser.api(config);
                apiAdapterFactory.create(profile);
            } else if (TYPE_SITE.equals(type)) {
                SiteProfile profile = configParser.site(config);
                siteAdapterFactory.create(profile);
            } else {
                DirectoryProfile profile = configParser.directory(config);
                directoryAdapterFactory.create(profile);
            }
        } catch (IllegalArgumentException | BusinessException e) {
            throw bad(e.getMessage());
        }
    }

    private static String normalizeType(String raw) {
        String type = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        if (!TYPE_API.equals(type) && !TYPE_SITE.equals(type) && !TYPE_DIRECTORY.equals(type)) {
            throw bad("adapterType 仅支持 api / site / directory（声明式适配器）: " + raw);
        }
        return type;
    }

    private static String adapterBean(String type) {
        if (TYPE_API.equals(type)) {
            return DeclarativeApiAdapter.class.getName();
        }
        if (TYPE_SITE.equals(type)) {
            return SiteAdapter.class.getName();
        }
        return DirectoryAdapter.class.getName();
    }

    /** config 为空直接拒绝；name 缺省则补为图源名，两者不一致则拒绝（避免注册键与配置键分裂）。 */
    private static Map<String, Object> withName(Map<String, Object> raw, String name) {
        if (raw == null || raw.isEmpty()) {
            throw bad("config 不可为空：至少填写 baseUrl、itemsPath、fields 等字段（站点源填写 listUrlTemplate 等）");
        }
        Object given = raw.get("name");
        if (given != null && !name.equals(String.valueOf(given))) {
            throw bad("config.name 必须与图源 name 一致: " + given + " != " + name);
        }
        Map<String, Object> copy = new LinkedHashMap<>(raw);
        copy.put("name", name);
        return copy;
    }

    /** 官网地址校验与规整：空串/null 视为无官网；否则必须是 http(s) 地址且不超过列宽 512。 */
    private static String normalizeHomepage(String raw) {
        if (raw == null) {
            return null;
        }
        String value = raw.trim();
        if (value.isEmpty()) {
            return null;
        }
        if (!value.startsWith("http://") && !value.startsWith("https://")) {
            throw bad("官网地址必须是 http(s) 地址: " + raw);
        }
        if (value.length() > 512) {
            throw bad("官网地址过长（上限 512 字符）");
        }
        return value;
    }

    private static BusinessException bad(String message) {
        return PipelineException.badRequest(message);
    }
}
