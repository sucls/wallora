/**
 * 代码 Bean 形式的官方 API 适配器：Cleveland / The Met / NASA。

 <p>三者均为 {@code @Component}，由 Spring 组件扫描注册进 {@code spi.IngestAdapterRegistry}；
 默认不参与定时调度（{@code syncPolicy()} 为空），仅在手工触发或显式覆盖时使用。

 <p>这是历史实现，保留用于演示「非声明式适配器也能接入同一 SPI」；
 新接入图源应优先使用 {@code adapter.api} 的声明式配置。
 */
package com.cycads.app.wallora.ingest.adapter.api.builtin;
