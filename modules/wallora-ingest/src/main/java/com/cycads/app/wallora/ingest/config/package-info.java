/**
 * 声明式配置加载层：把 YAML 与 {@code sources.config} 转成适配器定义。

 <p>{@code DeclarativeSources} 绑定 {@code wallora.ingest.*}，{@code AdapterConfigParser}
 用 Jackson 把 jsonb 解析为各类型 Profile（复用 Profile 紧凑构造器做校验），
 {@code DeclarativeAdapterProvider} 把 YAML 定义喂给注册表。

 <p>依赖方向：单向依赖 {@code spi} 与 {@code adapter.*} 的工厂 / Profile；
 {@code adapter.*} <b>禁止</b>反向依赖本包（避免配置读取与适配器实现成环）。
 */
package com.cycads.app.wallora.ingest.config;
