package com.cycads.app.wallora.content.domain;

import com.cycads.app.wallora.content.error.ContentException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 命名主题：对应一个分类氛围（anime / 3d / cg / modern / cute / costume / featured）。
 *
 * <p>词库已数据化（V5 迁移），管理端可在线维护主题名称、独立短标题概率、启用状态与排序；
 * 生成逻辑只读取启用主题下启用的词条。
 */
@Entity
@Table(name = "cms_title_themes")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TitleTheme {

    private static final Pattern KEY_PATTERN = Pattern.compile("[a-z0-9][a-z0-9_-]{1,31}");

    /** 主题键（主键，小写 slug，如 anime / 3d）。 */
    @Id
    @Column(name = "theme_key", length = 32)
    private String themeKey;

    /** 展示名称（如 动漫 / 3D）。 */
    @Column(nullable = false, length = 64)
    private String name;

    /** 独立短标题概率（0~100，百分比）。 */
    @Column(name = "standalone_percent", nullable = false)
    private int standalonePercent;

    /** 是否启用；停用后不会再被生成器命中。 */
    @Column(nullable = false)
    private boolean enabled;

    /** 排序（越小越靠前）。 */
    @Column(nullable = false)
    private int sort;

    public static TitleTheme create(String themeKey, String name, Integer standalonePercent,
                                    Boolean enabled, Integer sort) {
        String key = themeKey == null ? "" : themeKey.trim().toLowerCase(Locale.ROOT);
        if (!KEY_PATTERN.matcher(key).matches()) {
            throw ContentException.illegalArgument("主题键需为 2~32 位小写字母/数字/连字符/下划线: " + themeKey);
        }
        TitleTheme theme = new TitleTheme();
        theme.themeKey = key;
        theme.name = validateName(name);
        theme.standalonePercent = validatePercent(standalonePercent == null ? 14 : standalonePercent);
        theme.enabled = enabled == null || enabled;
        theme.sort = sort == null ? 0 : sort;
        return theme;
    }

    /** 更新名称、独立标题概率与启用状态（null 表示保持原值）。 */
    public void update(String name, Integer standalonePercent, Boolean enabled) {
        if (name != null) {
            this.name = validateName(name);
        }
        if (standalonePercent != null) {
            this.standalonePercent = validatePercent(standalonePercent);
        }
        if (enabled != null) {
            this.enabled = enabled;
        }
    }

    private static String validateName(String name) {
        String n = name == null ? "" : name.trim();
        if (n.isEmpty()) {
            throw ContentException.illegalArgument("主题名称不可为空");
        }
        if (n.length() > 64) {
            throw ContentException.illegalArgument("主题名称不能超过 64 个字符");
        }
        return n;
    }

    private static int validatePercent(int value) {
        if (value < 0 || value > 100) {
            throw ContentException.illegalArgument("独立短标题概率需在 0~100 之间: " + value);
        }
        return value;
    }
}
