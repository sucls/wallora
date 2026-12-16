/**
 * 适配器实现层总包：按图源类型分为 {@code api} / {@code site} / {@code directory} 三个子包。

 <p>所有实现统一实现 {@code spi.IngestAdapter}，只产出 {@code model.NormalizedItem}；
 差异仅体现在 discover / acquire / normalize 三段内部。

 <p>依赖方向：依赖 {@code spi}、{@code model}、{@code support}；
 <b>禁止</b>依赖 {@code config}（由 config 单向依赖本层），也禁止跨到 pipeline 等上层模块。
 */
package com.cycads.app.wallora.ingest.adapter;
