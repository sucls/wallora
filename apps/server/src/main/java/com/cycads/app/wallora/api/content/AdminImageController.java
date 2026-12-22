package com.cycads.app.wallora.api.content;

import com.cycads.app.wallora.account.security.AuthContext;
import com.cycads.app.wallora.account.security.RequirePermission;
import com.cycads.app.wallora.common.api.ApiResponse;
import com.cycads.app.wallora.content.service.AdminImageService;
import com.cycads.app.wallora.content.service.ImageTagInfo;
import com.cycads.app.wallora.content.service.TitleSuggestionService;
import com.cycads.app.wallora.storage.StorageService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

/**
 * 管理端 · 图库：全状态图片检索、详情、单图编辑与批量操作。
 *
 * <p>响应中图片地址由 {@link StorageService} 现算（不落库）；切换存储后自动走新提供方。
 */
@RestController
@RequestMapping("/api/admin/images")
@RequiredArgsConstructor
public class AdminImageController {

    private static final long URL_TTL_SECONDS = 21_600L;

    private final AdminImageService adminImageService;
    private final TitleSuggestionService titleSuggestionService;
    private final StorageService storageService;

    // ── 请求体 ────────────────────────────────────────────────────────────────

    public record ImageUpdateRequest(
            String title,
            Long categoryId,
            Boolean clearCategory,
            String visibility,
            String statusAction,
            String reason,
            List<String> addTags,
            List<Long> removeTagIds
    ) {
        AdminImageService.AdminImageCommand toCommand() {
            return new AdminImageService.AdminImageCommand(
                    title, categoryId, clearCategory, visibility, statusAction, reason,
                    addTags, removeTagIds);
        }
    }

    public record ImageBatchRequest(
            List<Long> ids,
            String q,
            String status,
            String visibility,
            String source,
            Long categoryId,
            Long tagId,
            Boolean untagged,
            Boolean uncategorized,
            String action,
            String targetVisibility,
            Long targetCategoryId,
            Boolean clearCategory,
            List<String> tags,
            List<Long> tagIds,
            String reason
    ) {
        AdminImageService.AdminImageBatch toCommand() {
            return new AdminImageService.AdminImageBatch(
                    ids, q, status, visibility, source, categoryId, tagId, untagged, uncategorized,
                    action, targetVisibility, targetCategoryId, clearCategory, tags, tagIds, reason);
        }
    }

    // ── 响应体 ────────────────────────────────────────────────────────────────

    public record TagView(Long id, String name, String type) {
    }

    public record SuggestionView(String name, String type, String reason) {
    }

    public record TitleSuggestionView(String title, String categorySlug, String theme, String matchedBy,
                                      String provider) {
    }

    public record ImageRowView(
            Long id, String title, String author, Integer width, Integer height, Double ratio,
            String dominantColor, Long categoryId, String categoryName, String categorySlug,
            String source, String externalId, String license, String status, String visibility,
            OffsetDateTime createdAt, OffsetDateTime fetchedAt,
            List<TagView> tags, String imageUrl
    ) {
    }

    public record ImagePageView(List<ImageRowView> items, long total, int page, int size) {
    }

    public record ImageDetailView(
            Long id, String title, String author, String authorUrl,
            Long categoryId, String categoryName, String categorySlug,
            String mediaType, int width, int height, double ratio, String dominantColor,
            String license, String licenseUrl, String source, String externalId, String sourcePage,
            OffsetDateTime fetchedAt, Map<String, Object> provenance, String originalKey,
            String originalUrl, String contentType, Long fileSize, String sha256,
            Map<String, Object> imageMeta,
            String status, String visibility, Map<String, Object> rightsFlags,
            BigDecimal qualityScore, OffsetDateTime reviewedAt, Long reviewedBy, String rejectReason,
            OffsetDateTime createdAt, List<TagView> tags, List<SuggestionView> suggestions,
            String imageUrl, String downloadUrl
    ) {
    }

    // ── 接口 ──────────────────────────────────────────────────────────────────

    @GetMapping
    @RequirePermission("images:read")
    public ApiResponse<ImagePageView> page(@RequestParam(required = false) String q,
                                           @RequestParam(required = false) String status,
                                           @RequestParam(required = false) String visibility,
                                           @RequestParam(required = false) String source,
                                           @RequestParam(required = false) Long categoryId,
                                           @RequestParam(required = false) Long tagId,
                                           @RequestParam(required = false) Boolean untagged,
                                           @RequestParam(required = false) Boolean uncategorized,
                                           @RequestParam(required = false) Integer page,
                                           @RequestParam(required = false) Integer size) {
        AdminImageService.AdminImagePage result = adminImageService.page(
                new AdminImageService.AdminImageFilter(q, status, visibility, source, categoryId, tagId,
                        untagged, uncategorized, page, size));
        List<ImageRowView> items = result.items().stream()
                .map(row -> new ImageRowView(
                        row.id(), row.title(), row.author(), row.width(), row.height(), row.ratio(),
                        row.dominantColor(), row.categoryId(), row.categoryName(), row.categorySlug(),
                        row.source(), row.externalId(), row.license(), row.status(), row.visibility(),
                        row.createdAt(), row.fetchedAt(), toTagViews(row.tags()),
                        storageService.signedUrl(row.originalKey(), URL_TTL_SECONDS)))
                .toList();
        return ApiResponse.ok(new ImagePageView(items, result.total(), result.page(), result.size()));
    }

    @GetMapping("/stats")
    @RequirePermission("images:read")
    public ApiResponse<AdminImageService.AdminImageStats> stats() {
        return ApiResponse.ok(adminImageService.stats());
    }

    @GetMapping("/title-suggestion")
    @RequirePermission("images:read")
    public ApiResponse<TitleSuggestionView> titleSuggestion(
            @RequestParam(required = false) Long imageId,
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) String categorySlug,
            @RequestParam(required = false) String exclude) {
        TitleSuggestionService.Suggestion idea =
                titleSuggestionService.suggest(imageId, categoryId, categorySlug, exclude);
        return ApiResponse.ok(new TitleSuggestionView(
                idea.title(), idea.categorySlug(), idea.theme(), idea.matchedBy(), idea.provider()));
    }

    @GetMapping("/{id}")
    @RequirePermission("images:read")
    public ApiResponse<ImageDetailView> detail(@PathVariable Long id) {
        return ApiResponse.ok(toDetailView(adminImageService.detail(id)));
    }

    @PatchMapping("/{id}")
    @RequirePermission("images:write")
    public ApiResponse<ImageDetailView> update(@PathVariable Long id,
                                               @RequestBody ImageUpdateRequest request) {
        Long actorId = AuthContext.requireUserId();
        return ApiResponse.ok(toDetailView(adminImageService.update(id, actorId, request.toCommand())));
    }

    @DeleteMapping("/{id}")
    @RequirePermission("images:write")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        Long actorId = AuthContext.requireUserId();
        adminImageService.delete(id, actorId);
        return ApiResponse.ok(null);
    }

    @PostMapping("/batch")
    @RequirePermission("images:batch")
    public ApiResponse<AdminImageService.BatchOutcome> batch(@RequestBody ImageBatchRequest request) {
        Long actorId = AuthContext.requireUserId();
        return ApiResponse.ok(adminImageService.batch(actorId, request.toCommand()));
    }

    private ImageDetailView toDetailView(AdminImageService.AdminImageDetail d) {
        return new ImageDetailView(
                d.id(), d.title(), d.author(), d.authorUrl(),
                d.categoryId(), d.categoryName(), d.categorySlug(), d.mediaType(),
                d.width(), d.height(), d.ratio(), d.dominantColor(),
                d.license(), d.licenseUrl(), d.source(), d.externalId(), d.sourcePage(),
                d.fetchedAt(), d.provenance(), d.originalKey(),
                d.originalUrl(), d.contentType(), d.fileSize(), d.sha256(), d.imageMeta(),
                d.status(), d.visibility(),
                d.rightsFlags(), d.qualityScore(), d.reviewedAt(), d.reviewedBy(), d.rejectReason(),
                d.createdAt(), toTagViews(d.tags()),
                d.suggestions().stream()
                        .map(s -> new SuggestionView(s.name(), s.type(), s.reason()))
                        .toList(),
                storageService.signedUrl(d.originalKey(), URL_TTL_SECONDS),
                storageService.downloadUrl(d.originalKey(), URL_TTL_SECONDS));
    }

    private static List<TagView> toTagViews(List<ImageTagInfo> tags) {
        return tags.stream().map(t -> new TagView(t.id(), t.name(), t.type())).toList();
    }
}
