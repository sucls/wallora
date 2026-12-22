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
import java.util.regex.Pattern;

/**
 * 分类。分类是数据不是枚举（方案 6.3）：新增频道只插一行，不改代码、不发版。
 *
 * <p>两级结构：{@code parentId == null} 为一级「类目」，非空为二级「分类」；
 * {@code searchKeyword} 是外部图源按分类采集时填入 URL 模板 {@code {query}} 的检索词。
 */
@Entity
@Table(name = "cms_categories")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Category {

    private static final Pattern SLUG = Pattern.compile("^[a-z0-9][a-z0-9-]{1,62}$");

    /** 主键（自增）。 */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 父级类目 ID；为空表示一级「类目」，非空表示二级「分类」。 */
    @Column(name = "parent_id")
    private Long parentId;

    /** 分类名称（展示名，最长 64 字符）。 */
    @Column(nullable = false, length = 64)
    private String name;

    /** 分类唯一标识（小写字母/数字/-，2–63 位；URL 与前端筛选使用）。 */
    @Column(nullable = false, length = 64, unique = true)
    private String slug;

    /** 排序值，数字越小越靠前。 */
    @Column(nullable = false)
    private int sort;

    /** 分类状态：{@code active} 启用；非启用不参与公开分类树与查询。 */
    @Column(nullable = false, length = 16)
    private String status = "active";

    /** 外部图源检索关键词；为空时按分类采集回退到 slug。 */
    @Column(name = "search_keyword", length = 128)
    private String searchKeyword;

    public static Category create(String name, String slug, int sort) {
        return create(name, slug, sort, null, null);
    }

    public static Category create(String name, String slug, int sort, Long parentId, String searchKeyword) {
        Category category = new Category();
        category.apply(name, slug, sort, parentId, searchKeyword);
        category.status = "active";
        return category;
    }

    /** 管理端更新：只改展示与归类属性，id 与 status 不变（停用走专门流程）。 */
    public void update(String name, String slug, int sort, Long parentId, String searchKeyword) {
        apply(name, slug, sort, parentId, searchKeyword);
    }

    private void apply(String name, String slug, int sort, Long parentId, String searchKeyword) {
        String n = name == null ? "" : name.trim();
        if (n.isEmpty()) {
            throw ContentException.illegalArgument("分类名称不可为空");
        }
        if (n.length() > 64) {
            throw ContentException.illegalArgument("分类名称不能超过 64 个字符");
        }
        String s = slug == null ? "" : slug.trim().toLowerCase(Locale.ROOT);
        if (!SLUG.matcher(s).matches()) {
            throw ContentException.illegalArgument("分类 slug 仅支持小写字母/数字/-，2-63 位: " + slug);
        }
        String kw = searchKeyword == null ? "" : searchKeyword.trim();
        if (kw.length() > 128) {
            throw ContentException.illegalArgument("检索关键词不能超过 128 个字符");
        }
        this.name = n;
        this.slug = s;
        this.sort = sort;
        this.parentId = parentId;
        this.searchKeyword = kw.isEmpty() ? null : kw;
    }
}
