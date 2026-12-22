package com.cycads.app.wallora.ingest.spi;

import com.cycads.app.wallora.ingest.error.IngestException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 适配器注册表：按 sourceKey 索引所有可用适配器，支持运行时刷新。
 *
 * <p>来源三层，合并顺序固定：
 * <ol>
 *   <li>Spring 中显式声明的适配器 Bean（Cleveland / NASA / Met 等需要代码的实现）——严格，重名报错；</li>
 *   <li>{@link AdapterDefinitionProvider} 非覆盖型（YAML 声明式站点源 / API 源）——严格，重名报错；</li>
 *   <li>{@link AdapterDefinitionProvider} 覆盖型（数据库 {@code sources.config}）——同名覆盖、新名追加，
 *       库中配置无效时由提供方跳过并记日志，原定义继续生效。</li>
 * </ol>
 *
 * <p>快照不可变，读路径无锁；{@link #reload()} 在来源管理写入后调用，重建索引并原子替换快照，
 * 因此新增 / 修改 / 停用库内配置无需重启进程。
 */
@Slf4j
@Component
public class IngestAdapterRegistry {

    private final List<IngestAdapter> beanAdapters;
    private final List<AdapterDefinitionProvider> providers;
    private volatile Map<String, IngestAdapter> bySourceKey;

    @Autowired
    public IngestAdapterRegistry(List<IngestAdapter> adapters, List<AdapterDefinitionProvider> providers) {
        this.beanAdapters = List.copyOf(adapters);
        this.providers = List.copyOf(providers);
    }

    /** 测试友好构造：只用显式声明的适配器，不加载声明式配置。 */
    public IngestAdapterRegistry(List<IngestAdapter> adapters) {
        this(adapters, List.of());
    }

    /** 配置变更后重建索引。方法加锁保证并发刷新不产生半成品快照。 */
    public synchronized void reload() {
        this.bySourceKey = build();
        log.info("适配器注册表已刷新: {} 个图源 {}", bySourceKey.size(), bySourceKey.keySet());
    }

    /** 应用就绪后预热一次，让无效的 YAML 配置在启动期暴露而不是首个请求时。 */
    @EventListener(ApplicationReadyEvent.class)
    void warmUp() {
        snapshot();
    }

    public Optional<IngestAdapter> find(String sourceKey) {
        return Optional.ofNullable(snapshot().get(sourceKey));
    }

    public IngestAdapter require(String sourceKey) {
        return find(sourceKey).orElseThrow(() ->
                IngestException.illegalArgument("未注册的图源: " + sourceKey));
    }

    /** 按类型筛选，便于按批次只跑某一类适配器。 */
    public List<IngestAdapter> byType(AdapterType type) {
        return snapshot().values().stream().filter(a -> a.adapterType() == type).toList();
    }

    public Collection<String> sourceKeys() {
        return snapshot().keySet();
    }

    private Map<String, IngestAdapter> snapshot() {
        Map<String, IngestAdapter> current = bySourceKey;
        if (current != null) {
            return current;
        }
        synchronized (this) {
            if (bySourceKey == null) {
                bySourceKey = build();
            }
            return bySourceKey;
        }
    }

    private Map<String, IngestAdapter> build() {
        Map<String, IngestAdapter> merged = new LinkedHashMap<>();
        for (IngestAdapter adapter : beanAdapters) {
            registerStrict(merged, adapter);
        }
        List<AdapterDefinitionProvider> ordered = new ArrayList<>(providers);
        ordered.sort(Comparator.comparing(AdapterDefinitionProvider::overrides)
                .thenComparingInt(AdapterDefinitionProvider::order));
        for (AdapterDefinitionProvider provider : ordered) {
            for (IngestAdapter adapter : provider.adapters()) {
                if (provider.overrides()) {
                    overlay(merged, adapter, provider.name());
                } else {
                    registerStrict(merged, adapter);
                }
            }
        }
        return Collections.unmodifiableMap(merged);
    }

    private static void registerStrict(Map<String, IngestAdapter> map, IngestAdapter adapter) {
        IngestAdapter prev = map.putIfAbsent(adapter.sourceKey(), adapter);
        if (prev != null) {
            throw new IllegalStateException("重复的 sourceKey: " + adapter.sourceKey()
                    + "（已有实现 " + prev.getClass().getSimpleName() + "）");
        }
    }

    private static void overlay(Map<String, IngestAdapter> map, IngestAdapter adapter, String provider) {
        IngestAdapter prev = map.put(adapter.sourceKey(), adapter);
        if (prev != null) {
            log.info("图源 {} 被 {} 配置覆盖: {} -> {}", adapter.sourceKey(), provider,
                    prev.getClass().getSimpleName(), adapter.getClass().getSimpleName());
        } else {
            log.info("注册 {} 声明的图源: {} ({})", provider, adapter.sourceKey(), adapter.adapterType());
        }
    }
}
