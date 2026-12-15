package com.cycads.app.wallora.pipeline.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 仅在调度开启时启用 Spring 定时任务支持；关闭时不注册调度后处理器，测试上下文更干净。
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(prefix = "wallora.ingest.schedule", name = "enabled", havingValue = "true", matchIfMissing = true)
public class IngestSchedulingConfig {
}
