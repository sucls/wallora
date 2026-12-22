package com.cycads.app.wallora.content.service;

import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.content.domain.Category;
import com.cycads.app.wallora.content.domain.Image;
import com.cycads.app.wallora.content.domain.ImageDraft;
import com.cycads.app.wallora.content.domain.ImageVisibility;
import com.cycads.app.wallora.content.query.CategoryRepository;
import com.cycads.app.wallora.content.query.ImageRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TitleSuggestionServiceTest {

    private ImageRepository imageRepository;
    private CategoryRepository categoryRepository;
    private TagService tagService;
    private TitleLexiconService titleLexiconService;
    private TitleSuggestionService service;

    @BeforeEach
    void setUp() {
        imageRepository = mock(ImageRepository.class);
        categoryRepository = mock(CategoryRepository.class);
        tagService = mock(TagService.class);
        titleLexiconService = mock(TitleLexiconService.class);
        TitleLexicon lexicon = new TitleLexicon(
                List.of(
                        new TitleLexicon.Theme("anime", "动漫", 0, true,
                                List.of("星海", "绯色"), List.of("旅人", "黄昏"), List.of("风起时")),
                        new TitleLexicon.Theme("featured", "精选", 0, true,
                                List.of("流光"), List.of("漫步"), List.of("霜降"))),
                Map.of("comic", "anime"),
                "featured",
                Map.of(8L, List.of("anime")),
                Map.of("anime", Map.of(101L, 3)));
        when(titleLexiconService.current()).thenReturn(lexicon);
        service = new TitleSuggestionService(
                imageRepository, categoryRepository, tagService,
                List.of(new LexiconTitleSuggestionProvider(titleLexiconService)),
                "lexicon");
    }

    private static Category category(long id, String name, String slug) {
        Category category = Category.create(name, slug, 1, 1L, slug);
        ReflectionTestUtils.setField(category, "id", id);
        return category;
    }

    private static Image image(long id, String title, Long categoryId) {
        Image img = Image.create(new ImageDraft(title, "Maker", null, categoryId, "image",
                1500, 2500, "#1E40AF", "CC0", null, Map.of("canRedistribute", true, "canCommercial", true),
                "local-ai", "ext-" + id, null, OffsetDateTime.now(), null,
                "images/local-ai/" + id + "/original.jpg", ImageVisibility.PUBLIC, null, null, null, null, null));
        ReflectionTestUtils.setField(img, "id", id);
        return img;
    }

    @Test
    void suggestsTitleFromCategoryThemeSkippingExcludedAndExistingTitles() {
        when(categoryRepository.findById(8L)).thenReturn(Optional.of(category(8L, "动漫", "anime")));
        when(imageRepository.existsByTitle(anyString())).thenReturn(true, false);

        TitleSuggestionService.Suggestion suggestion = service.suggest(null, 8L, null, "旧标题");

        assertThat(suggestion.categorySlug()).isEqualTo("anime");
        assertThat(suggestion.theme()).isEqualTo("anime");
        assertThat(suggestion.matchedBy()).isEqualTo(TitleLexicon.MATCH_CATEGORY);
        assertThat(suggestion.provider()).isEqualTo("lexicon");
        assertThat(suggestion.title()).isNotBlank().isNotEqualTo("旧标题");
    }

    @Test
    void fallsBackToSlugWhenCategoryMissing() {
        when(categoryRepository.findById(404L)).thenReturn(Optional.empty());

        TitleSuggestionService.Suggestion suggestion = service.suggest(null, 404L, "cute", null);

        assertThat(suggestion.categorySlug()).isEqualTo("cute");
        // 未知名 slug 在词库中回落到默认主题
        assertThat(suggestion.theme()).isEqualTo("featured");
        assertThat(suggestion.title()).isNotBlank();
    }

    @Test
    void passesImageKeyAndCategoryToProviderWhenImageIdPresent() {
        Image img = image(5L, "旧标题", 8L);
        when(imageRepository.findById(5L)).thenReturn(Optional.of(img));
        when(categoryRepository.findById(8L)).thenReturn(Optional.of(category(8L, "动漫", "anime")));
        when(imageRepository.existsByTitle(anyString())).thenReturn(false);
        AtomicReference<TitleSuggestionContext> captured = new AtomicReference<>();
        TitleSuggestionProvider custom = new TitleSuggestionProvider() {
            @Override
            public String key() {
                return "vision-ai";
            }

            @Override
            public List<Candidate> suggest(TitleSuggestionContext context, int maxCandidates) {
                captured.set(context);
                return List.of(new Candidate("月光下的少女", "anime", "anime"));
            }
        };
        TitleSuggestionService customService = new TitleSuggestionService(
                imageRepository, categoryRepository, tagService, List.of(custom), "vision-ai");

        TitleSuggestionService.Suggestion suggestion = customService.suggest(5L, null, null, null);

        assertThat(suggestion.provider()).isEqualTo("vision-ai");
        assertThat(suggestion.title()).isEqualTo("月光下的少女");
        assertThat(captured.get().imageId()).isEqualTo(5L);
        assertThat(captured.get().imageKey()).isEqualTo("images/local-ai/5/original.jpg");
        assertThat(captured.get().categoryId()).isEqualTo(8L);
        assertThat(captured.get().categorySlug()).isEqualTo("anime");
        assertThat(captured.get().categoryName()).isEqualTo("动漫");
        assertThat(captured.get().excludeTitle()).isEqualTo("旧标题");
    }

    @Test
    void rejectsMissingImageAndFallsBackToLexiconWhenProviderNotRegistered() {
        when(imageRepository.findById(99L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.suggest(99L, null, null, null))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("图片不存在");

        TitleSuggestionService fallback = new TitleSuggestionService(
                imageRepository, categoryRepository, tagService,
                List.of(new LexiconTitleSuggestionProvider(titleLexiconService)), "unknown-provider");
        when(imageRepository.existsByTitle(anyString())).thenReturn(false);
        assertThat(fallback.suggest(null, null, "anime", null).provider()).isEqualTo("lexicon");
        assertThat(fallback.providerInfo().active()).isEqualTo("lexicon");
        assertThat(fallback.providerInfo().available()).containsExactly("lexicon");
    }

    @Test
    void failsWithClearMessageWhenAllCandidatesAreDuplicated() {
        when(imageRepository.existsByTitle(anyString())).thenReturn(true);
        assertThatThrownBy(() -> service.suggest(null, null, "anime", null))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("未能生成可用标题");
    }

    @Test
    void passesImageTagsAndParentCategoryToContextAndMatchesThemeByTag() {
        Image img = image(6L, "旧标题", 9L);
        when(imageRepository.findById(6L)).thenReturn(Optional.of(img));
        when(categoryRepository.findById(9L)).thenReturn(Optional.of(category(9L, "其他", "other")));
        when(tagService.tagsOfImage(6L)).thenReturn(List.of(new ImageTagInfo(101L, "插画", "style")));
        when(imageRepository.existsByTitle(anyString())).thenReturn(false);
        AtomicReference<TitleSuggestionContext> captured = new AtomicReference<>();
        TitleSuggestionProvider custom = new TitleSuggestionProvider() {
            @Override
            public String key() {
                return "vision-ai";
            }

            @Override
            public List<Candidate> suggest(TitleSuggestionContext context, int maxCandidates) {
                captured.set(context);
                return List.of(new Candidate("月光下的少女", "other", "anime"));
            }
        };
        TitleSuggestionService customService = new TitleSuggestionService(
                imageRepository, categoryRepository, tagService, List.of(custom), "vision-ai");
        assertThat(customService.suggest(6L, null, null, null).title()).isEqualTo("月光下的少女");
        assertThat(captured.get().tagIds()).containsExactly(101L);

        TitleSuggestionService.Suggestion suggestion = service.suggest(6L, null, null, null);
        assertThat(suggestion.theme()).isEqualTo("anime");
        assertThat(suggestion.matchedBy()).isEqualTo(TitleLexicon.MATCH_TAG);
    }
}
