package com.cycads.app.wallora.api.content;

import com.cycads.app.wallora.common.api.ApiResponse;
import com.cycads.app.wallora.content.service.HomeHeroService;
import com.cycads.app.wallora.storage.StorageService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 公开首页接口（C 端，无需登录）：首页主视觉图片。
 *
 * <p>返回管理端「首页主视觉」配置的图片；未配置或配置不足时自动回退/补齐为最新上架的公开图片。
 * 图片地址由 {@link StorageService} 现算，不落库。
 */
@RestController
@RequestMapping("/api/v1/home-hero")
@RequiredArgsConstructor
public class PublicHomeController {

    private static final long IMAGE_URL_TTL_SECONDS = 21_600L;

    private final HomeHeroService homeHeroService;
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
            String imageUrl,
            String thumbUrl,
            String blurDataUrl
    ) {
    }

    @GetMapping
    public ApiResponse<List<ImageCardView>> hero() {
        List<HomeHeroService.HomeHeroItem> heroes = homeHeroService.publicHero();
        Map<Long, ImageAssetUrls.Assets> assets = imageAssetUrls.forImages(
                heroes.stream().map(HomeHeroService.HomeHeroItem::id).toList());
        List<ImageCardView> items = heroes.stream()
                .map(item -> toCardView(item, assets.get(item.id())))
                .toList();
        return ApiResponse.ok(items);
    }

    private ImageCardView toCardView(HomeHeroService.HomeHeroItem item, ImageAssetUrls.Assets assets) {
        Integer width = item.width();
        Integer height = item.height();
        double ratio = (width == null || height == null || width == 0)
                ? 1.0
                : (double) height / width;
        return new ImageCardView(
                item.id(),
                item.title(),
                item.author(),
                width,
                height,
                Math.round(ratio * 10000d) / 10000d,
                item.dominantColor(),
                item.categoryId(),
                storageService.signedUrl(item.originalKey(), IMAGE_URL_TTL_SECONDS),
                assets == null ? null : assets.thumbUrl(),
                assets == null ? null : assets.blurDataUrl());
    }
}
