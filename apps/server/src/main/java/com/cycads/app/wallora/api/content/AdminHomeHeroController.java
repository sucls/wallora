package com.cycads.app.wallora.api.content;

import com.cycads.app.wallora.account.security.RequirePermission;
import com.cycads.app.wallora.common.api.ApiResponse;
import com.cycads.app.wallora.content.service.HomeHeroService;
import com.cycads.app.wallora.storage.StorageService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 管理端 · 首屏精选：配置门户首页首屏展示的精选图片（最多 {@link HomeHeroService#MAX_ITEMS} 张）。
 *
 * <p>配置存于 cms_home_hero_slots（按 sort_order 升序）；门户 PC 首屏取前 {@link HomeHeroService#PC_SLOTS} 张，
 * APP 首页横向展示全部；未配置时公开接口自动取最新上架 3 张。
 */
@RestController
@RequestMapping("/api/admin/home-hero")
@RequiredArgsConstructor
public class AdminHomeHeroController {

    private static final long URL_TTL_SECONDS = 21_600L;

    private final HomeHeroService homeHeroService;
    private final StorageService storageService;

    public record HomeHeroItemView(
            Long id,
            String title,
            String author,
            Integer width,
            Integer height,
            String status,
            String visibility,
            String imageUrl
    ) {
    }

    public record HomeHeroView(
            boolean auto,
            int maxSlots,
            int pcSlots,
            List<HomeHeroItemView> items
    ) {
    }

    public record HomeHeroSaveRequest(List<Long> imageIds) {
    }

    @GetMapping
    @RequirePermission("home:manage")
    public ApiResponse<HomeHeroView> get() {
        return ApiResponse.ok(toView(homeHeroService.adminConfig()));
    }

    @PutMapping
    @RequirePermission("home:manage")
    public ApiResponse<HomeHeroView> save(@RequestBody HomeHeroSaveRequest request) {
        List<Long> ids = request == null ? null : request.imageIds();
        return ApiResponse.ok(toView(homeHeroService.save(ids)));
    }

    private HomeHeroView toView(HomeHeroService.HomeHeroConfig config) {
        List<HomeHeroItemView> items = config.items().stream()
                .map(item -> new HomeHeroItemView(
                        item.id(),
                        item.title(),
                        item.author(),
                        item.width(),
                        item.height(),
                        item.status(),
                        item.visibility(),
                        storageService.signedUrl(item.originalKey(), URL_TTL_SECONDS)))
                .toList();
        return new HomeHeroView(config.auto(), HomeHeroService.MAX_ITEMS, HomeHeroService.PC_SLOTS, items);
    }
}
