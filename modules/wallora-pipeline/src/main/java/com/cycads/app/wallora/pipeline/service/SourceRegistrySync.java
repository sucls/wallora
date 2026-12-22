package com.cycads.app.wallora.pipeline.service;

import com.cycads.app.wallora.ingest.spi.IngestAdapter;
import com.cycads.app.wallora.ingest.spi.IngestAdapterRegistry;
import com.cycads.app.wallora.pipeline.domain.SourceEntity;
import com.cycads.app.wallora.pipeline.query.SourceRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

/**
 * 启动时把已注册的适配器（代码 Bean / YAML / 单文件预设）登记为 {@code ingest_sources} 运行镜像行，
 * 使它们在「图源管理」与「采集任务」中可见、可停用（ADR-009）。
 *
 * <p>镜像行 {@code config} 为空、{@code enabled=true}：只用于展示与停用开关，不覆盖任何定义；
 * 同名行已存在（运营配置或停用过）时一律不覆盖，重复启动幂等。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SourceRegistrySync {

    /** 内置代码 / 预设图源的默认官网（全新库首次登记时使用；已有行由 V20 迁移回填）。 */
    private static final Map<String, String> DEFAULT_HOMEPAGES = Map.of(
            "cleveland", "https://www.clevelandart.org/",
            "met", "https://www.metmuseum.org/",
            "nasa", "https://images.nasa.gov/",
            "tieba", "https://tieba.baidu.com/");

    private final IngestAdapterRegistry registry;
    private final SourceRepository sourceRepository;

    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void syncRegisteredAdapters() {
        for (String key : registry.sourceKeys()) {
            if (sourceRepository.existsByName(key)) {
                continue;
            }
            IngestAdapter adapter = registry.require(key);
            SourceEntity row = SourceEntity.forAdapter(adapter);
            row.changeHomepage(DEFAULT_HOMEPAGES.get(key));
            sourceRepository.save(row);
            log.info("图源管理登记运行镜像: name={} type={} adapter={}",
                    key, adapter.adapterType(), adapter.getClass().getSimpleName());
        }
    }
}
