package com.cycads.app.wallora.ingest.spi;

import java.util.List;

/**
 * 适配器定义来源 SPI：把「适配器从哪里来」与注册表解耦。
 *
 * <p>内置两类来源：YAML 声明式配置（<code>config.DeclarativeAdapterProvider</code>）与数据库
 * {@code sources.config}（由 pipeline 模块实现并经 Spring 注入）。注册表只依赖本接口，
 * 因此 ingest 模块无需感知数据库与持久化。
 */
public interface AdapterDefinitionProvider {

    /** 日志与排障用的来源名，如 {@code yaml} / {@code db}。 */
    String name();

    /**
     * 是否允许覆盖已注册的 sourceKey。
     *
     * <p>false（默认）：严格模式，重复即配置错误（YAML / 代码 Bean 用）；
     * true：覆盖模式，同名定义优先生效（数据库配置用于运营期调整，不重启即可生效）。
     */
    default boolean overrides() {
        return false;
    }

    /** 当前生效的适配器列表。实现可随时被注册表调用（例如 reload 时）。 */
    List<IngestAdapter> adapters();
}
