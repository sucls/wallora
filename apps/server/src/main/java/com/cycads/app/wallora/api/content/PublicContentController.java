package com.cycads.app.wallora.api.content;

import com.cycads.app.wallora.account.security.AuthContext;
import com.cycads.app.wallora.common.api.ApiResponse;
import com.cycads.app.wallora.content.service.CategoryService;
import com.cycads.app.wallora.content.service.FavoritePage;
import com.cycads.app.wallora.content.service.FavoriteService;
import com.cycads.app.wallora.content.service.ImageDetail;
import com.cycads.app.wallora.content.service.ImagePage;
import com.cycads.app.wallora.content.service.ImageQueryService;
import com.cycads.app.wallora.content.service.ImageSummary;
import com.cycads.app.wallora.content.service.ImageTagInfo;
import com.cycads.app.wallora.content.service.TagService;
import com.cycads.app.wallora.storage.StorageService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 公开内容接口（C 端，无需登录）：上架图片列表 / 详情、分类、收藏。
 *
 * <p>浏览、查看大图、下载原图全部匿名可用；只有收藏相关接口要求登录账号（游客令牌不满足）。
 * 所有图片地址均由 {@link StorageService#signedUrl(String, long)} 现算，数据库与响应里都不落盘 URL。
 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class PublicContentController {

    /** 公开内容图片链接有效期 6 小时；过期后重新请求列表/详情即可获得新链接。 */
    private static final long IMAGE_URL_TTL_SECONDS = 21_600L;

    private final ImageQueryService imageQueryService;
    private final CategoryService categoryService;
    private final TagService tagService;
    private final FavoriteService favoriteService;
    private final StorageService storageService;
    private final ImageAssetUrls imageAssetUrls;

    public record ImageCardView(
            Long id,
            String title,
            String author,
            Integer width,
            Integer height,
            Double ratio,
            String dominantColor,
            Long categoryId,
            /** 原图地址（兼容旧客户端；新客户端列表使用 thumbUrl）。 */
            String imageUrl,
            /** 缩略图（最长边 960）；未生成时为 null，客户端回退 imageUrl。 */
            String thumbUrl,
            /** 模糊占位（极小 JPEG 的 data URL）；未生成时为 null。 */
            String blurDataUrl
    ) {
    }

    public record ImagePageView(List<ImageCardView> items, String nextCursor, boolean hasMore) {
    }

    public record ImageDetailView(
            Long id,
            String title,
            String author,
            String authorUrl,
            Long categoryId,
            String categoryName,
            String categorySlug,
            int width,
            int height,
            double ratio,
            String dominantColor,
            String license,
            String licenseUrl,
            String source,
            String sourcePage,
            boolean attributionRequired,
            /** 原图地址（下载 / 放大查看 / 兼容旧客户端）。 */
            String imageUrl,
            String downloadUrl,
            /** 缩略图（最长边 960，详情占位 / 回退）；未生成时为 null。 */
            String thumbUrl,
            /** 模糊占位（极小 JPEG 的 data URL）；未生成时为 null。 */
            String blurDataUrl,
            List<ImageTagView> tags
    ) {
    }

    public record ImageTagView(Long id, String name, String type) {
    }

    public record CategoryView(
            Long id,
            String name,
            String slug,
            long imageCount,
            Long parentId,
            List<CategoryView> children
    ) {
    }

    public record TagView(Long id, String name, String type, long imageCount) {
    }

    public record FavoriteState(Long imageId, boolean favorited) {
    }

    public record FavoritePageView(List<ImageCardView> items, String nextCursor, boolean hasMore) {
    }

    public record FavoriteIds(List<Long> ids) {
    }

    @GetMapping("/images")
    public ApiResponse<ImagePageView> images(@RequestParam(required = false) String category,
                                             @RequestParam(required = false) String q,
                                             @RequestParam(required = false) String tag,
                                             @RequestParam(required = false) String cursor,
                                             @RequestParam(defaultValue = "24") int size) {
        ImagePage page = imageQueryService.page(category, q, tag, cursor, size);
        Map<Long, ImageAssetUrls.Assets> assets = imageAssetUrls.forImages(
                page.items().stream().map(ImageSummary::id).toList());
        return ApiResponse.ok(new ImagePageView(
                page.items().stream()
                        .map(card -> toCardView(card, assets.get(card.id())))
                        .toList(),
                page.nextCursor(),
                page.hasMore()));
    }

    @GetMapping("/images/{id}")
    public ApiResponse<ImageDetailView> imageDetail(@PathVariable Long id) {
        ImageDetail d = imageQueryService.detail(id);
        String imageUrl = storageService.signedUrl(d.originalKey(), IMAGE_URL_TTL_SECONDS);
        String downloadUrl = storageService.downloadUrl(d.originalKey(), IMAGE_URL_TTL_SECONDS);
        ImageAssetUrls.Assets assets = imageAssetUrls.forImage(d.id());
        List<ImageTagView> tags = d.tags().stream()
                .map(this::toImageTagView)
                .toList();
        return ApiResponse.ok(new ImageDetailView(
                d.id(), d.title(), d.author(), d.authorUrl(),
                d.categoryId(), d.categoryName(), d.categorySlug(),
                d.width(), d.height(), d.ratio(), d.dominantColor(),
                d.license(), d.licenseUrl(), d.source(), d.sourcePage(),
                d.attributionRequired(), imageUrl, downloadUrl,
                assets.thumbUrl(), assets.blurDataUrl(), tags));
    }

    @GetMapping("/categories")
    public ApiResponse<List<CategoryView>> categories() {
        List<CategoryView> views = categoryService.tree().stream()
                .map(this::toCategoryView)
                .toList();
        return ApiResponse.ok(views);
    }

    @GetMapping("/tags")
    public ApiResponse<List<TagView>> tags() {
        List<TagView> views = tagService.listWithCounts().stream()
                .map(t -> new TagView(t.id(), t.name(), t.type(), t.imageCount()))
                .toList();
        return ApiResponse.ok(views);
    }

    @GetMapping("/favorites/ids")
    public ApiResponse<FavoriteIds> favoriteIds() {
        Long userId = AuthContext.requireUserId();
        return ApiResponse.ok(new FavoriteIds(favoriteService.ids(userId)));
    }

    @GetMapping("/favorites")
    public ApiResponse<FavoritePageView> favorites(@RequestParam(required = false) String cursor,
                                                   @RequestParam(defaultValue = "24") int size) {
        Long userId = AuthContext.requireUserId();
        FavoritePage page = favoriteService.page(userId, cursor, size);
        Map<Long, ImageAssetUrls.Assets> assets = imageAssetUrls.forImages(
                page.items().stream().map(ImageSummary::id).toList());
        return ApiResponse.ok(new FavoritePageView(
                page.items().stream()
                        .map(card -> toCardView(card, assets.get(card.id())))
                        .toList(),
                page.nextCursor(),
                page.hasMore()));
    }

    @PostMapping("/favorites/{imageId}")
    public ApiResponse<FavoriteState> addFavorite(@PathVariable Long imageId) {
        Long userId = AuthContext.requireUserId();
        favoriteService.add(userId, imageId);
        return ApiResponse.ok(new FavoriteState(imageId, true));
    }

    @DeleteMapping("/favorites/{imageId}")
    public ApiResponse<FavoriteState> removeFavorite(@PathVariable Long imageId) {
        Long userId = AuthContext.requireUserId();
        favoriteService.remove(userId, imageId);
        return ApiResponse.ok(new FavoriteState(imageId, false));
    }

    private ImageTagView toImageTagView(ImageTagInfo tag) {
        return new ImageTagView(tag.id(), tag.name(), tag.type());
    }

    private CategoryView toCategoryView(CategoryService.CategoryNode node) {
        return new CategoryView(
                node.id(),
                node.name(),
                node.slug(),
                node.imageCount(),
                node.parentId(),
                node.children().stream().map(this::toCategoryView).toList());
    }

    private ImageCardView toCardView(ImageSummary card, ImageAssetUrls.Assets assets) {
        Integer width = card.width();
        Integer height = card.height();
        double ratio = (width == null || height == null || width == 0)
                ? 1.0
                : (double) height / width;
        return new ImageCardView(
                card.id(),
                card.title(),
                card.author(),
                width,
                height,
                Math.round(ratio * 10000d) / 10000d,
                card.dominantColor(),
                card.categoryId(),
                storageService.signedUrl(card.originalKey(), IMAGE_URL_TTL_SECONDS),
                assets == null ? null : assets.thumbUrl(),
                assets == null ? null : assets.blurDataUrl());
    }
}
