/**
 * API 适配器专用 HTTP 传输基础设施。

 <p>{@code HttpTransport} 抽象便于测试注入假传输，{@code JdkHttpTransport} 为 JDK 实现，
 {@code ApiHttpException} 统一非 2xx / 网络失败的异常类型。

 <p>依赖方向：<b>不依赖</b>{@code spi}、{@code model}、{@code config} 及适配器实现包，
 仅允许同层 {@code adapter.api.json} 的反向使用。
 */
package com.cycads.app.wallora.ingest.adapter.api.http;
