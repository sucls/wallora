package com.cycads.app.wallora.api.content;

import com.cycads.app.wallora.account.security.AuthContext;
import com.cycads.app.wallora.account.security.AuthPrincipal;
import com.cycads.app.wallora.common.api.ApiResponse;
import com.cycads.app.wallora.content.service.ImageSummary;
import com.cycads.app.wallora.content.service.SwipeService;
import com.cycads.app.wallora.storage.StorageService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 移动端「翻看」探探式左右滑动：候选队列、喜欢/不喜欢反馈与撤回。
 *
 * <p>游客与登录用户均可使用；游客按 {@code deviceFp} 隔离偏好，登录用户按账号隔离并可自动收藏。
 */
@RestController
@RequestMapping("/api/v1/swipe")
@RequiredArgsConstructor
public class SwipeController {

    private static final long IMAGE_URL_TTL_SECONDS = 21_600L;

    private final SwipeService swipeService;
    private final ImageAssetUrls imageAssetUrls;
    private final StorageService storageService;

    public record SwipeCardView(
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

    public record SwipeFeedView(List<SwipeCardView> items, String nextCursor) {
    }

    public record FeedbackRequest(Long imageId, String action) {
    }

    @GetMapping("/feed")
    public ApiResponse<SwipeFeedView> feed(@RequestParam(required = false) String cursor,
                                           @RequestParam(defaultValue = "10") int size) {
        AuthPrincipal principal = AuthContext.require();
        SwipeService.FeedPage page = swipeService.feed(principal.userId(), principal.deviceFp(), cursor, size);
        Map<Long, ImageAssetUrls.Assets> assets = imageAssetUrls.forImages(
                page.items().stream().map(ImageSummary::id).toList());
        return ApiResponse.ok(new SwipeFeedView(
                page.items().stream().map(card -> toView(card, assets.get(card.id()))).toList(),
                page.nextCursor()));
    }

    @PostMapping("/feedback")
    public ApiResponse<SwipeService.FeedbackResult> feedback(@RequestBody FeedbackRequest request) {
        AuthPrincipal principal = AuthContext.require();
        return ApiResponse.ok(swipeService.feedback(principal.userId(), principal.deviceFp(),
                request.imageId(), request.action()));
    }

    @DeleteMapping("/feedback/{imageId}")
    public ApiResponse<Void> undo(@PathVariable Long imageId) {
        AuthPrincipal principal = AuthContext.require();
        swipeService.undo(principal.userId(), principal.deviceFp(), imageId);
        return ApiResponse.ok(null);
    }

    private SwipeCardView toView(ImageSummary card, ImageAssetUrls.Assets assets) {
        Integer width = card.width();
        Integer height = card.height();
        double ratio = (width == null || height == null || width == 0) ? 1.0 : (double) height / width;
        return new SwipeCardView(
                card.id(), card.title(), card.author(), width, height,
                Math.round(ratio * 10000d) / 10000d, card.dominantColor(), card.categoryId(),
                storageService.signedUrl(card.originalKey(), IMAGE_URL_TTL_SECONDS),
                assets == null ? null : assets.thumbUrl(),
                assets == null ? null : assets.blurDataUrl());
    }
}
