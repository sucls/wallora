/**
 * 声明式 API 图源适配器。

 <p>{@code ApiProfile} 定义 base-url / items-path / fields.* / license 等配置契约，
 {@code ApiAdapterFactory} 校验并创建 {@code DeclarativeApiAdapter}，
 {@code EnvResolver} 解析配置里的 {@code ${ENV_NAME}} 占位（密钥不落库）。

 <p>依赖 {@code adapter.api.http} 与 {@code adapter.api.json} 两个基础设施子包；
 新增官方 API 优先写声明式配置，不新增代码 Bean。
 */
package com.cycads.app.wallora.ingest.adapter.api;
