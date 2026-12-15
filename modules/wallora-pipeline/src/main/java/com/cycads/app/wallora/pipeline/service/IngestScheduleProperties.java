package com.cycads.app.wallora.pipeline.service;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 定时采集调度配置（{@code wallora.ingest.schedule}）。
 *
 * <p>调度器按固定间隔扫描所有已注册图源，只运行声明了 {@code sync} 策略且启用的那些；
 * 没有配置任何 {@code sync} 时每轮为空转（只记一条 debug 级日志），不会触发采集。
 *
 * @param enabled              是否启用调度；缺省视为 true，可由环境变量关闭（测试/离线环境）
 * @param intervalSeconds      两轮之间的固定间隔（上一轮结束后计时），默认 1800s
 * @param initialDelaySeconds  启动后首轮延迟，默认 60s，避开启动期迁移与预热
 */
@ConfigurationProperties(prefix = "wallora.ingest.schedule")
public record IngestScheduleProperties(
        Boolean enabled,
        Long intervalSeconds,
        Long initialDelaySeconds
) {
    public IngestScheduleProperties {
        intervalSeconds = intervalSeconds == null || intervalSeconds <= 0 ? 1800L : intervalSeconds;
        initialDelaySeconds = initialDelaySeconds == null || initialDelaySeconds <= 0 ? 60L : initialDelaySeconds;
    }

    public boolean isEnabled() {
        return enabled == null || enabled;
    }
}
