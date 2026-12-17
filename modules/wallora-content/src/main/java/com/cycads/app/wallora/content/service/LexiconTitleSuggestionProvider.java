package com.cycads.app.wallora.content.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 默认提供方：从数据库命名词库（{@link TitleLexiconService}）按图片分类与标签匹配主题，再组合候选标题。
 *
 * <p>一次返回多个互不相同的候选，服务层按库内去重后取第一个可用标题。
 */
@Component
@RequiredArgsConstructor
public class LexiconTitleSuggestionProvider implements TitleSuggestionProvider {

    private static final int MAX_CANDIDATES_CAP = 10;
    private static final int ATTEMPTS_FACTOR = 4;

    private final TitleLexiconService titleLexiconService;

    @Override
    public String key() {
        return "lexicon";
    }

    @Override
    public List<Candidate> suggest(TitleSuggestionContext context, int maxCandidates) {
        int limit = Math.max(1, Math.min(maxCandidates, MAX_CANDIDATES_CAP));
        TitleLexicon lexicon = titleLexiconService.current();
        Random random = ThreadLocalRandom.current();
        Map<String, Candidate> unique = new LinkedHashMap<>();
        String exclude = context == null ? null : context.excludeTitle();
        int attempts = limit * ATTEMPTS_FACTOR;
        for (int i = 0; i < attempts && unique.size() < limit; i++) {
            TitleLexicon.Generation generation = lexicon.generate(
                    context == null ? null : context.categoryId(),
                    context == null ? null : context.parentCategoryId(),
                    context == null ? null : context.tagIds(),
                    context == null ? null : context.categorySlug(),
                    context == null ? null : context.categoryName(),
                    exclude,
                    random);
            TitleLexicon.Idea idea = generation.idea();
            Candidate candidate = new Candidate(idea.title(),
                    context == null ? null : context.categorySlug(),
                    idea.theme(),
                    generation.resolution().matchedBy());
            if (unique.putIfAbsent(idea.title(), candidate) != null) {
                continue;
            }
            exclude = idea.title();
        }
        return List.copyOf(unique.values());
    }
}
