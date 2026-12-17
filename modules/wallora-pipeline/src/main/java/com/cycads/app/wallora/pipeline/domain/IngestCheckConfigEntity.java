package com.cycads.app.wallora.pipeline.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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
import java.util.Map;

/** 入库校验组件配置（ingest_check_configs）：库内行覆盖组件默认值；未配置的组件不落行。 */
@Entity
@Table(name = "ingest_check_configs")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class IngestCheckConfigEntity {

    /** 组件 key，对应 IngestCheckRegistry 注册键。 */
    @Id
    @Column(name = "check_key", length = 64)
    private String checkKey;

    /** 是否启用。 */
    @Column(nullable = false)
    private boolean enabled;

    /** 完整参数集（整体替换写入，jsonb）。 */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> params = Map.of();

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    public static IngestCheckConfigEntity of(String checkKey, boolean enabled, Map<String, Object> params) {
        IngestCheckConfigEntity e = new IngestCheckConfigEntity();
        e.checkKey = checkKey;
        e.enabled = enabled;
        e.params = copy(params);
        e.updatedAt = OffsetDateTime.now();
        return e;
    }

    public void update(boolean enabled, Map<String, Object> params) {
        this.enabled = enabled;
        this.params = copy(params);
        this.updatedAt = OffsetDateTime.now();
    }

    private static Map<String, Object> copy(Map<String, Object> params) {
        if (params == null || params.isEmpty()) {
            return Map.of();
        }
        return Collections.unmodifiableMap(new LinkedHashMap<>(params));
    }
}
