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
import java.util.Locale;
import java.util.Map;

/**
 * 图源注册表（sources）。首次跑某适配器时自动登记，之后每次采集刷新 {@code lastSyncAt}。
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

    public void markSynced(OffsetDateTime at) {
        this.lastSyncAt = at;
    }
}
