package com.cycads.app.wallora.ingest.spi;

import java.util.List;
import java.util.Optional;
import com.cycads.app.wallora.ingest.model.Candidate;
import com.cycads.app.wallora.ingest.model.DiscoverRequest;
import com.cycads.app.wallora.ingest.model.FetchedAsset;
import com.cycads.app.wallora.ingest.model.NormalizedItem;
import com.cycads.app.wallora.ingest.model.RightsFlags;
import com.cycads.app.wallora.ingest.model.SyncPolicy;

/**
 * 采集适配器 SPI（见方案 6.2）。五类实现：api / site / upload / directory / generate。
 *
 * <p>三类实现差异只体现在方法内部：API 型按接口检索、站点型解析 HTML、
 * 生成型在 {@link #acquire} 段调用模型而非下载。管道对其余各段完全一致。
 *
 * <p>实现约束：
 * <ul>
 *   <li>{@link #discover} 不得取回二进制，避免重复消耗来源配额；</li>
 *   <li>{@link #normalize} 只能填 {@link NormalizedItem} 已有字段，不得扩展；</li>
 *   <li>权利不明时返回 {@link RightsFlags#unknown()}，不要乐观推定。</li>
 * </ul>
 */
public interface IngestAdapter {

    /** 对应 sources.name，全局唯一。 */
    String sourceKey();

    /** 适配器类型，对应 sources.adapter_type。 */
    AdapterType adapterType();

    /** 只回候选，不取内容。 */
    List<Candidate> discover(DiscoverRequest request);

    /** 取回或生成二进制。失败抛异常，由管道记入 ingest_items.last_error。 */
    FetchedAsset acquire(Candidate candidate);

    /** 映射为统一契约，并给出权限位。 */
    NormalizedItem normalize(Candidate candidate, FetchedAsset asset);

    /**
     * 定时采集策略：声明式图源返回配置的 {@code sync} 块；未配置或代码 Bean 默认不参与调度。
     */
    default Optional<SyncPolicy> syncPolicy() {
        return Optional.empty();
    }

    /**
     * 入库后是否允许直接上架发布：仅运营自有/已确权的本地目录源在配置开启时为 true；
     * 第三方 API / 站点源必须保持 false（入库为待审或私有，需人工审核）。
     */
    default boolean autoPublish() {
        return false;
    }
}
