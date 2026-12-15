package com.cycads.app.wallora.account.service;

import com.cycads.app.wallora.account.domain.AccountRules;
import com.cycads.app.wallora.account.domain.User;
import com.cycads.app.wallora.account.query.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.Optional;

/**
 * 引导管理员：仅当配置了 {@code WALLORA_ADMIN_EMAIL} 与 {@code WALLORA_ADMIN_PASSWORD} 且该邮箱尚无账号时，
 * 启动时创建一个 admin 角色账号。不提供默认口令、不在迁移脚本里写死账号；
 * 邮箱已被普通账号占用时只告警不提权，避免配置误指把普通用户变成管理员。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AdminBootstrap implements ApplicationRunner {

    private final UserRepository userRepository;
    private final AuthProperties properties;
    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    @Override
    public void run(ApplicationArguments args) {
        if (!properties.hasBootstrapAdmin()) {
            log.info("未配置引导管理员（WALLORA_ADMIN_EMAIL / WALLORA_ADMIN_PASSWORD），跳过创建；管理端接口需先存在 admin 账号");
            return;
        }
        String email = properties.bootstrapAdminEmail().trim().toLowerCase(Locale.ROOT);
        String password = properties.bootstrapAdminPassword();
        if (email.length() > 128 || !AccountRules.isEmail(email)) {
            throw new IllegalStateException("引导管理员邮箱格式不正确: " + email);
        }
        if (!AccountRules.isAcceptablePassword(password)) {
            throw new IllegalStateException("引导管理员密码长度需在 "
                    + AccountRules.PASSWORD_MIN + "–" + AccountRules.PASSWORD_MAX + " 位之间");
        }
        Optional<User> existing = userRepository.findByEmail(email);
        if (existing.isPresent()) {
            if (existing.get().isAdmin()) {
                log.info("引导管理员已存在: {}", email);
            } else {
                log.warn("引导管理员邮箱已被普通账号占用，未做提权，请人工处理: {}", email);
            }
            return;
        }
        userRepository.save(User.admin(email, passwordEncoder.encode(password), "admin"));
        log.info("已创建引导管理员账号: {}", email);
    }
}
