package com.cycads.app.wallora.ingest;

import com.cycads.app.wallora.ingest.site.SiteAdapter;
import com.cycads.app.wallora.ingest.site.SiteAdapterFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 适配器注册表：按 sourceKey 索引所有可用适配器。
 *
 * <p>来源有两类：Spring 中显式声明的适配器 Bean（API 型等需要代码的实现）+ 由配置批量生成的
 * 站点适配器（{@link SiteAdapterFactory}）。新增站点只加配置，新增 API 源只加一个实现类。
 * 同一个 sourceKey 出现两次视为配置错误，启动即失败。
 */
@Component
public class IngestAdapterRegistry {

    private final Map<String, IngestAdapter> bySourceKey;

    @Autowired
    public IngestAdapterRegistry(List<IngestAdapter> adapters, SiteAdapterFactory siteAdapterFactory) {
        this(adapters, siteAdapterFactory.create());
    }

    /** 测试友好构造：不加载站点配置。 */
    public IngestAdapterRegistry(List<IngestAdapter> adapters) {
        this(adapters, List.of());
    }

    private IngestAdapterRegistry(List<IngestAdapter> beanAdapters, List<SiteAdapter> siteAdapters) {
        Map<String, IngestAdapter> merged = new LinkedHashMap<>();
        for (IngestAdapter a : beanAdapters) {
            register(merged, a);
        }
        for (IngestAdapter a : siteAdapters) {
            register(merged, a);
        }
        this.bySourceKey = Map.copyOf(merged);
    }

    private static void register(Map<String, IngestAdapter> map, IngestAdapter adapter) {
        IngestAdapter prev = map.putIfAbsent(adapter.sourceKey(), adapter);
        if (prev != null) {
            throw new IllegalStateException("重复的 sourceKey: " + adapter.sourceKey()
                    + "（已有实现 " + prev.getClass().getSimpleName() + "）");
        }
    }

    public Optional<IngestAdapter> find(String sourceKey) {
        return Optional.ofNullable(bySourceKey.get(sourceKey));
    }

    public IngestAdapter require(String sourceKey) {
        return find(sourceKey).orElseThrow(() ->
                new IllegalArgumentException("未注册的图源: " + sourceKey));
    }

    /** 按类型筛选，便于按批次只跑某一类适配器。 */
    public List<IngestAdapter> byType(AdapterType type) {
        return bySourceKey.values().stream().filter(a -> a.adapterType() == type).toList();
    }

    public Collection<String> sourceKeys() {
        return bySourceKey.keySet();
    }
}
