package com.cycads.app.wallora.content.service;

import com.cycads.app.wallora.content.error.ContentException;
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
 * 命名词库（纯内存模型）：由数据库中的主题、词条、别名、分类绑定与标签关联构建，按图片上下文解析主题并随机组合标题。
 *
 * <p>词库内容全部来自数据库，本类只负责规则：
 * <ul>
 *   <li>主题匹配顺序：图片直属分类绑定 → 父级类目绑定 → 标签加权匹配 → 历史 slug/别名规则 → 默认主题（featured）；</li>
 *   <li>分类可绑定多个主题，此时用图片标签命中分挑选，未命中取排序靠前的可用主题；标签权重 style/subject=3、place=2、color=1；</li>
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

    /** 主题解析结果：命中的主题键 + 命中方式（category / parent-category / tag / legacy / fallback）。 */
    public record Resolution(String themeKey, String matchedBy) {
    }

    /** 带解析依据的生成结果。 */
    public record Generation(Idea idea, Resolution resolution) {
    }

    public static final String MATCH_CATEGORY = "category";
    public static final String MATCH_PARENT_CATEGORY = "parent-category";
    public static final String MATCH_TAG = "tag";
    public static final String MATCH_LEGACY = "legacy";
    public static final String MATCH_FALLBACK = "fallback";

    private static final String DEFAULT_THEME_KEY = "featured";
    private static final int MAX_ATTEMPTS = 20;

    private final Map<String, Theme> themesByKey;
    private final List<Theme> orderedThemes;
    private final List<Map.Entry<String, String>> aliasesByLength;
    private final Map<Long, List<String>> categoryThemes;
    private final Map<String, Map<Long, Integer>> themeTagWeights;
    private final String defaultThemeKey;

    public TitleLexicon(List<Theme> themes, Map<String, String> aliases, String defaultThemeKey) {
        this(themes, aliases, defaultThemeKey, Map.of(), Map.of());
    }

    /**
     * @param themes          主题列表（按展示排序，顺序影响并列时的取舍）
     * @param aliases         别名 → 主题键（历史匹配规则）
     * @param defaultThemeKey 默认主题键（通常 featured）
     * @param categoryThemes  分类 ID → 绑定的主题键列表（保持主题排序）
     * @param themeTagWeights 主题键 → (标签 ID → 权重)
     */
    public TitleLexicon(List<Theme> themes, Map<String, String> aliases, String defaultThemeKey,
                        Map<Long, List<String>> categoryThemes,
                        Map<String, Map<Long, Integer>> themeTagWeights) {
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

        Map<Long, List<String>> categories = new LinkedHashMap<>();
        if (categoryThemes != null) {
            categoryThemes.forEach((categoryId, keys) -> {
                if (categoryId != null && keys != null && !keys.isEmpty()) {
                    categories.put(categoryId, List.copyOf(keys));
                }
            });
        }
        this.categoryThemes = categories;

        Map<String, Map<Long, Integer>> weights = new LinkedHashMap<>();
        if (themeTagWeights != null) {
            themeTagWeights.forEach((themeKey, byTag) -> {
                if (themeKey != null && byTag != null && !byTag.isEmpty()) {
                    weights.put(themeKey, Map.copyOf(byTag));
                }
            });
        }
        this.themeTagWeights = weights;
    }

    public String defaultThemeKey() {
        return defaultThemeKey;
    }

    /** 解析分类名/slug 命中的主题键（仅历史规则：exact slug → 别名 → 默认主题）；词库无可用主题时抛业务异常。 */
    public String resolveThemeKey(String categorySlug, String categoryName) {
        Theme legacy = resolveLegacy(categorySlug, categoryName);
        return (legacy != null ? legacy : fallbackTheme()).themeKey();
    }

    /**
     * 按完整图片上下文解析主题：直属分类绑定 → 父级类目绑定 → 标签加权匹配 → 历史 slug/别名 → 默认主题。
     * 任一步命中的主题都必须是「启用且词条可用」的主题。
     */
    public Resolution resolve(Long categoryId, Long parentCategoryId, List<Long> tagIds,
                              String categorySlug, String categoryName) {
        Theme direct = categoryId == null ? null : pickBoundTheme(categoryThemes.get(categoryId), tagIds);
        if (direct != null) {
            return new Resolution(direct.themeKey(), MATCH_CATEGORY);
        }
        Theme parent = parentCategoryId == null ? null
                : pickBoundTheme(categoryThemes.get(parentCategoryId), tagIds);
        if (parent != null) {
            return new Resolution(parent.themeKey(), MATCH_PARENT_CATEGORY);
        }
        Theme byTag = pickByTags(tagIds);
        if (byTag != null) {
            return new Resolution(byTag.themeKey(), MATCH_TAG);
        }
        Theme legacy = resolveLegacy(categorySlug, categoryName);
        if (legacy != null) {
            return new Resolution(legacy.themeKey(), MATCH_LEGACY);
        }
        return new Resolution(fallbackTheme().themeKey(), MATCH_FALLBACK);
    }

    /** 按分类生成一个候选标题（避开 {@code exclude}，20 次内仍重复则直接返回）。 */
    public Idea generate(String categorySlug, String categoryName, String exclude) {
        return generate(categorySlug, categoryName, exclude, ThreadLocalRandom.current());
    }

    public Idea generate(String categorySlug, String categoryName, String exclude, Random random) {
        Theme legacy = resolveLegacy(categorySlug, categoryName);
        Theme theme = legacy != null ? legacy : fallbackTheme();
        return generateFrom(theme, exclude, random);
    }

    /** 按完整图片上下文生成候选标题，并返回命中的主题与命中方式。 */
    public Generation generate(Long categoryId, Long parentCategoryId, List<Long> tagIds,
                               String categorySlug, String categoryName, String exclude, Random random) {
        Resolution resolution = resolve(categoryId, parentCategoryId, tagIds, categorySlug, categoryName);
        Theme theme = themesByKey.get(resolution.themeKey());
        if (!isSelectable(theme)) {
            theme = fallbackTheme();
            resolution = new Resolution(theme.themeKey(), resolution.matchedBy());
        }
        return new Generation(generateFrom(theme, exclude, random), resolution);
    }

    /** 按指定主题键生成候选（预览允许使用已停用主题，只要词条非空）。 */
    public Idea generateForTheme(String themeKey, String exclude, Random random) {
        String key = themeKey == null ? "" : themeKey.trim().toLowerCase(Locale.ROOT);
        Theme theme = themesByKey.get(key);
        if (theme == null) {
            throw ContentException.notFound("命名主题不存在: " + themeKey);
        }
        if (!theme.usable()) {
            throw ContentException.badRequest("主题「" + theme.name() + "」没有启用中的词条");
        }
        return generateFrom(theme, exclude, random);
    }

    /** 指定主题当前是否可被生成器命中（存在、启用且词条可用）。 */
    public boolean isSelectableTheme(String themeKey) {
        return isSelectable(themesByKey.get(themeKey));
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

    /** 分类绑定的主题候选：多个时按标签命中分挑选，未命中取排序靠前的可用主题。 */
    private Theme pickBoundTheme(List<String> themeKeys, List<Long> tagIds) {
        if (themeKeys == null || themeKeys.isEmpty()) {
            return null;
        }
        Theme best = null;
        int bestScore = 0;
        for (String key : themeKeys) {
            Theme theme = themesByKey.get(key);
            if (!isSelectable(theme)) {
                continue;
            }
            int score = tagScore(theme.themeKey(), tagIds);
            if (best == null || score > bestScore) {
                best = theme;
                bestScore = score;
            }
        }
        return best;
    }

    /** 全主题按标签加权计分，取最高分的可用主题（并列取排序靠前者）；无命中返回 null。 */
    private Theme pickByTags(List<Long> tagIds) {
        if (tagIds == null || tagIds.isEmpty() || themeTagWeights.isEmpty()) {
            return null;
        }
        Theme best = null;
        int bestScore = 0;
        for (Theme theme : orderedThemes) {
            if (!isSelectable(theme)) {
                continue;
            }
            int score = tagScore(theme.themeKey(), tagIds);
            if (score > bestScore) {
                best = theme;
                bestScore = score;
            }
        }
        return best;
    }

    private int tagScore(String themeKey, List<Long> tagIds) {
        if (tagIds == null || tagIds.isEmpty()) {
            return 0;
        }
        Map<Long, Integer> weights = themeTagWeights.get(themeKey);
        if (weights == null || weights.isEmpty()) {
            return 0;
        }
        int score = 0;
        for (Long tagId : tagIds) {
            if (tagId != null) {
                score += weights.getOrDefault(tagId, 0);
            }
        }
        return score;
    }

    /** 历史规则：分类 slug 精确等于主题键 → 最长别名匹配 slug/中文名；未命中返回 null。 */
    private Theme resolveLegacy(String slug, String name) {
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
        return null;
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
        throw ContentException.badRequest("命名词库暂无可用主题，请先在命名词库中启用主题并维护词条");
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
