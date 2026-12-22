package com.cycads.app.wallora.content.domain;

import com.cycads.app.wallora.content.error.ContentException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.Locale;

/**
 * 命名主题别名：分类 slug 片段或中文名包含该别名即命中对应主题（如 comic → anime、古风 → costume）。
 *
 * <p>别名统一小写存储；分类 slug 完全等于主题键时优先按主题键命中，不走别名。
 */
@Entity
@Table(name = "cms_title_theme_aliases")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TitleThemeAlias {

    /** 主键（自增）。 */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 所属主题键。 */
    @Column(name = "theme_key", nullable = false, length = 32)
    private String themeKey;

    /** 别名（小写，1~64 字符，全局唯一）。 */
    @Column(nullable = false, length = 64)
    private String alias;

    public static TitleThemeAlias create(String themeKey, String alias) {
        String t = themeKey == null ? "" : themeKey.trim().toLowerCase(Locale.ROOT);
        if (t.isEmpty()) {
            throw ContentException.illegalArgument("所属主题不可为空");
        }
        String a = normalize(alias);
        if (a.isEmpty()) {
            throw ContentException.illegalArgument("别名不可为空");
        }
        if (a.length() > 64) {
            throw ContentException.illegalArgument("别名不能超过 64 个字符");
        }
        TitleThemeAlias entity = new TitleThemeAlias();
        entity.themeKey = t;
        entity.alias = a;
        return entity;
    }

    public static String normalize(String alias) {
        return alias == null ? "" : alias.trim().toLowerCase(Locale.ROOT);
    }
}
