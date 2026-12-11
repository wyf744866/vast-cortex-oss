package cn.com.vastbase.vastcortex.controller;

import cn.com.vastbase.vastcortex.api.dto.AdminUserCreateRequest;
import cn.com.vastbase.vastcortex.api.dto.AdminUserResetPasswordRequest;
import cn.com.vastbase.vastcortex.api.dto.AdminUserUpdateRequest;
import cn.com.vastbase.vastcortex.auth.model.CurrentUser;
import cn.com.vastbase.vastcortex.auth.model.UserRole;
import cn.com.vastbase.vastcortex.auth.service.AdminUserAdminService;
import cn.com.vastbase.vastcortex.auth.service.AdminUserAdminService.PageResult;
import cn.com.vastbase.vastcortex.auth.service.AdminUserAdminService.UserSummary;
import cn.com.vastbase.vastcortex.interceptor.AgentAuthAttributes;
import cn.com.vastbase.vastcortex.interceptor.RequireRoles;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

@Tag(name = "用户管理", description = "控制台用户 CRUD。需 admin / superadmin。")
@SecurityRequirement(name = "bearerAuth")
@RestController
@RequestMapping("/api/v1/admin/users")
@RequireRoles({UserRole.ADMIN, UserRole.SUPERADMIN})
public class AdminUserAdminController {

    private final AdminUserAdminService adminUserAdminService;

    public AdminUserAdminController(AdminUserAdminService adminUserAdminService) {
        this.adminUserAdminService = adminUserAdminService;
    }

    @Operation(summary = "分页列出用户")
    @GetMapping
    public Map<String, Object> list(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size,
            HttpServletRequest request) {
        CurrentUser actor = AgentAuthAttributes.requireCurrentUser(request);
        PageResult result = adminUserAdminService.list(actor, page, size);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("items", result.items());
        body.put("total", result.total());
        body.put("page", page);
        body.put("size", size);
        return body;
    }

    @Operation(summary = "创建用户")
    @PostMapping
    public UserSummary create(
            @Valid @RequestBody AdminUserCreateRequest body,
            HttpServletRequest request) {
        CurrentUser actor = AgentAuthAttributes.requireCurrentUser(request);
        String role = body.getRole();
        if (role == null || role.isBlank()) {
            role = UserRole.USER.getCode();
        }
        return adminUserAdminService.create(
                actor,
                body.getUsername(),
                body.getDisplayName(),
                role,
                body.getInitialPassword());
    }

    @Operation(summary = "更新用户")
    @PutMapping("/{id}")
    public UserSummary update(
            @PathVariable String id,
            @Valid @RequestBody AdminUserUpdateRequest body,
            HttpServletRequest request) {
        CurrentUser actor = AgentAuthAttributes.requireCurrentUser(request);
        return adminUserAdminService.update(
                actor,
                id,
                body.getDisplayName(),
                body.getRole(),
                body.getStatus());
    }

    @Operation(summary = "软删用户")
    @DeleteMapping("/{id}")
    public Map<String, Object> delete(@PathVariable String id, HttpServletRequest request) {
        CurrentUser actor = AgentAuthAttributes.requireCurrentUser(request);
        adminUserAdminService.softDelete(actor, id);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("deleted", true);
        return body;
    }

    @Operation(summary = "重置密码")
    @PostMapping("/{id}/password")
    public Map<String, Object> resetPassword(
            @PathVariable String id,
            @Valid @RequestBody AdminUserResetPasswordRequest body,
            HttpServletRequest request) {
        CurrentUser actor = AgentAuthAttributes.requireCurrentUser(request);
        adminUserAdminService.resetPassword(actor, id, body.getNewPassword());
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("reset", true);
        return result;
    }
}
