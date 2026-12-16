package com.cycads.app.wallora.content.service;

import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.common.error.ErrorCode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 命名词库（纯内存模型）：由数据库中的主题、词条与别名构建，按分类解析主题并随机组合标题。
 *
 * <p>词库内容已迁入数据库（V5 迁移），本类不再内置任何业务词表，只负责规则：
 * <ul>
 *   <li>主题匹配：分类 slug 精确等于主题键 → 按最长别名匹配 slug / 中文分类名 → 默认主题（featured，需启用且可用）；</li>
 *   <li>标题组合：按主题的独立短标题概率随机取 standalone，否则 prefix + suffix；</li>
 *   <li>只使用启用主题下启用的词条；没有任何可用主题时抛 {@code BAD_REQUEST} 提示先去维护词库。</li>
 * </ul>
 */
public final class TitleLexicon {

    /** 单个主题的可用词条。 */
    public record Theme(String themeKey, String name, int standalonePercent, boolean enabled,
                        List<String> prefixes, List<String> suffixes, List<String> standalones) {

        public boolean usable() {
            return !prefixes.isEmpty() || !suffixes.isEmpty() || !standalones.isEmpty();
        }
    }

    /** 生成结果：标题 + 命中的主题键。 */
    public record Idea(String title, String theme) {
    }

    private static final String DEFAULT_THEME_KEY = "featured";
    private static final int MAX_ATTEMPTS = 20;

    private final Map<String, Theme> themesByKey;
    private final List<Theme> orderedThemes;
    private final List<Map.Entry<String, String>> aliasesByLength;
    private final String defaultThemeKey;

    public TitleLexicon(List<Theme> themes, Map<String, String> aliases, String defaultThemeKey) {
        Map<String, Theme> byKey = new LinkedHashMap<>();
        for (Theme theme : themes == null ? List.<Theme>of() : themes) {
            byKey.put(theme.themeKey(), theme);
        }
        this.themesByKey = byKey;
        this.orderedThemes = List.copyOf(byKey.values());
        this.defaultThemeKey = defaultThemeKey == null || defaultThemeKey.isBlank()
                ? DEFAULT_THEME_KEY : defaultThemeKey.trim().toLowerCase(Locale.ROOT);
        List<Map.Entry<String, String>> normalizedAliases = new ArrayList<>();
        if (aliases != null) {
            aliases.forEach((alias, themeKey) -> {
                if (alias != null && !alias.isBlank() && themeKey != null && !themeKey.isBlank()) {
                    normalizedAliases.add(Map.entry(alias.trim().toLowerCase(Locale.ROOT),
                            themeKey.trim().toLowerCase(Locale.ROOT)));
                }
            });
        }
        normalizedAliases.sort((a, b) -> Integer.compare(b.getKey().length(), a.getKey().length()));
        this.aliasesByLength = List.copyOf(normalizedAliases);
    }

    public String defaultThemeKey() {
        return defaultThemeKey;
    }

    /** 解析分类名/slug 命中的主题键；词库无可用主题时抛业务异常。 */
    public String resolveThemeKey(String categorySlug, String categoryName) {
        return resolveTheme(categorySlug, categoryName).themeKey();
    }

    /** 按分类生成一个候选标题（避开 {@code exclude}，20 次内仍重复则直接返回）。 */
    public Idea generate(String categorySlug, String categoryName, String exclude) {
        return generate(categorySlug, categoryName, exclude, ThreadLocalRandom.current());
    }

    public Idea generate(String categorySlug, String categoryName, String exclude, Random random) {
        Theme theme = resolveTheme(categorySlug, categoryName);
        return generateFrom(theme, exclude, random);
    }

    /** 按指定主题键生成候选（预览允许使用已停用主题，只要词条非空）。 */
    public Idea generateForTheme(String themeKey, String exclude, Random random) {
        String key = themeKey == null ? "" : themeKey.trim().toLowerCase(Locale.ROOT);
        Theme theme = themesByKey.get(key);
        if (theme == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "命名主题不存在: " + themeKey);
        }
        if (!theme.usable()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "主题「" + theme.name() + "」没有启用中的词条");
        }
        return generateFrom(theme, exclude, random);
    }

    private Idea generateFrom(Theme theme, String exclude, Random random) {
        String skip = exclude == null ? "" : exclude.trim();
        String title = null;
        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            title = nextTitle(theme, random);
            if (!title.equalsIgnoreCase(skip)) {
                break;
            }
        }
        return new Idea(title, theme.themeKey());
    }

    private Theme resolveTheme(String slug, String name) {
        String s = slug == null ? "" : slug.trim().toLowerCase(Locale.ROOT);
        String n = name == null ? "" : name.trim();
        if (!s.isEmpty()) {
            Theme exact = themesByKey.get(s);
            if (isSelectable(exact)) {
                return exact;
            }
        }
        for (Map.Entry<String, String> entry : aliasesByLength) {
            String alias = entry.getKey();
            boolean matched = (!s.isEmpty() && s.contains(alias)) || (!n.isEmpty() && n.contains(alias));
            if (matched) {
                Theme target = themesByKey.get(entry.getValue());
                if (isSelectable(target)) {
                    return target;
                }
            }
        }
        return fallbackTheme();
    }

    private Theme fallbackTheme() {
        Theme preferred = themesByKey.get(defaultThemeKey);
        if (isSelectable(preferred)) {
            return preferred;
        }
        for (Theme theme : orderedThemes) {
            if (isSelectable(theme)) {
                return theme;
            }
        }
        throw new BusinessException(ErrorCode.BAD_REQUEST, "命名词库暂无可用主题，请先在命名词库中启用主题并维护词条");
    }

    private static boolean isSelectable(Theme theme) {
        return theme != null && theme.enabled() && theme.usable();
    }

    private static String nextTitle(Theme theme, Random random) {
        boolean standalone = !theme.standalones().isEmpty()
                && random.nextInt(100) < theme.standalonePercent();
        if (standalone || (theme.prefixes().isEmpty() && theme.suffixes().isEmpty())) {
            return pick(theme.standalones(), random);
        }
        if (theme.prefixes().isEmpty()) {
            return pick(theme.suffixes(), random);
        }
        if (theme.suffixes().isEmpty()) {
            return pick(theme.prefixes(), random);
        }
        return pick(theme.prefixes(), random) + pick(theme.suffixes(), random);
    }

    private static String pick(List<String> pool, Random random) {
        return pool.get(random.nextInt(pool.size()));
    }
}
