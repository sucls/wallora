/**
 * 采集适配器 SPI 与注册表：模块最稳定的对外契约。

 <p>包含 {@code IngestAdapter}（discover / acquire / normalize 三段）、
 {@code AdapterDefinitionProvider}（定义来源）、{@code AdapterType} 与 {@code IngestStage} 枚举，
 以及按 sourceKey 索引、支持运行时刷新的 {@code IngestAdapterRegistry}。

 <p>依赖方向：只允许依赖 {@code model}；<b>禁止</b>依赖 {@code config}、{@code adapter}、{@code support}。
 外部模块（pipeline / server）应只引用本包与 {@code model}，不得直接引用适配器实现类。
 */
package com.cycads.app.wallora.ingest.spi;
