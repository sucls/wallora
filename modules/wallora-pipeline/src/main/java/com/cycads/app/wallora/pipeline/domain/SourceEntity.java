package com.cycads.app.wallora.pipeline.domain;

import com.cycads.app.wallora.ingest.spi.IngestAdapter;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.OffsetDateTime;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 图源注册表（sources）。
 *
 * <p>两种存在形态：
 * <ul>
 *   <li>运行镜像：首次跑某个代码/YAML 适配器时自动登记，{@code config} 为空，{@code enabled} 可作停用开关；</li>
 *   <li>库内定义：{@code config} 非空，内容与 YAML 同构（{@code site} / {@code api} 配置），
 *       由 {@code DbAdapterDefinitionProvider} 解析为声明式适配器，运营期可新增 / 修改 / 停用。</li>
 * </ul>
 */
@Entity
@Table(name = "ingest_sources")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SourceEntity {

    /** 主键（自增）。 */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 图源名称（唯一，幂等键与存储路径前缀；创建后不可修改）。 */
    @Column(nullable = false, unique = true, length = 64)
    private String name;

    /** api|site|upload|directory|generate（小写，与 schema 注释一致）。 */
    @Column(name = "adapter_type", nullable = false, length = 16)
    private String adapterType;

    /** 适配器实现类全限定名（如 {@code ...ClevelandAdapter}）。 */
    @Column(name = "adapter_bean", nullable = false, length = 128)
    private String adapterBean;

    /** 是否启用；停用后不参与手工与定时采集。 */
    @Column(nullable = false)
    private boolean enabled = true;

    /** 声明式配置 JSON（与 YAML 同构）；为空表示仅运行镜像或默认定义。 */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> config = Map.of();

    /** 图源官网地址（管理端「访问官网」入口；通道/本地目录等可为空）。 */
    @Column(name = "homepage_url", length = 512)
    private String homepageUrl;

    /** 最近一次采集完成时间；为空表示从未采集。 */
    @Column(name = "last_sync_at")
    private OffsetDateTime lastSyncAt;

    public static SourceEntity forAdapter(IngestAdapter adapter) {
        SourceEntity s = new SourceEntity();
        s.name = adapter.sourceKey();
        s.adapterType = adapter.adapterType().name().toLowerCase(Locale.ROOT);
        s.adapterBean = adapter.getClass().getName();
        s.enabled = true;
        s.config = Map.of();
        return s;
    }

    /** 运营新增的库内声明式图源。 */
    public static SourceEntity declared(String name, String adapterType, String adapterBean,
                                        boolean enabled, Map<String, Object> config) {
        SourceEntity s = new SourceEntity();
        s.name = name;
        s.adapterType = adapterType;
        s.adapterBean = adapterBean;
        s.enabled = enabled;
        s.config = copyConfig(config);
        return s;
    }

    /**
     * 运营修改：适配器类型、启用状态、配置一起更新。name 是幂等键与外部引用，不可改。
     */
    public void reconfigure(String adapterType, String adapterBean, boolean enabled, Map<String, Object> config) {
        this.adapterType = adapterType;
        this.adapterBean = adapterBean;
        this.enabled = enabled;
        this.config = copyConfig(config);
    }

    public void markSynced(OffsetDateTime at) {
        this.lastSyncAt = at;
    }

    /** 设置/清除官网地址（null 或空白表示无官网）。 */
    public void changeHomepage(String homepageUrl) {
        if (homepageUrl == null || homepageUrl.isBlank()) {
            this.homepageUrl = null;
        } else {
            this.homepageUrl = homepageUrl.trim();
        }
    }

    private static Map<String, Object> copyConfig(Map<String, Object> config) {
        if (config == null || config.isEmpty()) {
            return Map.of();
        }
        // 保留键顺序并允许嵌套 null：Map.copyOf 不接受 null 值
        return Collections.unmodifiableMap(new LinkedHashMap<>(config));
    }
}
