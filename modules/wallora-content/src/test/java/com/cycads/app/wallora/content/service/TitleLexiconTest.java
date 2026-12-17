package com.cycads.app.wallora.content.service;

import com.cycads.app.wallora.common.error.BusinessException;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TitleLexiconTest {

    private static TitleLexicon lexicon() {
        return new TitleLexicon(
                List.of(
                        new TitleLexicon.Theme("anime", "动漫", 14, true,
                                List.of("星海", "绯色", "青空", "焰火", "樱落", "月下"),
                                List.of("旅人", "黄昏", "信使", "花影", "回声", "少女"),
                                List.of("风起时", "樱吹雪", "星之海")),
                        new TitleLexicon.Theme("cute", "可爱", 10, true,
                                List.of("软糖", "奶油", "橘味", "毛绒"),
                                List.of("云朵", "小兔", "汽水", "布丁"),
                                List.of("摸摸头", "晚安")),
                        new TitleLexicon.Theme("3d", "3D", 14, false,
                                List.of("琉璃"), List.of("之瞳"), List.of()),
                        new TitleLexicon.Theme("featured", "精选", 20, true,
                                List.of("流光", "山野", "星河"),
                                List.of("漫步", "倒影", "庭院"),
                                List.of("霜降", "雾凇"))),
                Map.of("comic", "anime", "kawaii", "cute", "可爱", "cute", "古风", "anime", "3d", "3d"),
                "featured");
    }

    @Test
    void generatesShortChineseTitlesFromResolvedTheme() {
        TitleLexicon lexicon = lexicon();
        Random random = new Random(42L);
        Set<String> titles = new HashSet<>();
        for (int i = 0; i < 120; i++) {
            TitleLexicon.Idea idea = lexicon.generate("anime", "动漫", null, random);
            assertThat(idea.title()).matches("[\\u4e00-\\u9fa5]{2,6}");
            assertThat(idea.theme()).isEqualTo("anime");
            titles.add(idea.title());
        }
        assertThat(titles).hasSizeGreaterThan(10);
    }

    @Test
    void neverRepeatsExcludedTitle() {
        TitleLexicon lexicon = lexicon();
        for (int i = 0; i < 100; i++) {
            TitleLexicon.Idea idea = lexicon.generate("featured", null, "霜降", new Random(i));
            assertThat(idea.title()).isNotEqualTo("霜降");
            assertThat(idea.theme()).isEqualTo("featured");
        }
    }

    @Test
    void resolvesThemeByExactKeyAliasAndChineseName() {
        TitleLexicon lexicon = lexicon();
        assertThat(lexicon.resolveThemeKey("anime", null)).isEqualTo("anime");
        assertThat(lexicon.resolveThemeKey("comic-wallpapers", null)).isEqualTo("anime");
        assertThat(lexicon.resolveThemeKey("kawaii", null)).isEqualTo("cute");
        assertThat(lexicon.resolveThemeKey(null, "可爱萌宠")).isEqualTo("cute");
        assertThat(lexicon.resolveThemeKey("misc", "古风国风")).isEqualTo("anime");
        // 3d 主题已停用：别名不再命中，回落到默认主题
        assertThat(lexicon.resolveThemeKey("3d-render", null)).isEqualTo("featured");
        assertThat(lexicon.resolveThemeKey(null, null)).isEqualTo("featured");
    }

    @Test
    void previewByThemeKeyWorksEvenWhenThemeDisabledButRejectsUnknownOrEmptyTheme() {
        TitleLexicon lexicon = lexicon();
        TitleLexicon.Idea idea = lexicon.generateForTheme("3d", null, new Random(1L));
        assertThat(idea.title()).isEqualTo("琉璃之瞳");
        assertThat(idea.theme()).isEqualTo("3d");

        assertThatThrownBy(() -> lexicon.generateForTheme("nope", null, new Random(1L)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("不存在");

        TitleLexicon empty = new TitleLexicon(
                List.of(new TitleLexicon.Theme("empty", "空", 14, true, List.of(), List.of(), List.of())),
                Map.of(), "empty");
        assertThatThrownBy(() -> empty.generateForTheme("empty", null, new Random(1L)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("没有启用中的词条");
    }

    @Test
    void throwsWhenNoThemeIsEnabledOrUsable() {
        TitleLexicon empty = new TitleLexicon(
                List.of(new TitleLexicon.Theme("featured", "精选", 14, true, List.of(), List.of(), List.of())),
                Map.of(), "featured");
        assertThatThrownBy(() -> empty.generate("anime", null, null))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("命名词库暂无可用主题");
    }

    private static TitleLexicon lexiconWithRules() {
        return new TitleLexicon(
                List.of(
                        new TitleLexicon.Theme("anime", "动漫", 0, true, List.of("星海"), List.of("旅人"), List.of()),
                        new TitleLexicon.Theme("cute", "可爱", 0, true, List.of("奶油"), List.of("小兔"), List.of()),
                        new TitleLexicon.Theme("3d", "3D", 0, false, List.of("琉璃"), List.of("之瞳"), List.of()),
                        new TitleLexicon.Theme("featured", "精选", 0, true, List.of("流光"), List.of("漫步"), List.of())),
                Map.of("comic", "anime"),
                "featured",
                Map.of(10L, List.of("anime", "cute"), 11L, List.of("cute"), 12L, List.of("3d")),
                Map.of(
                        "anime", Map.of(1L, 3),
                        "cute", Map.of(2L, 3, 3L, 1),
                        "featured", Map.of(4L, 3)));
    }

    @Test
    void resolvesCategoryBindingThenParentThenTagThenLegacyThenFallback() {
        TitleLexicon lexicon = lexiconWithRules();

        // 直属分类绑定多个主题：按标签命中分挑选，命中方式仍记为分类绑定
        TitleLexicon.Resolution pickedByTag = lexicon.resolve(10L, null, List.of(2L), null, null);
        assertThat(pickedByTag.themeKey()).isEqualTo("cute");
        assertThat(pickedByTag.matchedBy()).isEqualTo(TitleLexicon.MATCH_CATEGORY);

        // 多个绑定主题且无标签命中：取排序靠前的可用主题
        TitleLexicon.Resolution firstBound = lexicon.resolve(10L, null, List.of(), null, null);
        assertThat(firstBound.themeKey()).isEqualTo("anime");
        assertThat(firstBound.matchedBy()).isEqualTo(TitleLexicon.MATCH_CATEGORY);

        // 直属分类绑定优先于父类目与标签
        TitleLexicon.Resolution direct = lexicon.resolve(11L, 10L, List.of(1L), null, null);
        assertThat(direct.themeKey()).isEqualTo("cute");
        assertThat(direct.matchedBy()).isEqualTo(TitleLexicon.MATCH_CATEGORY);

        // 直属分类未绑定：回退到父级类目绑定
        TitleLexicon.Resolution parent = lexicon.resolve(20L, 11L, List.of(1L), null, null);
        assertThat(parent.themeKey()).isEqualTo("cute");
        assertThat(parent.matchedBy()).isEqualTo(TitleLexicon.MATCH_PARENT_CATEGORY);

        // 分类均未绑定：按图片标签加权计分
        TitleLexicon.Resolution byTag = lexicon.resolve(20L, 21L, List.of(1L), "misc", null);
        assertThat(byTag.themeKey()).isEqualTo("anime");
        assertThat(byTag.matchedBy()).isEqualTo(TitleLexicon.MATCH_TAG);

        // 标签命中分并列：取主题排序靠前者
        TitleLexicon.Resolution tie = lexicon.resolve(20L, 21L, List.of(1L, 2L), "misc", null);
        assertThat(tie.themeKey()).isEqualTo("anime");
        assertThat(tie.matchedBy()).isEqualTo(TitleLexicon.MATCH_TAG);

        // 绑定了已停用主题会被跳过，继续走后续规则
        TitleLexicon.Resolution disabledBinding = lexicon.resolve(12L, null, List.of(), "anime", null);
        assertThat(disabledBinding.themeKey()).isEqualTo("anime");
        assertThat(disabledBinding.matchedBy()).isEqualTo(TitleLexicon.MATCH_LEGACY);

        // 历史别名规则
        TitleLexicon.Resolution legacy = lexicon.resolve(null, null, List.of(), "comic-wallpapers", null);
        assertThat(legacy.themeKey()).isEqualTo("anime");
        assertThat(legacy.matchedBy()).isEqualTo(TitleLexicon.MATCH_LEGACY);

        // 全部未命中：默认主题
        TitleLexicon.Resolution fallback = lexicon.resolve(null, null, List.of(), "misc", "未知分类");
        assertThat(fallback.themeKey()).isEqualTo("featured");
        assertThat(fallback.matchedBy()).isEqualTo(TitleLexicon.MATCH_FALLBACK);
    }

    @Test
    void generatesWithResolutionForTagMatchedTheme() {
        TitleLexicon lexicon = lexiconWithRules();
        TitleLexicon.Generation generation = lexicon.generate(
                20L, null, List.of(1L), "misc", null, null, new Random(3L));
        assertThat(generation.idea().theme()).isEqualTo("anime");
        assertThat(generation.resolution().themeKey()).isEqualTo("anime");
        assertThat(generation.resolution().matchedBy()).isEqualTo(TitleLexicon.MATCH_TAG);
        assertThat(generation.idea().title()).isEqualTo("星海旅人");
    }
}
