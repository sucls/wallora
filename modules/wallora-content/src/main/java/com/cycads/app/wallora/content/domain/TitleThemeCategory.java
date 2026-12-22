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
 * 命名主题与分类的绑定（{@code title_theme_categories}）：主题可以挂到任意层级分类上（一级类目或二级分类）。
 *
 * <p>执行命名时先看图片的直属分类是否有绑定，再看父级类目；一个分类可绑定多个主题，
 * 此时用图片标签的命中分挑一个，未命中则取排序靠前的主题。
 */
@Entity
@Table(name = "cms_title_theme_categories")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TitleThemeCategory {

    /** 主键（自增）。 */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 所属主题键。 */
    @Column(name = "theme_key", nullable = false, length = 32)
    private String themeKey;

    /** 绑定的分类 ID（允许一级类目或二级分类）。 */
    @Column(name = "category_id", nullable = false)
    private Long categoryId;

    public static TitleThemeCategory create(String themeKey, Long categoryId) {
        String t = themeKey == null ? "" : themeKey.trim().toLowerCase(Locale.ROOT);
        if (t.isEmpty()) {
            throw ContentException.illegalArgument("所属主题不可为空");
        }
        if (categoryId == null) {
            throw ContentException.illegalArgument("分类不可为空");
        }
        TitleThemeCategory entity = new TitleThemeCategory();
        entity.themeKey = t;
        entity.categoryId = categoryId;
        return entity;
    }
}
