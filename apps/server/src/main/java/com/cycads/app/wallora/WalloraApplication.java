package com.cycads.app.wallora;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * 启动类。此模块只负责装配：业务规则在 modules/*，配置在 resources。
 *
 * <p>组件扫描根为 {@code com.cycads.app.wallora}，覆盖各业务模块的包；
 * JPA 实体与仓储也按同根扫描，因此模块内无需额外声明。
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class WalloraApplication {

    public static void main(String[] args) {
        SpringApplication.run(WalloraApplication.class, args);
    }
}
