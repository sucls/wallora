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
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 标签类型字典（{@code cms_tag_types}）：管理端可维护标签的分类维度（默认 风格/主体/颜色/地点）。
 *
 * <p>{@code code} 与 {@code cms_tags.type} 对应（≤16 字符，小写字母/数字/下划线/连字符，创建后不可改）；
 * {@code weight} 为该类型标签在命名主题匹配时的计分权重；{@code color} 用于管理端展示。
 */
@Entity
@Table(name = "cms_tag_types")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TagType {

    /** 系统内置类型：自动打标、智能标签建议与命名匹配默认依赖这 4 个编码，不可删除。 */
    public static final Set<String> BUILTIN_CODES = Set.of("style", "subject", "color", "place");

    /** 默认标签类型（入库解析未带类型前缀时使用）。 */
    public static final String DEFAULT_CODE = "subject";

    public static final int MIN_WEIGHT = 1;
    public static final int MAX_WEIGHT = 20;

    private static final Pattern CODE_PATTERN = Pattern.compile("^[a-z][a-z0-9_-]{0,15}$");

    @Id
    @Column(name = "code", nullable = false, length = 16)
    private String code;

    @Column(name = "label", nullable = false, length = 32)
    private String label;

    @Column(name = "color", nullable = false, length = 16)
    private String color = "default";

    @Column(name = "weight", nullable = false)
    private int weight = 1;

    @Column(name = "sort", nullable = false)
    private int sort = 0;

    public static TagType create(String code, String label, String color, Integer weight, Integer sort) {
        TagType type = new TagType();
        type.code = normalizeCode(code);
        type.apply(label, color, weight, sort);
        return type;
    }

    /** 修改展示名、颜色、命名权重与排序；编码不可改。 */
    public void update(String label, String color, Integer weight, Integer sort) {
        apply(label, color, weight, sort);
    }

    private void apply(String label, String color, Integer weight, Integer sort) {
        this.label = requireLabel(label);
        this.color = normalizeColor(color);
        this.weight = normalizeWeight(weight);
        this.sort = sort == null ? 0 : sort;
    }

    public static String normalizeCode(String raw) {
        String code = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        if (code.isEmpty()) {
            throw ContentException.illegalArgument("类型编码不可为空");
        }
        if (!CODE_PATTERN.matcher(code).matches()) {
            throw ContentException.illegalArgument(
                    "类型编码需以小写字母开头，仅含小写字母/数字/下划线/连字符，最长 16 位: " + raw);
        }
        return code;
    }

    /** 供标签模块校验标签类型格式（动态类型是否存在由服务层查字典判断）。 */
    public static String normalizeTagType(String raw) {
        String type = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        if (type.isEmpty()) {
            throw ContentException.illegalArgument("标签类型不可为空");
        }
        if (!CODE_PATTERN.matcher(type).matches()) {
            throw ContentException.illegalArgument("标签类型格式非法: " + raw);
        }
        return type;
    }

    private static String requireLabel(String raw) {
        String label = raw == null ? "" : raw.trim();
        if (label.isEmpty()) {
            throw ContentException.illegalArgument("类型名称不可为空");
        }
        if (label.length() > 32) {
            throw ContentException.illegalArgument("类型名称不能超过 32 个字符");
        }
        return label;
    }

    private static String normalizeColor(String raw) {
        String color = raw == null || raw.isBlank() ? "default" : raw.trim();
        if (color.length() > 16) {
            throw ContentException.illegalArgument("展示颜色不能超过 16 个字符");
        }
        return color;
    }

    private static int normalizeWeight(Integer raw) {
        int weight = raw == null ? 1 : raw;
        if (weight < MIN_WEIGHT || weight > MAX_WEIGHT) {
            throw ContentException.illegalArgument("命名权重需在 " + MIN_WEIGHT + "–" + MAX_WEIGHT + " 之间");
        }
        return weight;
    }
}
