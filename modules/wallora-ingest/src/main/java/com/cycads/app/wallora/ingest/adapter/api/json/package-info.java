/**
 * API 适配器专用 JSON 工具。

 <p>{@code Json} 提供极薄的解析与空值处理，{@code JsonPaths} 支持点路径与 {@code [n]}
 下标的字段提取，供 {@code ApiProfile.Fields} 的声明式字段映射使用。

 <p>依赖方向：只依赖 {@code adapter.api.http} 的异常类型，
 <b>不依赖</b>内核、配置层与适配器实现包。
 */
package com.cycads.app.wallora.ingest.adapter.api.json;
