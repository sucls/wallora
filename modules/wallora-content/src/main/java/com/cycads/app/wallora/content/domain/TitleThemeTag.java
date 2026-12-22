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
 * 命名主题与标签的关联（{@code title_theme_tags}）：图片标签命中主题关联标签时按标签类型加权计分。
 *
 * <p>权重在词库构建时按标签类型确定：{@code style/subject = 3}、{@code place = 2}、{@code color = 1}；
 * 同一主题命中多个标签时累加，得分最高的可用主题胜出（并列取主题排序靠前者）。
 */
@Entity
@Table(name = "cms_title_theme_tags")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TitleThemeTag {

    /** 主键（自增）。 */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 所属主题键。 */
    @Column(name = "theme_key", nullable = false, length = 32)
    private String themeKey;

    /** 关联标签 ID。 */
    @Column(name = "tag_id", nullable = false)
    private Long tagId;

    public static TitleThemeTag create(String themeKey, Long tagId) {
        String t = themeKey == null ? "" : themeKey.trim().toLowerCase(Locale.ROOT);
        if (t.isEmpty()) {
            throw ContentException.illegalArgument("所属主题不可为空");
        }
        if (tagId == null) {
            throw ContentException.illegalArgument("标签不可为空");
        }
        TitleThemeTag entity = new TitleThemeTag();
        entity.themeKey = t;
        entity.tagId = tagId;
        return entity;
    }
}
