package com.cycads.app.wallora.api.auth;

import com.cycads.app.wallora.account.error.AccountException;
import com.cycads.app.wallora.account.security.AuthContext;
import com.cycads.app.wallora.account.security.AuthPrincipal;
import com.cycads.app.wallora.account.service.AccessTokenService;
import com.cycads.app.wallora.account.service.PermissionCatalog;
import com.cycads.app.wallora.common.api.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 个人访问凭证（Personal Access Token）管理：当前登录账号查看、生成与吊销自己的凭证。
 *
 * <p>与 GitHub Classic PAT 类似：明文只在创建时返回一次，列表只展示前缀；权限范围是账号角色权限的子集，
 * 用于 Chrome 图片采集扩展（{@code ingest:run}）与 APK 发布脚本（{@code releases:manage}）等场景。
 *
 * <p>安全约束：本接口只接受管理员登录会话（JWT），不接受 PAT 自身调用，避免凭证被用来生成新凭证；
 * 仅能查询/吊销自己的凭证。
 */
@RestController
@RequestMapping("/api/v1/auth/access-tokens")
@RequiredArgsConstructor
public class AccessTokenController {

    private final AccessTokenService accessTokenService;

    public record CreateRequest(String name, List<String> scopes, Integer expiresInDays) {
    }

    @GetMapping
    public ApiResponse<List<AccessTokenService.TokenView>> list() {
        return ApiResponse.ok(accessTokenService.list(requireSessionUserId()));
    }

    /** 当前账号可授予的权限范围（用于生成凭证页勾选）。 */
    @GetMapping("/scopes")
    public ApiResponse<List<PermissionCatalog.Def>> scopes() {
        return ApiResponse.ok(accessTokenService.availableScopes(requireSessionUserId()));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<AccessTokenService.CreatedToken> create(@RequestBody CreateRequest request) {
        Long userId = requireSessionUserId();
        return ApiResponse.ok(accessTokenService.create(
                userId, request.name(), request.scopes(), request.expiresInDays()));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Void> revoke(@PathVariable Long id) {
        accessTokenService.revoke(requireSessionUserId(), id);
        return ApiResponse.ok(null);
    }

    /** 仅允许账号密码登录后的 JWT 会话管理凭证；游客与 PAT 均拒绝。 */
    private static Long requireSessionUserId() {
        AuthPrincipal principal = AuthContext.current().orElse(null);
        if (principal == null || principal.userId() == null) {
            throw AccountException.unauthorized();
        }
        if (principal.isPersonalAccessToken()) {
            throw AccountException.unauthorized("访问凭证管理需要使用管理员登录会话");
        }
        return principal.userId();
    }
}
