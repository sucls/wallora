package com.cycads.app.wallora.content.service;

import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.common.error.ErrorCode;
import com.cycads.app.wallora.content.domain.TitleTerm;
import com.cycads.app.wallora.content.domain.TitleTheme;
import com.cycads.app.wallora.content.domain.TitleThemeAlias;
import com.cycads.app.wallora.content.query.TitleTermRepository;
import com.cycads.app.wallora.content.query.TitleThemeAliasRepository;
import com.cycads.app.wallora.content.query.TitleThemeRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;

/**
 * 命名词库服务：从数据库加载主题/词条/别名构建 {@link TitleLexicon} 缓存，
 * 并提供管理端的主题、词条、别名维护与取名预览。
 *
 * <p>任何写操作后调用 {@link #invalidate()} 使缓存失效，下次取名时按新词库重建。
 */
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

    private volatile TitleLexicon cached;

    // ── 视图 ──────────────────────────────────────────────────────────────────

    public record AliasView(Long id, String alias, String themeKey) {
    }

    public record ThemeView(String themeKey, String name, int standalonePercent, boolean enabled, int sort,
                            long prefixCount, long suffixCount, long standaloneCount, List<AliasView> aliases) {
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
        return new TitleLexicon(themeList, aliasMap, DEFAULT_THEME_KEY);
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
        return themeRepository.findAllByOrderBySortAscThemeKeyAsc().stream()
                .map(theme -> toThemeView(theme, terms, aliases))
                .toList();
    }

    @Transactional
    public ThemeView createTheme(String themeKey, String name, Integer standalonePercent,
                                 Boolean enabled, Integer sort) {
        TitleTheme theme;
        try {
            theme = TitleTheme.create(themeKey, name, standalonePercent, enabled, sort);
        } catch (IllegalArgumentException e) {
            throw bad(e.getMessage());
        }
        if (themeRepository.existsById(theme.getThemeKey())) {
            throw bad("主题键已存在: " + theme.getThemeKey());
        }
        TitleTheme saved = themeRepository.save(theme);
        invalidate();
        return toThemeView(saved, List.of(), List.of());
    }

    @Transactional
    public ThemeView updateTheme(String themeKey, String name, Integer standalonePercent, Boolean enabled) {
        String key = normalizeThemeKey(themeKey);
        TitleTheme theme = themeRepository.findById(key)
                .orElseThrow(() -> notFound("命名主题不存在: " + key));
        try {
            theme.update(name, standalonePercent, enabled);
        } catch (IllegalArgumentException e) {
            throw bad(e.getMessage());
        }
        TitleTheme saved = themeRepository.save(theme);
        invalidate();
        return toThemeView(saved, termRepository.findAll(), aliasRepository.findAll());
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
        } catch (IllegalArgumentException e) {
            throw bad(e.getMessage());
        }
        if (termRepository.existsByThemeKeyAndKindAndTerm(entity.getThemeKey(), entity.getKind(), entity.getTerm())) {
            throw bad("同主题同类型词条已存在: " + entity.getKind() + ":" + entity.getTerm());
        }
        TitleTerm saved = termRepository.save(entity);
        invalidate();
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
        } catch (IllegalArgumentException e) {
            throw bad(e.getMessage());
        }
        TitleTerm saved = termRepository.save(entity);
        invalidate();
        return toTermView(saved);
    }

    @Transactional
    public void deleteTerm(Long id) {
        TitleTerm entity = termRepository.findById(id)
                .orElseThrow(() -> notFound("词条不存在: " + id));
        termRepository.delete(entity);
        invalidate();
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
        } catch (IllegalArgumentException e) {
            throw bad(e.getMessage());
        }
        if (aliasRepository.existsByAlias(entity.getAlias())) {
            throw bad("别名已被占用: " + entity.getAlias());
        }
        TitleThemeAlias saved = aliasRepository.save(entity);
        invalidate();
        return new AliasView(saved.getId(), saved.getAlias(), saved.getThemeKey());
    }

    @Transactional
    public void deleteAlias(Long id) {
        TitleThemeAlias entity = aliasRepository.findById(id)
                .orElseThrow(() -> notFound("别名不存在: " + id));
        aliasRepository.delete(entity);
        invalidate();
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
        return List.copyOf(unique.values());
    }

    // ── 辅助 ──────────────────────────────────────────────────────────────────

    private static ThemeView toThemeView(TitleTheme theme, List<TitleTerm> terms, List<TitleThemeAlias> aliases) {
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
        return new ThemeView(theme.getThemeKey(), theme.getName(), theme.getStandalonePercent(),
                theme.isEnabled(), theme.getSort(), prefix, suffix, standalone, aliasViews);
    }

    private static TermView toTermView(TitleTerm term) {
        return new TermView(term.getId(), term.getThemeKey(), term.getKind(), term.getTerm(), term.isEnabled());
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
        return new BusinessException(ErrorCode.BAD_REQUEST, message);
    }

    private static BusinessException notFound(String message) {
        return new BusinessException(ErrorCode.NOT_FOUND, message);
    }
}
