/**
 * 采集管道的数据契约：一组不可变 record（纯值对象）。

 <p>{@code Candidate} / {@code FetchedAsset} / {@code DiscoverRequest} 描述发现与取回，
 {@code NormalizedItem} 是所有适配器的唯一输出契约，{@code RightsFlags} 承载许可权限位，
 {@code SyncPolicy} 描述定时采集策略。

 <p>依赖方向：<b>不依赖本模块任何其他分层包</b>；只允许 JDK、Jackson、Lombok 等通用库。
 适配器不得扩展这些字段，新增能力须先改本包契约。
 */
package com.cycads.app.wallora.ingest.model;
