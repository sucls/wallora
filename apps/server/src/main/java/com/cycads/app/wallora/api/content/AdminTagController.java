package com.cycads.app.wallora.api.content;

import com.cycads.app.wallora.account.security.RequirePermission;
import com.cycads.app.wallora.common.api.ApiResponse;
import com.cycads.app.wallora.content.service.TagService;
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
 * 管理端 · 标签维护：受控词表（style/subject/color/place）的查、增、改、删。
 *
 * <p>删除标签会同时清理图片关联，但不会删除图片；标签计数为全部图片数（含未上架/私有）。
 */
@RestController
@RequestMapping("/api/admin/tags")
@RequiredArgsConstructor
public class AdminTagController {

    private final TagService tagService;

    public record TagUpsertRequest(String name, String type) {
    }

    @GetMapping
    @RequirePermission({"tags:manage", "images:read", "images:write", "images:batch"})
    public ApiResponse<List<TagService.AdminTagView>> list(@RequestParam(required = false) String type,
                                                           @RequestParam(required = false) String q) {
        return ApiResponse.ok(tagService.adminList(type, q));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @RequirePermission("tags:manage")
    public ApiResponse<TagService.AdminTagView> create(@RequestBody TagUpsertRequest request) {
        return ApiResponse.ok(tagService.create(request.name(), request.type()));
    }

    @PutMapping("/{id}")
    @RequirePermission("tags:manage")
    public ApiResponse<TagService.AdminTagView> update(@PathVariable Long id,
                                                       @RequestBody TagUpsertRequest request) {
        return ApiResponse.ok(tagService.update(id, request.name(), request.type()));
    }

    @DeleteMapping("/{id}")
    @RequirePermission("tags:manage")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        tagService.delete(id);
        return ApiResponse.ok(null);
    }
}
