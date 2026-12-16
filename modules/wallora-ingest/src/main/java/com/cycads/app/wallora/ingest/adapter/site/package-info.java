/**
 * 声明式站点（HTML）图源适配器。

 <p>{@code SiteProfile} / {@code SiteAdapterFactory} / {@code SiteAdapter} 负责按 CSS 选择器
 解析列表页与详情页；{@code HtmlFetcher} / {@code JsoupHtmlFetcher} 负责抓取，
 {@code RobotsGuard} / {@code RobotsRules} 内置 robots.txt 守卫，
 {@code IngestFetchException} 统一抓取异常。

 <p>依赖 {@code spi}、{@code model}、{@code support}；页面结构变化只需改配置里的选择器。
 */
package com.cycads.app.wallora.ingest.adapter.site;
