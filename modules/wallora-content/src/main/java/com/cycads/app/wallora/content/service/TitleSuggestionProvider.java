package com.cycads.app.wallora.content.service;

import java.util.List;

/**
 * 标题建议提供方扩展点（SPI）。
 *
 * <p>默认实现 {@code lexicon} 只读数据库命名词库；以后接入第三方命名 API 或按图片调用视觉大模型时，
 * 新增一个 Spring Bean 实现本接口并通过 {@code wallora.title-suggestion.provider} 切换即可，
 * 接口层与前端无需改动。约定：单次调用返回最多 {@code maxCandidates} 个候选，由服务层统一做
 * 「避开当前标题 + 库内去重」筛选。
 */
public interface TitleSuggestionProvider {

    /** 提供方标识（如 lexicon / remote-api / vision-ai），在配置与小范围响应中回显。 */
    String key();

    /**
     * 生成候选标题。
     *
     * @param context       分类、图片与当前标题信息
     * @param maxCandidates 最多返回的候选数量
     * @return 候选列表（可为空列表；单个候选缺 theme 时由服务层补全）
     */
    List<Candidate> suggest(TitleSuggestionContext context, int maxCandidates);

    /**
     * 候选标题：short title + 命中的分类 slug、主题与命中方式（可选）。
     *
     * @param matchedBy 命中方式：category / parent-category / tag / legacy / fallback（第三方/AI 提供方可为空）
     */
    record Candidate(String title, String categorySlug, String theme, String matchedBy) {

        public Candidate(String title, String categorySlug, String theme) {
            this(title, categorySlug, theme, null);
        }
    }
}
