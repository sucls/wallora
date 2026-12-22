package com.cycads.app.wallora.api.content;

import com.cycads.app.wallora.account.security.RequirePermission;
import com.cycads.app.wallora.common.api.ApiResponse;
import com.cycads.app.wallora.content.service.TagTypeService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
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
 * 管理端 · 标签类型维护：标签类型的查、增、改、删（内置 4 类不可删除，有标签引用的类型不可删除）。
 *
 * <p>类型决定标签编辑可选范围、展示颜色以及命名词库的主题匹配权重。
 */
@RestController
@RequestMapping("/api/admin/tag-types")
@RequiredArgsConstructor
public class AdminTagTypeController {

    private final TagTypeService tagTypeService;

    public record TagTypeUpsertRequest(String code, String label, String color, Integer weight, Integer sort) {
        TagTypeService.TagTypeCommand toCommand() {
            return new TagTypeService.TagTypeCommand(code, label, color, weight, sort);
        }
    }

    @GetMapping
    @RequirePermission({"tags:manage", "title-lexicon:manage", "images:read", "images:write", "images:batch"})
    public ApiResponse<List<TagTypeService.TagTypeView>> list() {
        return ApiResponse.ok(tagTypeService.list());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @RequirePermission("tags:manage")
    public ApiResponse<TagTypeService.TagTypeView> create(@RequestBody TagTypeUpsertRequest request) {
        return ApiResponse.ok(tagTypeService.create(request.toCommand()));
    }

    @PutMapping("/{code}")
    @RequirePermission("tags:manage")
    public ApiResponse<TagTypeService.TagTypeView> update(@PathVariable String code,
                                                          @RequestBody TagTypeUpsertRequest request) {
        return ApiResponse.ok(tagTypeService.update(code, request.toCommand()));
    }

    @DeleteMapping("/{code}")
    @RequirePermission("tags:manage")
    public ApiResponse<Void> delete(@PathVariable String code) {
        tagTypeService.delete(code);
        return ApiResponse.ok(null);
    }
}
