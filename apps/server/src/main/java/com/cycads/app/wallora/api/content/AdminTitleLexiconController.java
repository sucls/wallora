package com.cycads.app.wallora.api.content;

import com.cycads.app.wallora.account.security.RequirePermission;
import com.cycads.app.wallora.common.api.ApiResponse;
import com.cycads.app.wallora.content.service.TitleLexiconService;
import com.cycads.app.wallora.content.service.TitleSuggestionService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 管理端 · 命名词库：维护标题随机命名的主题、词条、别名、匹配规则（关联分类与标签，可绑定到一级类目或二级分类），并支持即时预览取名。
 *
 * <p>词库存储于数据库（title_themes / title_terms / title_theme_aliases），
 * 改动后立即对「随机命名」生效；后续接入第三方 API 或按图 AI 取名时，当前词库继续作为默认/兜底。
 */
@RestController
@RequestMapping("/api/admin/title-lexicon")
@RequiredArgsConstructor
@RequirePermission("title-lexicon:manage")
public class AdminTitleLexiconController {

    private final TitleLexiconService titleLexiconService;
    private final TitleSuggestionService titleSuggestionService;

    // ── 请求体 ────────────────────────────────────────────────────────────────

    public record ThemeCreateRequest(String themeKey, String name, Integer standalonePercent,
                                     Boolean enabled, Integer sort) {
    }

    public record ThemeUpdateRequest(String name, Integer standalonePercent, Boolean enabled) {
    }

    public record TermCreateRequest(String themeKey, String kind, String term) {
    }

    public record TermUpdateRequest(String term, Boolean enabled) {
    }

    public record AliasCreateRequest(String themeKey, String alias) {
    }

    public record ThemeCategoryBindingRequest(List<Long> categoryIds) {
    }

    public record ThemeTagBindingRequest(List<Long> tagIds) {
    }

    // ── 主题 ──────────────────────────────────────────────────────────────────

    @GetMapping("/themes")
    public ApiResponse<List<TitleLexiconService.ThemeView>> themes() {
        return ApiResponse.ok(titleLexiconService.listThemes());
    }

    @PostMapping("/themes")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<TitleLexiconService.ThemeView> createTheme(@RequestBody ThemeCreateRequest request) {
        return ApiResponse.ok(titleLexiconService.createTheme(
                request.themeKey(), request.name(), request.standalonePercent(),
                request.enabled(), request.sort()));
    }

    @PutMapping("/themes/{themeKey}")
    public ApiResponse<TitleLexiconService.ThemeView> updateTheme(@PathVariable String themeKey,
                                                                  @RequestBody ThemeUpdateRequest request) {
        return ApiResponse.ok(titleLexiconService.updateTheme(
                themeKey, request.name(), request.standalonePercent(), request.enabled()));
    }

    // ── 匹配规则：主题关联分类 / 标签 ──────────────────────────────────────────

    @PutMapping("/themes/{themeKey}/categories")
    public ApiResponse<TitleLexiconService.ThemeView> replaceThemeCategories(
            @PathVariable String themeKey, @RequestBody ThemeCategoryBindingRequest request) {
        return ApiResponse.ok(titleLexiconService.replaceThemeCategories(
                themeKey, request == null ? null : request.categoryIds()));
    }

    @PutMapping("/themes/{themeKey}/tags")
    public ApiResponse<TitleLexiconService.ThemeView> replaceThemeTags(
            @PathVariable String themeKey, @RequestBody ThemeTagBindingRequest request) {
        return ApiResponse.ok(titleLexiconService.replaceThemeTags(
                themeKey, request == null ? null : request.tagIds()));
    }

    // ── 词条 ──────────────────────────────────────────────────────────────────

    @GetMapping("/terms")
    public ApiResponse<List<TitleLexiconService.TermView>> terms(
            @RequestParam(required = false) String themeKey,
            @RequestParam(required = false) String kind,
            @RequestParam(required = false) String q) {
        return ApiResponse.ok(titleLexiconService.listTerms(themeKey, kind, q));
    }

    @PostMapping("/terms")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<TitleLexiconService.TermView> createTerm(@RequestBody TermCreateRequest request) {
        return ApiResponse.ok(titleLexiconService.createTerm(
                request.themeKey(), request.kind(), request.term()));
    }

    @PutMapping("/terms/{id}")
    public ApiResponse<TitleLexiconService.TermView> updateTerm(@PathVariable Long id,
                                                                @RequestBody TermUpdateRequest request) {
        return ApiResponse.ok(titleLexiconService.updateTerm(id, request.term(), request.enabled()));
    }

    @DeleteMapping("/terms/{id}")
    public ApiResponse<Void> deleteTerm(@PathVariable Long id) {
        titleLexiconService.deleteTerm(id);
        return ApiResponse.ok(null);
    }

    // ── 别名 ──────────────────────────────────────────────────────────────────

    @PostMapping("/aliases")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<TitleLexiconService.AliasView> createAlias(@RequestBody AliasCreateRequest request) {
        return ApiResponse.ok(titleLexiconService.createAlias(request.themeKey(), request.alias()));
    }

    @DeleteMapping("/aliases/{id}")
    public ApiResponse<Void> deleteAlias(@PathVariable Long id) {
        titleLexiconService.deleteAlias(id);
        return ApiResponse.ok(null);
    }

    // ── 预览与提供方 ──────────────────────────────────────────────────────────

    @GetMapping("/preview")
    public ApiResponse<List<TitleLexiconService.PreviewTitle>> preview(
            @RequestParam(required = false) String themeKey,
            @RequestParam(required = false) Integer count) {
        return ApiResponse.ok(titleLexiconService.preview(themeKey, count));
    }

    @GetMapping("/providers")
    public ApiResponse<TitleSuggestionService.ProviderInfo> providers() {
        return ApiResponse.ok(titleSuggestionService.providerInfo());
    }
}
