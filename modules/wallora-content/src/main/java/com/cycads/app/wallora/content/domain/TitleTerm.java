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
import java.util.Set;

/**
 * 命名词条：挂在某个主题下，按 {@code prefix}（修饰意象）/ {@code suffix}（主体名词）/
 * {@code standalone}（独立标题）三类组合出候选标题。
 *
 * <p>同一主题同类型下词条不可重复（数据库唯一约束兜底）；停用词条不参与生成。
 */
@Entity
@Table(name = "cms_title_terms")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TitleTerm {

    public static final String KIND_PREFIX = "prefix";
    public static final String KIND_SUFFIX = "suffix";
    public static final String KIND_STANDALONE = "standalone";
    public static final Set<String> KINDS = Set.of(KIND_PREFIX, KIND_SUFFIX, KIND_STANDALONE);

    /** 主键（自增）。 */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 所属主题键。 */
    @Column(name = "theme_key", nullable = false, length = 32)
    private String themeKey;

    /** prefix | suffix | standalone */
    @Column(nullable = false, length = 16)
    private String kind;

    /** 词条文本（1~32 字符）。 */
    @Column(nullable = false, length = 32)
    private String term;

    /** 是否启用。 */
    @Column(nullable = false)
    private boolean enabled;

    public static TitleTerm create(String themeKey, String kind, String term) {
        String t = themeKey == null ? "" : themeKey.trim().toLowerCase(Locale.ROOT);
        if (t.isEmpty()) {
            throw ContentException.illegalArgument("所属主题不可为空");
        }
        TitleTerm entity = new TitleTerm();
        entity.themeKey = t;
        entity.kind = validateKind(kind);
        entity.term = validateTerm(term);
        entity.enabled = true;
        return entity;
    }

    /** 修改词条文本与启用状态（null 表示保持原值）。 */
    public void update(String term, Boolean enabled) {
        if (term != null) {
            this.term = validateTerm(term);
        }
        if (enabled != null) {
            this.enabled = enabled;
        }
    }

    public static String validateKind(String kind) {
        String k = kind == null ? "" : kind.trim().toLowerCase(Locale.ROOT);
        if (!KINDS.contains(k)) {
            throw ContentException.illegalArgument("词条类型仅支持 prefix/suffix/standalone: " + kind);
        }
        return k;
    }

    private static String validateTerm(String term) {
        String t = term == null ? "" : term.trim();
        if (t.isEmpty()) {
            throw ContentException.illegalArgument("词条不可为空");
        }
        if (t.length() > 32) {
            throw ContentException.illegalArgument("词条不能超过 32 个字符");
        }
        return t;
    }
}
