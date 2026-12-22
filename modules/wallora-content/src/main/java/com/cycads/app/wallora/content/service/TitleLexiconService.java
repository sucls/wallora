package com.cycads.app.wallora.content.service;

import com.cycads.app.wallora.content.error.ContentException;
import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.common.error.ErrorCode;
import com.cycads.app.wallora.content.domain.Category;
import com.cycads.app.wallora.content.domain.Tag;
import com.cycads.app.wallora.content.domain.TagType;
import com.cycads.app.wallora.content.domain.TitleTerm;
import com.cycads.app.wallora.content.domain.TitleTheme;
import com.cycads.app.wallora.content.domain.TitleThemeAlias;
import com.cycads.app.wallora.content.domain.TitleThemeCategory;
import com.cycads.app.wallora.content.domain.TitleThemeTag;
import com.cycads.app.wallora.content.query.CategoryRepository;
import com.cycads.app.wallora.content.query.TagRepository;
import com.cycads.app.wallora.content.query.TagTypeRepository;
import com.cycads.app.wallora.content.query.TitleTermRepository;
import com.cycads.app.wallora.content.query.TitleThemeAliasRepository;
import com.cycads.app.wallora.content.query.TitleThemeCategoryRepository;
import com.cycads.app.wallora.content.query.TitleThemeRepository;
import com.cycads.app.wallora.content.query.TitleThemeTagRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 命名词库服务：从数据库加载主题/词条/别名/分类绑定/标签关联构建 {@link TitleLexicon} 缓存，
 * 并提供管理端的主题、词条、别名、匹配规则（关联分类与标签）维护与取名预览。
 *
 * <p>任何写操作后调用 {@link #invalidate()} 使缓存失效，下次取名时按新词库重建。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TitleLexiconService {

    private static final int MAX_PREVIEW = 10;
    private static final int PREVIEW_ATTEMPTS_FACTOR = 8;
    private static final String DEFAULT_THEME_KEY = "featured";
    private static final Map<String, Integer> KIND_ORDER = Map.of(
            TitleTerm.KIND_PREFIX, 0, TitleTerm.KIND_SUFFIX, 1, TitleTerm.KIND_STANDALONE, 2);

    private final TitleThemeRepository themeRepository;
    private final TitleTermRepository termRepository;
    private final TitleThemeAliasRepository aliasRepository;
    private final TitleThemeCategoryRepository themeCategoryRepository;
    private final TitleThemeTagRepository themeTagRepository;
    private final CategoryRepository categoryRepository;
    private final TagRepository tagRepository;
    private final TagTypeRepository tagTypeRepository;

    private volatile TitleLexicon cached;

    // ── 视图 ──────────────────────────────────────────────────────────────────

    public record AliasView(Long id, String alias, String themeKey) {
    }

    /** 主题关联的分类（可一级类目或二级分类）。 */
    public record ThemeCategoryView(Long id, String name, String slug, Long parentId, String parentName, boolean root) {
    }

    /** 主题关联的标签（按类型分组展示）。 */
    public record ThemeTagView(Long id, String name, String type) {
    }

    public record ThemeView(String themeKey, String name, int standalonePercent, boolean enabled, int sort,
                            long prefixCount, long suffixCount, long standaloneCount,
                            List<AliasView> aliases, List<ThemeCategoryView> categories,
                            List<ThemeTagView> tags) {
    }

    public record TermView(Long id, String themeKey, String kind, String term, boolean enabled) {
    }

    public record PreviewTitle(String title, String theme) {
    }

    // ── 生成用词库缓存 ──────────────────────────────────────────────────────────

    /** 当前启用的词库快照（首次调用或缓存失效后从数据库重建）。 */
    public TitleLexicon current() {
        TitleLexicon snapshot = cached;
        if (snapshot == null) {
            synchronized (this) {
                snapshot = cached;
                if (snapshot == null) {
                    snapshot = loadLexicon();
                    cached = snapshot;
                }
            }
        }
        return snapshot;
    }

    /** 词库发生任何变更后调用：下次取名按最新数据重建。 */
    public void invalidate() {
        cached = null;
        log.trace("命名词库缓存已失效");
    }

    private TitleLexicon loadLexicon() {
        List<TitleTheme> themes = themeRepository.findAllByOrderBySortAscThemeKeyAsc();
        List<TitleTerm> terms = termRepository.findAll();
        List<TitleThemeAlias> aliases = aliasRepository.findAll();
        Map<String, List<TitleTerm>> termsByTheme = terms.stream()
                .filter(TitleTerm::isEnabled)
                .sorted(Comparator.comparing(TitleTerm::getId, Comparator.nullsLast(Long::compareTo)))
                .collect(Collectors.groupingBy(TitleTerm::getThemeKey, LinkedHashMap::new, Collectors.toList()));
        List<TitleLexicon.Theme> themeList = themes.stream()
                .map(theme -> {
                    List<TitleTerm> own = termsByTheme.getOrDefault(theme.getThemeKey(), List.of());
                    return new TitleLexicon.Theme(
                            theme.getThemeKey(),
                            theme.getName(),
                            theme.getStandalonePercent(),
                            theme.isEnabled(),
                            termsOf(own, TitleTerm.KIND_PREFIX),
                            termsOf(own, TitleTerm.KIND_SUFFIX),
                            termsOf(own, TitleTerm.KIND_STANDALONE));
                })
                .toList();
        Map<String, String> aliasMap = new LinkedHashMap<>();
        for (TitleThemeAlias alias : aliases) {
            aliasMap.putIfAbsent(alias.getAlias(), alias.getThemeKey());
        }
        Map<Long, List<String>> categoryThemes = new LinkedHashMap<>();
        Map<String, Integer> themeOrder = new HashMap<>();
        for (int i = 0; i < themeList.size(); i++) {
            themeOrder.put(themeList.get(i).themeKey(), i);
        }
        for (TitleThemeCategory binding : themeCategoryRepository.findAll()) {
            if (!themeOrder.containsKey(binding.getThemeKey())) {
                continue;
            }
            categoryThemes.computeIfAbsent(binding.getCategoryId(), k -> new ArrayList<>()).add(binding.getThemeKey());
        }
        categoryThemes.values().forEach(keys ->
                keys.sort(Comparator.comparingInt(k -> themeOrder.getOrDefault(k, Integer.MAX_VALUE))));
        Map<Long, String> tagTypeById = tagRepository.findAll().stream()
                .collect(Collectors.toMap(Tag::getId, Tag::getType, (a, b) -> a));
        // 类型权重来自可维护的标签类型字典（管理端可调整）；未配置的类型按 1 分计
        Map<String, Integer> typeWeights = tagTypeRepository.findAll().stream()
                .collect(Collectors.toMap(TagType::getCode, TagType::getWeight, (a, b) -> a));
        Map<String, Map<Long, Integer>> themeTagWeights = new LinkedHashMap<>();
        for (TitleThemeTag themeTag : themeTagRepository.findAll()) {
            String type = tagTypeById.get(themeTag.getTagId());
            if (type == null) {
                continue;
            }
            themeTagWeights.computeIfAbsent(themeTag.getThemeKey(), k -> new LinkedHashMap<>())
                    .put(themeTag.getTagId(), typeWeights.getOrDefault(type, 1));
        }
        return new TitleLexicon(themeList, aliasMap, DEFAULT_THEME_KEY, categoryThemes, themeTagWeights);
    }

    private static List<String> termsOf(List<TitleTerm> terms, String kind) {
        List<String> list = new ArrayList<>();
        for (TitleTerm term : terms) {
            if (kind.equals(term.getKind())) {
                list.add(term.getTerm());
            }
        }
        return List.copyOf(list);
    }

    // ── 管理端：主题 ──────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<ThemeView> listThemes() {
        List<TitleTerm> terms = termRepository.findAll();
        List<TitleThemeAlias> aliases = aliasRepository.findAll();
        List<TitleThemeCategory> categoryBindings = themeCategoryRepository.findAll();
        Map<Long, Category> categoryById = categoryRepository.findAll().stream()
                .collect(Collectors.toMap(Category::getId, Function.identity(), (a, b) -> a));
        List<TitleThemeTag> tagBindings = themeTagRepository.findAll();
        Map<Long, Tag> tagById = tagRepository.findAll().stream()
                .collect(Collectors.toMap(Tag::getId, Function.identity(), (a, b) -> a));
        return themeRepository.findAllByOrderBySortAscThemeKeyAsc().stream()
                .map(theme -> toThemeView(theme, terms, aliases, categoryBindings, categoryById,
                        tagBindings, tagById))
                .toList();
    }

    @Transactional
    public ThemeView createTheme(String themeKey, String name, Integer standalonePercent,
                                 Boolean enabled, Integer sort) {
        TitleTheme theme;
        try {
            theme = TitleTheme.create(themeKey, name, standalonePercent, enabled, sort);
        } catch (IllegalArgumentException | BusinessException e) {
            throw bad(e.getMessage());
        }
        if (themeRepository.existsById(theme.getThemeKey())) {
            throw bad("主题键已存在: " + theme.getThemeKey());
        }
        TitleTheme saved = themeRepository.save(theme);
        invalidate();
        log.info("新增命名主题: themeKey={} name={}", saved.getThemeKey(), saved.getName());
        return toThemeView(saved, List.of(), List.of(), List.of(), Map.of(), List.of(), Map.of());
    }

    @Transactional
    public ThemeView updateTheme(String themeKey, String name, Integer standalonePercent, Boolean enabled) {
        String key = normalizeThemeKey(themeKey);
        TitleTheme theme = themeRepository.findById(key)
                .orElseThrow(() -> notFound("命名主题不存在: " + key));
        try {
            theme.update(name, standalonePercent, enabled);
        } catch (IllegalArgumentException | BusinessException e) {
            throw bad(e.getMessage());
        }
        TitleTheme saved = themeRepository.save(theme);
        invalidate();
        log.info("修改命名主题: themeKey={} enabled={}", saved.getThemeKey(), saved.isEnabled());
        return themeView(saved.getThemeKey());
    }

    // ── 管理端：词条 ──────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<TermView> listTerms(String themeKey, String kind, String keyword) {
        String themeFilter = blankToNull(themeKey);
        String kindFilter = kind == null || kind.isBlank() ? null : TitleTerm.validateKind(kind);
        String kw = keyword == null || keyword.isBlank() ? null : keyword.trim().toLowerCase(Locale.ROOT);
        return termRepository.findAll().stream()
                .filter(term -> themeFilter == null || themeFilter.equalsIgnoreCase(term.getThemeKey()))
                .filter(term -> kindFilter == null || kindFilter.equals(term.getKind()))
                .filter(term -> kw == null || term.getTerm().toLowerCase(Locale.ROOT).contains(kw))
                .sorted(Comparator
                        .comparing(TitleTerm::getThemeKey)
                        .thenComparingInt(term -> KIND_ORDER.getOrDefault(term.getKind(), 9))
                        .thenComparing(TitleTerm::getId, Comparator.nullsLast(Long::compareTo)))
                .map(TitleLexiconService::toTermView)
                .toList();
    }

    @Transactional
    public TermView createTerm(String themeKey, String kind, String term) {
        String key = normalizeThemeKey(themeKey);
        if (themeRepository.findById(key).isEmpty()) {
            throw notFound("命名主题不存在: " + key);
        }
        TitleTerm entity;
        try {
            entity = TitleTerm.create(key, kind, term);
        } catch (IllegalArgumentException | BusinessException e) {
            throw bad(e.getMessage());
        }
        if (termRepository.existsByThemeKeyAndKindAndTerm(entity.getThemeKey(), entity.getKind(), entity.getTerm())) {
            throw bad("同主题同类型词条已存在: " + entity.getKind() + ":" + entity.getTerm());
        }
        TitleTerm saved = termRepository.save(entity);
        invalidate();
        log.info("新增命名词条: id={} themeKey={} kind={}", saved.getId(), saved.getThemeKey(), saved.getKind());
        return toTermView(saved);
    }

    @Transactional
    public TermView updateTerm(Long id, String term, Boolean enabled) {
        TitleTerm entity = termRepository.findById(id)
                .orElseThrow(() -> notFound("词条不存在: " + id));
        String nextTerm = term == null ? null : term.trim();
        if (nextTerm != null && !nextTerm.isEmpty() && !nextTerm.equals(entity.getTerm())) {
            if (termRepository.existsByThemeKeyAndKindAndTerm(entity.getThemeKey(), entity.getKind(), nextTerm)) {
                throw bad("同主题同类型词条已存在: " + entity.getKind() + ":" + nextTerm);
            }
        }
        try {
            entity.update(term, enabled);
        } catch (IllegalArgumentException | BusinessException e) {
            throw bad(e.getMessage());
        }
        TitleTerm saved = termRepository.save(entity);
        invalidate();
        log.info("修改命名词条: id={} themeKey={} enabled={}", saved.getId(), saved.getThemeKey(), saved.isEnabled());
        return toTermView(saved);
    }

    @Transactional
    public void deleteTerm(Long id) {
        TitleTerm entity = termRepository.findById(id)
                .orElseThrow(() -> notFound("词条不存在: " + id));
        termRepository.delete(entity);
        invalidate();
        log.info("删除命名词条: id={} themeKey={}", entity.getId(), entity.getThemeKey());
    }

    // ── 管理端：别名 ──────────────────────────────────────────────────────────

    @Transactional
    public AliasView createAlias(String themeKey, String alias) {
        String key = normalizeThemeKey(themeKey);
        if (themeRepository.findById(key).isEmpty()) {
            throw notFound("命名主题不存在: " + key);
        }
        TitleThemeAlias entity;
        try {
            entity = TitleThemeAlias.create(key, alias);
        } catch (IllegalArgumentException | BusinessException e) {
            throw bad(e.getMessage());
        }
        if (aliasRepository.existsByAlias(entity.getAlias())) {
            throw bad("别名已被占用: " + entity.getAlias());
        }
        TitleThemeAlias saved = aliasRepository.save(entity);
        invalidate();
        log.info("新增命名主题别名: id={} themeKey={}", saved.getId(), saved.getThemeKey());
        return new AliasView(saved.getId(), saved.getAlias(), saved.getThemeKey());
    }

    @Transactional
    public void deleteAlias(Long id) {
        TitleThemeAlias entity = aliasRepository.findById(id)
                .orElseThrow(() -> notFound("别名不存在: " + id));
        aliasRepository.delete(entity);
        invalidate();
        log.info("删除命名主题别名: id={} themeKey={}", entity.getId(), entity.getThemeKey());
    }

    // ── 管理端：匹配规则（关联分类 / 关联标签） ────────────────────────────────

    /** 整体替换主题绑定的分类集合（可传一级类目或二级分类 ID）；传空数组解除全部关联。 */
    @Transactional
    public ThemeView replaceThemeCategories(String themeKey, List<Long> categoryIds) {
        String key = normalizeThemeKey(themeKey);
        if (themeRepository.findById(key).isEmpty()) {
            throw notFound("命名主题不存在: " + key);
        }
        List<Long> ids = distinctIds(categoryIds);
        if (!ids.isEmpty()) {
            List<Category> found = categoryRepository.findAllById(ids);
            if (found.size() != ids.size()) {
                throw bad("存在不存在的分类 ID");
            }
        }
        List<TitleThemeCategory> existing = themeCategoryRepository.findAllByThemeKeyOrderByCategoryIdAsc(key);
        Set<Long> target = new LinkedHashSet<>(ids);
        List<TitleThemeCategory> removed = existing.stream()
                .filter(binding -> !target.contains(binding.getCategoryId()))
                .toList();
        if (!removed.isEmpty()) {
            themeCategoryRepository.deleteAll(removed);
        }
        Set<Long> present = existing.stream()
                .map(TitleThemeCategory::getCategoryId)
                .collect(Collectors.toSet());
        List<TitleThemeCategory> added = ids.stream()
                .filter(id -> !present.contains(id))
                .map(id -> TitleThemeCategory.create(key, id))
                .toList();
        if (!added.isEmpty()) {
            themeCategoryRepository.saveAll(added);
        }
        invalidate();
        log.info("替换主题关联分类: themeKey={} 分类数={}", key, ids.size());
        return themeView(key);
    }

    /** 整体替换主题关联的标签集合（标签 ID）；传空数组解除全部关联。 */
    @Transactional
    public ThemeView replaceThemeTags(String themeKey, List<Long> tagIds) {
        String key = normalizeThemeKey(themeKey);
        if (themeRepository.findById(key).isEmpty()) {
            throw notFound("命名主题不存在: " + key);
        }
        List<Long> ids = distinctIds(tagIds);
        if (!ids.isEmpty()) {
            List<Tag> found = tagRepository.findAllById(ids);
            if (found.size() != ids.size()) {
                throw bad("存在不存在的标签 ID");
            }
        }
        List<TitleThemeTag> existing = themeTagRepository.findAllByThemeKeyOrderByTagIdAsc(key);
        Set<Long> target = new LinkedHashSet<>(ids);
        List<TitleThemeTag> removed = existing.stream()
                .filter(binding -> !target.contains(binding.getTagId()))
                .toList();
        if (!removed.isEmpty()) {
            themeTagRepository.deleteAll(removed);
        }
        Set<Long> present = existing.stream()
                .map(TitleThemeTag::getTagId)
                .collect(Collectors.toSet());
        List<TitleThemeTag> added = ids.stream()
                .filter(id -> !present.contains(id))
                .map(id -> TitleThemeTag.create(key, id))
                .toList();
        if (!added.isEmpty()) {
            themeTagRepository.saveAll(added);
        }
        invalidate();
        log.info("替换主题关联标签: themeKey={} 标签数={}", key, ids.size());
        return themeView(key);
    }

    // ── 管理端：取名预览 ──────────────────────────────────────────────────────

    /**
     * 用当前词库生成若干不重复的候选标题，便于调词后即时看到效果。
     * {@code themeKey} 为空时按默认主题解析；显式指定主题时允许预览已停用主题。
     */
    @Transactional(readOnly = true)
    public List<PreviewTitle> preview(String themeKey, Integer count) {
        int size = count == null ? 5 : count;
        if (size < 1 || size > MAX_PREVIEW) {
            throw bad("预览数量需在 1~" + MAX_PREVIEW + " 之间: " + size);
        }
        String key = blankToNull(themeKey);
        TitleLexicon lexicon = current();
        Random random = ThreadLocalRandom.current();
        Map<String, PreviewTitle> unique = new LinkedHashMap<>();
        String exclude = null;
        int attempts = size * PREVIEW_ATTEMPTS_FACTOR;
        for (int i = 0; i < attempts && unique.size() < size; i++) {
            TitleLexicon.Idea idea = key == null
                    ? lexicon.generate(null, null, exclude, random)
                    : lexicon.generateForTheme(key, exclude, random);
            if (unique.putIfAbsent(idea.title(), new PreviewTitle(idea.title(), idea.theme())) != null) {
                continue;
            }
            exclude = idea.title();
        }
        log.trace("命名预览: themeKey={} 请求数={} 实际生成={}", key, size, unique.size());
        return List.copyOf(unique.values());
    }

    // ── 辅助 ──────────────────────────────────────────────────────────────────

    private ThemeView themeView(String themeKey) {
        TitleTheme theme = themeRepository.findById(themeKey)
                .orElseThrow(() -> notFound("命名主题不存在: " + themeKey));
        Map<Long, Category> categoryById = categoryRepository.findAll().stream()
                .collect(Collectors.toMap(Category::getId, Function.identity(), (a, b) -> a));
        Map<Long, Tag> tagById = tagRepository.findAll().stream()
                .collect(Collectors.toMap(Tag::getId, Function.identity(), (a, b) -> a));
        return toThemeView(theme, termRepository.findAll(), aliasRepository.findAll(),
                themeCategoryRepository.findAllByThemeKeyOrderByCategoryIdAsc(themeKey), categoryById,
                themeTagRepository.findAllByThemeKeyOrderByTagIdAsc(themeKey), tagById);
    }

    private static ThemeView toThemeView(TitleTheme theme, List<TitleTerm> terms, List<TitleThemeAlias> aliases,
                                         List<TitleThemeCategory> categoryBindings,
                                         Map<Long, Category> categoryById,
                                         List<TitleThemeTag> tagBindings,
                                         Map<Long, Tag> tagById) {
        long prefix = 0;
        long suffix = 0;
        long standalone = 0;
        for (TitleTerm term : terms) {
            if (!theme.getThemeKey().equals(term.getThemeKey()) || !term.isEnabled()) {
                continue;
            }
            switch (term.getKind()) {
                case TitleTerm.KIND_PREFIX -> prefix++;
                case TitleTerm.KIND_SUFFIX -> suffix++;
                case TitleTerm.KIND_STANDALONE -> standalone++;
                default -> {
                }
            }
        }
        List<AliasView> aliasViews = aliases.stream()
                .filter(alias -> theme.getThemeKey().equals(alias.getThemeKey()))
                .sorted(Comparator.comparing(TitleThemeAlias::getAlias))
                .map(alias -> new AliasView(alias.getId(), alias.getAlias(), alias.getThemeKey()))
                .toList();
        List<ThemeCategoryView> categoryViews = categoryBindings.stream()
                .filter(binding -> theme.getThemeKey().equals(binding.getThemeKey()))
                .map(binding -> categoryById.get(binding.getCategoryId()))
                .filter(java.util.Objects::nonNull)
                .sorted(Comparator
                        .comparing((Category c) -> c.getParentId() == null ? 0 : 1)
                        .thenComparingInt(Category::getSort)
                        .thenComparing(Category::getId))
                .map(c -> {
                    Category parent = c.getParentId() == null ? null : categoryById.get(c.getParentId());
                    return new ThemeCategoryView(c.getId(), c.getName(), c.getSlug(), c.getParentId(),
                            parent == null ? null : parent.getName(), c.getParentId() == null);
                })
                .toList();
        List<ThemeTagView> tagViews = tagBindings.stream()
                .filter(binding -> theme.getThemeKey().equals(binding.getThemeKey()))
                .map(binding -> tagById.get(binding.getTagId()))
                .filter(java.util.Objects::nonNull)
                .sorted(Comparator.comparing(Tag::getType).thenComparing(Tag::getName))
                .map(t -> new ThemeTagView(t.getId(), t.getName(), t.getType()))
                .toList();
        return new ThemeView(theme.getThemeKey(), theme.getName(), theme.getStandalonePercent(),
                theme.isEnabled(), theme.getSort(), prefix, suffix, standalone, aliasViews,
                categoryViews, tagViews);
    }

    private static TermView toTermView(TitleTerm term) {
        return new TermView(term.getId(), term.getThemeKey(), term.getKind(), term.getTerm(), term.isEnabled());
    }

    private static List<Long> distinctIds(List<Long> raw) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        return new ArrayList<>(raw.stream()
                .filter(java.util.Objects::nonNull)
                .distinct()
                .toList());
    }

    private static String normalizeThemeKey(String themeKey) {
        String key = themeKey == null ? "" : themeKey.trim().toLowerCase(Locale.ROOT);
        if (key.isEmpty()) {
            throw bad("主题键不可为空");
        }
        return key;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static BusinessException bad(String message) {
        return ContentException.badRequest(message);
    }

    private static BusinessException notFound(String message) {
        return ContentException.notFound(message);
    }
}
