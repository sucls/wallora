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
}
