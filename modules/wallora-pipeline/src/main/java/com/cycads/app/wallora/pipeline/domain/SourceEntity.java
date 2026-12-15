package com.cycads.app.wallora.pipeline.domain;

import com.cycads.app.wallora.ingest.IngestAdapter;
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
@Table(name = "sources")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SourceEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 64)
    private String name;

    /** api|site|upload|directory|generate（小写，与 schema 注释一致）。 */
    @Column(name = "adapter_type", nullable = false, length = 16)
    private String adapterType;

    @Column(name = "adapter_bean", nullable = false, length = 128)
    private String adapterBean;

    @Column(nullable = false)
    private boolean enabled = true;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> config = Map.of();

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

    private static Map<String, Object> copyConfig(Map<String, Object> config) {
        if (config == null || config.isEmpty()) {
            return Map.of();
        }
        // 保留键顺序并允许嵌套 null：Map.copyOf 不接受 null 值
        return Collections.unmodifiableMap(new LinkedHashMap<>(config));
    }
}
