/**
 * 本地目录扫描图源适配器。

 <p>{@code DirectoryProfile} 声明扫描根、后缀、分类与标签规则，
 {@code DirectoryAdapterFactory} 校验目录可读，{@code DirectoryAdapter} 按相对路径幂等入库，
 并支持根目录 {@code manifest.json} 覆盖标题 / 分类 / 标签 / 作者。

 <p>依赖 {@code spi}、{@code model}、{@code support}；不发起网络请求。
 */
package com.cycads.app.wallora.ingest.adapter.directory;
