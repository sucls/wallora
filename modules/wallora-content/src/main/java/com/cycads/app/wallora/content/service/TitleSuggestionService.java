package com.cycads.app.wallora.content.service;

import com.cycads.app.wallora.content.error.ContentException;
import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.common.error.ErrorCode;
import com.cycads.app.wallora.content.domain.Category;
import com.cycads.app.wallora.content.domain.Image;
import com.cycads.app.wallora.content.query.CategoryRepository;
import com.cycads.app.wallora.content.query.ImageRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 标题建议服务：编排可插拔的 {@link TitleSuggestionProvider}，统一解析分类/图片上下文并做库内去重。
 *
 * <p>当前默认走 {@code lexicon}（数据库命名词库）；以后接入第三方命名 API 或按图 AI 取名时，
 * 新增提供方实现并在配置 {@code wallora.title-suggestion.provider} 切换即可，
 * 接口与前端无需变化。只返回建议、不落库，确认后由管理端另行保存。
 */
@Slf4j
@Service
public class TitleSuggestionService {

    private static final int MAX_ATTEMPTS = 12;
    private static final int CANDIDATES_PER_CALL = 5;
    private static final String DEFAULT_PROVIDER = "lexicon";

    private final ImageRepository imageRepository;
    private final CategoryRepository categoryRepository;
    private final TagService tagService;
    private final Map<String, TitleSuggestionProvider> providers;
    private final String configuredProviderKey;

    /** 建议结果：标题、命中的分类 slug、主题词库、主题命中方式与提供方标识。 */
    public record Suggestion(String title, String categorySlug, String theme, String matchedBy, String provider) {
    }

    /** 提供方信息：当前生效的提供方与已注册的提供方列表。 */
    public record ProviderInfo(String active, List<String> available) {
    }

    public TitleSuggestionService(
            ImageRepository imageRepository,
            CategoryRepository categoryRepository,
            TagService tagService,
            List<TitleSuggestionProvider> providers,
            @Value("${wallora.title-suggestion.provider:lexicon}") String configuredProviderKey) {
        this.imageRepository = imageRepository;
        this.categoryRepository = categoryRepository;
        this.tagService = tagService;
        Map<String, TitleSuggestionProvider> registered = new LinkedHashMap<>();
        if (providers != null) {
            for (TitleSuggestionProvider provider : providers) {
                registered.put(provider.key(), provider);
            }
        }
        this.providers = registered;
        this.configuredProviderKey = configuredProviderKey == null || configuredProviderKey.isBlank()
                ? DEFAULT_PROVIDER : configuredProviderKey.trim();
    }

    @Transactional(readOnly = true)
    public Suggestion suggest(Long imageId, Long categoryId, String categorySlug, String exclude) {
        if (log.isTraceEnabled()) {
            log.trace("生成标题建议: imageId={} categoryId={} categorySlug={} hasExclude={}",
                    imageId, categoryId, categorySlug, exclude != null && !exclude.isBlank());
        }
        Image image = null;
        if (imageId != null) {
            image = imageRepository.findById(imageId)
                    .orElseThrow(() -> ContentException.notFound("图片不存在: " + imageId));
        }
        Long effectiveCategoryId = categoryId != null ? categoryId : (image != null ? image.getCategoryId() : null);
        Category category = effectiveCategoryId == null
                ? null : categoryRepository.findById(effectiveCategoryId).orElse(null);
        Long parentCategoryId = category != null ? category.getParentId() : null;
        String slug = category != null ? category.getSlug() : blankToNull(categorySlug);
        String name = category != null ? category.getName() : null;
        List<Long> tagIds = image == null ? List.of() : tagService.tagsOfImage(image.getId()).stream()
                .map(ImageTagInfo::id)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        String current = blankToNull(exclude);
        if (current == null && image != null) {
            current = blankToNull(image.getTitle());
        }
        TitleSuggestionContext context = new TitleSuggestionContext(
                imageId,
                image != null ? image.getOriginalKey() : null,
                effectiveCategoryId,
                parentCategoryId,
                slug,
                name,
                tagIds,
                current);
        TitleSuggestionProvider provider = activeProvider();
        String skip = current == null ? "" : current;
        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            List<TitleSuggestionProvider.Candidate> candidates = provider.suggest(context, CANDIDATES_PER_CALL);
            if (candidates == null) {
                continue;
            }
            for (TitleSuggestionProvider.Candidate candidate : candidates) {
                if (candidate == null || candidate.title() == null || candidate.title().isBlank()) {
                    continue;
                }
                String title = candidate.title().trim();
                if (title.equalsIgnoreCase(skip) || imageRepository.existsByTitle(title)) {
                    continue;
                }
                String resolvedSlug = candidate.categorySlug() != null ? candidate.categorySlug() : slug;
                String resolvedTheme = candidate.theme();
                if (resolvedTheme == null || resolvedTheme.isBlank()) {
                    resolvedTheme = resolvedSlug;
                }
                log.trace("标题建议命中: imageId={} provider={} theme={} matchedBy={} attempt={}",
                        imageId, provider.key(), resolvedTheme, candidate.matchedBy(), attempt + 1);
                return new Suggestion(title, resolvedSlug, resolvedTheme, candidate.matchedBy(), provider.key());
            }
        }
        log.warn("标题生成失败: imageId={} categoryId={} categorySlug={} provider={} 已达重试上限",
                imageId, categoryId, categorySlug, provider.key());
        throw ContentException.badRequest("未能生成可用标题（候选与库中标题重复或词库不足），请稍后重试或调整命名词库");
    }

    /** 当前生效的提供方与可选项（管理端命名词库页展示用）。 */
    public ProviderInfo providerInfo() {
        List<String> available = new ArrayList<>(providers.keySet());
        java.util.Collections.sort(available);
        return new ProviderInfo(activeProvider().key(), available);
    }

    private TitleSuggestionProvider activeProvider() {
        TitleSuggestionProvider provider = providers.get(configuredProviderKey);
        if (provider != null) {
            return provider;
        }
        provider = providers.get(DEFAULT_PROVIDER);
        if (provider != null) {
            return provider;
        }
        if (providers.size() == 1) {
            TitleSuggestionProvider fallback = providers.values().iterator().next();
            log.warn("未找到配置的标题提供方，回退到唯一可用提供方: configured={} fallback={}",
                    configuredProviderKey, fallback.key());
            return fallback;
        }
        log.error("未找到可用的标题建议提供方: configured={} 已注册={}", configuredProviderKey, providers.keySet());
        throw ContentException.internal("未找到可用的标题建议提供方: " + configuredProviderKey);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
