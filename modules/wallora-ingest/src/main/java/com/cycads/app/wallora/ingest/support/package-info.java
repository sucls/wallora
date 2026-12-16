/**
 * 跨适配器共用的纯工具，位于分层最底部。

 <p>{@code SourceKeys} 统一图源名称规则（同时用于 YAML、数据库配置与对象存储 key），
 {@code ImageDimensions} 从图片字节解析宽高。

 <p>依赖方向：<b>不依赖本模块任何其他分层包</b>；只放与具体图源类型无关、无 Spring 语义的工具。
 */
package com.cycads.app.wallora.ingest.support;
