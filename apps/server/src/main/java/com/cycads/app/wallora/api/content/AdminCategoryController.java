package com.cycads.app.wallora.api.content;

import com.cycads.app.wallora.account.security.RequirePermission;
import com.cycads.app.wallora.common.api.ApiResponse;
import com.cycads.app.wallora.content.service.CategoryService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 管理端 · 分类维护（两级：类目 → 分类 + 外部检索关键词）。
 *
 * <p>鉴权由 {@code JwtAuthFilter} 对 {@code /api/admin/**} 统一要求 admin 角色。
 */
@RestController
@RequestMapping("/api/admin/categories")
@RequiredArgsConstructor
public class AdminCategoryController {

    private final CategoryService categoryService;

    public record CategoryUpsertRequest(
            String name,
            String slug,
            Integer sort,
            Long parentId,
            String searchKeyword
    ) {
        CategoryService.CategoryCommand toCommand() {
            return new CategoryService.CategoryCommand(name, slug, sort, parentId, searchKeyword);
        }
    }

    @GetMapping
    @RequirePermission({"categories:manage", "images:read", "images:write", "images:batch", "dashboard:view"})
    public ApiResponse<List<CategoryService.AdminCategoryView>> list() {
        return ApiResponse.ok(categoryService.listAdmin());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @RequirePermission("categories:manage")
    public ApiResponse<CategoryService.AdminCategoryView> create(@RequestBody CategoryUpsertRequest request) {
        return ApiResponse.ok(categoryService.create(request.toCommand()));
    }

    @PutMapping("/{id}")
    @RequirePermission("categories:manage")
    public ApiResponse<CategoryService.AdminCategoryView> update(@PathVariable Long id,
                                                                 @RequestBody CategoryUpsertRequest request) {
        return ApiResponse.ok(categoryService.update(id, request.toCommand()));
    }
}
