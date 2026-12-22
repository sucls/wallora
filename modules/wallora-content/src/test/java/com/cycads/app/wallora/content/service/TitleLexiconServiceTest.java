package com.cycads.app.wallora.content.service;

import com.cycads.app.wallora.common.error.BusinessException;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TitleLexiconServiceTest {

    private TitleThemeRepository themeRepository;
    private TitleTermRepository termRepository;
    private TitleThemeAliasRepository aliasRepository;
    private TitleThemeCategoryRepository themeCategoryRepository;
    private TitleThemeTagRepository themeTagRepository;
    private CategoryRepository categoryRepository;
    private TagRepository tagRepository;
    private TagTypeRepository tagTypeRepository;
    private TitleLexiconService service;

    @BeforeEach
    void setUp() {
        themeRepository = mock(TitleThemeRepository.class);
        termRepository = mock(TitleTermRepository.class);
        aliasRepository = mock(TitleThemeAliasRepository.class);
        themeCategoryRepository = mock(TitleThemeCategoryRepository.class);
        themeTagRepository = mock(TitleThemeTagRepository.class);
        categoryRepository = mock(CategoryRepository.class);
        tagRepository = mock(TagRepository.class);
        tagTypeRepository = mock(TagTypeRepository.class);
        when(tagTypeRepository.findAll()).thenReturn(List.of(
                TagType.create("style", "风格", "geekblue", 3, 0),
                TagType.create("subject", "主体", "cyan", 3, 1),
                TagType.create("color", "颜色", "magenta", 1, 2),
                TagType.create("place", "地点", "gold", 2, 3)));
        service = new TitleLexiconService(themeRepository, termRepository, aliasRepository,
                themeCategoryRepository, themeTagRepository, categoryRepository, tagRepository, tagTypeRepository);
    }

    private static TitleTheme theme(String key, String name, int percent, boolean enabled, int sort) {
        return TitleTheme.create(key, name, percent, enabled, sort);
    }

    private static TitleTerm term(long id, String themeKey, String kind, String text, boolean enabled) {
        TitleTerm term = TitleTerm.create(themeKey, kind, text);
        if (!enabled) {
            term.update(null, false);
        }
        ReflectionTestUtils.setField(term, "id", id);
        return term;
    }

    private static TitleThemeAlias alias(long id, String themeKey, String alias) {
        TitleThemeAlias entity = TitleThemeAlias.create(themeKey, alias);
        ReflectionTestUtils.setField(entity, "id", id);
        return entity;
    }

    @Test
    void cachesLexiconAndReloadsAfterMutation() {
        when(themeRepository.findAllByOrderBySortAscThemeKeyAsc())
                .thenReturn(List.of(theme("anime", "动漫", 0, true, 0)));
        when(termRepository.findAll()).thenReturn(List.of(
                term(1L, "anime", "prefix", "星海", true),
                term(2L, "anime", "suffix", "旅人", true)));
        when(aliasRepository.findAll()).thenReturn(List.of(alias(1L, "anime", "comic")));
        when(themeRepository.findById("anime"))
                .thenReturn(Optional.of(theme("anime", "动漫", 0, true, 0)));

        TitleLexicon first = service.current();
        TitleLexicon second = service.current();
        assertThat(first).isSameAs(second);
        assertThat(first.generate("comic", null, null).theme()).isEqualTo("anime");
        verify(themeRepository, times(1)).findAllByOrderBySortAscThemeKeyAsc();

        when(termRepository.save(any(TitleTerm.class))).thenAnswer(invocation -> {
            TitleTerm saved = invocation.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", 3L);
            return saved;
        });
        service.createTerm("anime", "standalone", "风起时");

        TitleLexicon reloaded = service.current();
        assertThat(reloaded).isNotSameAs(first);
        verify(themeRepository, times(2)).findAllByOrderBySortAscThemeKeyAsc();
    }

    @Test
    void listsThemesWithEnabledCountsAndAliases() {
        when(themeRepository.findAllByOrderBySortAscThemeKeyAsc())
                .thenReturn(List.of(theme("anime", "动漫", 14, true, 0), theme("cute", "可爱", 20, false, 1)));
        when(termRepository.findAll()).thenReturn(List.of(
                term(1L, "anime", "prefix", "星海", true),
                term(2L, "anime", "suffix", "旅人", true),
                term(3L, "anime", "standalone", "风起时", true),
                term(4L, "anime", "prefix", "停用词", false),
                term(5L, "cute", "prefix", "软糖", true)));
        when(aliasRepository.findAll()).thenReturn(List.of(
                alias(1L, "anime", "comic"), alias(2L, "anime", "acg"), alias(3L, "cute", "kawaii")));

        List<TitleLexiconService.ThemeView> views = service.listThemes();

        assertThat(views).hasSize(2);
        TitleLexiconService.ThemeView anime = views.get(0);
        assertThat(anime.themeKey()).isEqualTo("anime");
        assertThat(anime.prefixCount()).isEqualTo(1);
        assertThat(anime.suffixCount()).isEqualTo(1);
        assertThat(anime.standaloneCount()).isEqualTo(1);
        assertThat(anime.aliases()).extracting(TitleLexiconService.AliasView::alias)
                .containsExactly("acg", "comic");
        assertThat(views.get(1).enabled()).isFalse();
    }

    @Test
    void createTermValidatesKindThemeAndDuplicates() {
        when(themeRepository.findById("anime")).thenReturn(Optional.of(theme("anime", "动漫", 14, true, 0)));
        when(themeRepository.findById("missing")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.createTerm("missing", "prefix", "星海"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("命名主题不存在");
        assertThatThrownBy(() -> service.createTerm("anime", "other", "星海"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("词条类型仅支持");
        when(termRepository.existsByThemeKeyAndKindAndTerm("anime", "prefix", "星海")).thenReturn(true);
        assertThatThrownBy(() -> service.createTerm("anime", "prefix", "星海"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("已存在");
        verify(termRepository, never()).save(any());

        when(termRepository.existsByThemeKeyAndKindAndTerm("anime", "standalone", "风起时")).thenReturn(false);
        when(termRepository.save(any(TitleTerm.class))).thenAnswer(invocation -> {
            TitleTerm saved = invocation.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", 42L);
            return saved;
        });
        TitleLexiconService.TermView created = service.createTerm("anime", "standalone", " 风起时 ");
        assertThat(created.id()).isEqualTo(42L);
        assertThat(created.term()).isEqualTo("风起时");
        assertThat(created.kind()).isEqualTo("standalone");
    }

    @Test
    void updateTermChecksDuplicateAndNotFound() {
        TitleTerm existing = term(7L, "anime", "prefix", "星海", true);
        when(termRepository.findById(7L)).thenReturn(Optional.of(existing));
        when(termRepository.findById(8L)).thenReturn(Optional.empty());
        when(termRepository.existsByThemeKeyAndKindAndTerm("anime", "prefix", "绯色")).thenReturn(true);

        assertThatThrownBy(() -> service.updateTerm(8L, "x", true))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("词条不存在");
        assertThatThrownBy(() -> service.updateTerm(7L, "绯色", null))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("已存在");
        assertThatThrownBy(() -> service.updateTerm(7L, "  ", null))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("词条不可为空");

        when(termRepository.save(existing)).thenReturn(existing);
        TitleLexiconService.TermView updated = service.updateTerm(7L, null, false);
        assertThat(updated.enabled()).isFalse();
        assertThat(updated.term()).isEqualTo("星海");
    }

    @Test
    void managesAliasesAndDeletes() {
        when(themeRepository.findById("anime")).thenReturn(Optional.of(theme("anime", "动漫", 14, true, 0)));
        when(aliasRepository.existsByAlias("comic")).thenReturn(true);
        assertThatThrownBy(() -> service.createAlias("anime", "Comic"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("别名已被占用");

        when(aliasRepository.existsByAlias("二次元")).thenReturn(false);
        when(aliasRepository.save(any(TitleThemeAlias.class))).thenAnswer(invocation -> {
            TitleThemeAlias saved = invocation.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", 5L);
            return saved;
        });
        TitleLexiconService.AliasView view = service.createAlias("anime", " 二次元 ");
        assertThat(view.alias()).isEqualTo("二次元");

        TitleThemeAlias stored = alias(6L, "anime", "manga");
        when(aliasRepository.findById(6L)).thenReturn(Optional.of(stored));
        service.deleteAlias(6L);
        verify(aliasRepository).delete(stored);
        when(aliasRepository.findById(404L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.deleteAlias(404L))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("别名不存在");
    }

    @Test
    void previewGeneratesDistinctTitlesAndValidatesCount() {
        when(themeRepository.findAllByOrderBySortAscThemeKeyAsc())
                .thenReturn(List.of(theme("anime", "动漫", 0, true, 0)));
        when(termRepository.findAll()).thenReturn(List.of(
                term(1L, "anime", "prefix", "星海", true),
                term(2L, "anime", "suffix", "旅人", true),
                term(3L, "anime", "suffix", "黄昏", true)));
        when(aliasRepository.findAll()).thenReturn(List.of());

        List<TitleLexiconService.PreviewTitle> preview = service.preview("anime", 2);
        assertThat(preview).hasSize(2);
        assertThat(preview).extracting(TitleLexiconService.PreviewTitle::theme).containsOnly("anime");
        assertThat(preview).extracting(TitleLexiconService.PreviewTitle::title).doesNotHaveDuplicates();

        assertThatThrownBy(() -> service.preview("anime", 11))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("预览数量");
        assertThatThrownBy(() -> service.preview("nope", 3))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("不存在");
    }

    private static Category category(long id, String name, String slug, Long parentId) {
        Category category = Category.create(name, slug, (int) id, parentId, slug);
        ReflectionTestUtils.setField(category, "id", id);
        return category;
    }

    private static Tag tag(long id, String name, String type) {
        Tag tag = Tag.create(name, type, null);
        ReflectionTestUtils.setField(tag, "id", id);
        return tag;
    }

    @Test
    void loadsCategoryBindingsAndTagWeightsIntoCurrentLexicon() {
        when(themeRepository.findAllByOrderBySortAscThemeKeyAsc())
                .thenReturn(List.of(theme("anime", "动漫", 0, true, 0), theme("featured", "精选", 0, true, 1)));
        when(termRepository.findAll()).thenReturn(List.of(
                term(1L, "anime", "prefix", "星海", true),
                term(2L, "anime", "suffix", "旅人", true),
                term(3L, "featured", "prefix", "流光", true),
                term(4L, "featured", "suffix", "漫步", true)));
        when(aliasRepository.findAll()).thenReturn(List.of());
        when(themeCategoryRepository.findAll()).thenReturn(List.of(TitleThemeCategory.create("anime", 10L)));
        when(tagRepository.findAll()).thenReturn(List.of(
                tag(101L, "插画", "style"), tag(102L, "海边", "place"), tag(103L, "红色", "color")));
        when(themeTagRepository.findAll()).thenReturn(List.of(
                TitleThemeTag.create("anime", 101L),
                TitleThemeTag.create("anime", 102L),
                TitleThemeTag.create("anime", 103L)));

        TitleLexicon lexicon = service.current();

        TitleLexicon.Resolution byCategory = lexicon.resolve(10L, null, List.of(), null, null);
        assertThat(byCategory.themeKey()).isEqualTo("anime");
        assertThat(byCategory.matchedBy()).isEqualTo(TitleLexicon.MATCH_CATEGORY);

        // 未绑定分类 + 风格标签（权重 3）→ 命中 anime
        TitleLexicon.Resolution byStyle = lexicon.resolve(99L, null, List.of(101L), null, null);
        assertThat(byStyle.themeKey()).isEqualTo("anime");
        assertThat(byStyle.matchedBy()).isEqualTo(TitleLexicon.MATCH_TAG);

        // 只有颜色标签（权重 1）同样可以命中，但权重低于风格
        TitleLexicon.Resolution byColor = lexicon.resolve(99L, null, List.of(103L), null, null);
        assertThat(byColor.matchedBy()).isEqualTo(TitleLexicon.MATCH_TAG);
    }

    @Test
    void tagTypeWeightsFromDictionaryDecideScoring() {
        when(themeRepository.findAllByOrderBySortAscThemeKeyAsc()).thenReturn(List.of(
                theme("anime", "动漫", 0, true, 0),
                theme("cute", "可爱", 0, true, 1)));
        when(termRepository.findAll()).thenReturn(List.of(
                term(1L, "anime", "prefix", "星海", true),
                term(2L, "anime", "suffix", "旅人", true),
                term(3L, "cute", "prefix", "软萌", true),
                term(4L, "cute", "suffix", "心事", true)));
        when(aliasRepository.findAll()).thenReturn(List.of());
        when(themeCategoryRepository.findAll()).thenReturn(List.of());
        when(tagRepository.findAll()).thenReturn(List.of(
                tag(101L, "动漫", "style"), tag(102L, "红色", "color")));
        when(themeTagRepository.findAll()).thenReturn(List.of(
                TitleThemeTag.create("cute", 101L),
                TitleThemeTag.create("anime", 102L)));

        // style 权重 3 > color 权重 1：两标签同时命中时「可爱」胜出（若都按 1 分则并列取 anime）
        TitleLexicon.Resolution both = service.current().resolve(99L, null, List.of(101L, 102L), null, null);
        assertThat(both.themeKey()).isEqualTo("cute");
        assertThat(both.matchedBy()).isEqualTo(TitleLexicon.MATCH_TAG);

        // 仅颜色标签时仍命中 anime
        TitleLexicon.Resolution colorOnly = service.current().resolve(99L, null, List.of(102L), null, null);
        assertThat(colorOnly.themeKey()).isEqualTo("anime");
    }

    @Test
    void replacesThemeCategoriesWithDiffAndValidatesIds() {
        when(themeRepository.findById("anime")).thenReturn(Optional.of(theme("anime", "动漫", 14, true, 0)));
        when(themeRepository.findById("ghost")).thenReturn(Optional.empty());
        when(categoryRepository.findAllById(List.of(10L, 11L)))
                .thenReturn(List.of(category(10L, "动漫", "anime", 1L), category(11L, "插画", "illustration", 1L)));
        when(categoryRepository.findAllById(List.of(999L))).thenReturn(List.of());
        when(themeCategoryRepository.findAllByThemeKeyOrderByCategoryIdAsc("anime"))
                .thenReturn(List.of(TitleThemeCategory.create("anime", 10L)));

        TitleLexiconService.ThemeView view = service.replaceThemeCategories("anime", List.of(10L, 11L, 11L));

        assertThat(view.themeKey()).isEqualTo("anime");
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<TitleThemeCategory>> captor = ArgumentCaptor.forClass(List.class);
        verify(themeCategoryRepository).saveAll(captor.capture());
        assertThat(captor.getValue()).extracting(TitleThemeCategory::getCategoryId).containsExactly(11L);
        verify(themeCategoryRepository, never()).deleteAll(any());

        assertThatThrownBy(() -> service.replaceThemeCategories("anime", List.of(999L)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("不存在的分类");
        assertThatThrownBy(() -> service.replaceThemeCategories("ghost", List.of(10L)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("命名主题不存在");
    }

    @Test
    void replacesThemeTagsWithDiffAndValidatesIds() {
        when(themeRepository.findById("anime")).thenReturn(Optional.of(theme("anime", "动漫", 14, true, 0)));
        when(tagRepository.findAllById(List.of(102L))).thenReturn(List.of(tag(102L, "兔子", "subject")));
        when(tagRepository.findAllById(List.of(999L))).thenReturn(List.of());
        when(themeTagRepository.findAllByThemeKeyOrderByTagIdAsc("anime"))
                .thenReturn(List.of(TitleThemeTag.create("anime", 101L)));

        TitleLexiconService.ThemeView view = service.replaceThemeTags("anime", List.of(102L));

        assertThat(view.themeKey()).isEqualTo("anime");
        verify(themeTagRepository).deleteAll(anyList());
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<TitleThemeTag>> captor = ArgumentCaptor.forClass(List.class);
        verify(themeTagRepository).saveAll(captor.capture());
        assertThat(captor.getValue()).extracting(TitleThemeTag::getTagId).containsExactly(102L);

        assertThatThrownBy(() -> service.replaceThemeTags("anime", List.of(999L)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("不存在的标签");
    }
}
