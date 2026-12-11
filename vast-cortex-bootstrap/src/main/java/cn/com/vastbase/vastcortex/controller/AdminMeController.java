package cn.com.vastbase.vastcortex.controller;

import cn.com.vastbase.vastcortex.api.dto.AdminMeResponse;
import cn.com.vastbase.vastcortex.api.dto.ChangePasswordRequest;
import cn.com.vastbase.vastcortex.api.dto.ChangePasswordResponse;
import cn.com.vastbase.vastcortex.auth.entity.AdminUser;
import cn.com.vastbase.vastcortex.auth.model.CurrentUser;
import cn.com.vastbase.vastcortex.auth.model.AdminMeProfile;
import cn.com.vastbase.vastcortex.auth.service.AuthService;
import cn.com.vastbase.vastcortex.interceptor.AgentAuthAttributes;
import cn.com.vastbase.vastcortex.auth.model.UserRole;
import cn.com.vastbase.vastcortex.interceptor.RequireRoles;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "当前管理员", description = "查询当前登录管理员并修改自身密码。需用户 JWT 鉴权。")
@SecurityRequirement(name = "bearerAuth")
@RequireRoles({UserRole.USER, UserRole.ADMIN, UserRole.SUPERADMIN})
@RestController
@RequestMapping("/api/v1/admin/me")
public class AdminMeController {

    private final AuthService authService;

    public AdminMeController(AuthService authService) {
        this.authService = authService;
    }

    @Operation(summary = "当前管理员资料")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "当前用户"),
            @ApiResponse(responseCode = "401", description = "JWT 缺失或无效")
    })
    @GetMapping
    public AdminMeResponse me(HttpServletRequest request) {
        AdminMeProfile profile = loadProfile(request);
        return new AdminMeResponse(
                profile.id(),
                profile.username(),
                profile.displayName(),
                profile.role(),
                profile.passwordChangeRecommended());
    }

    @Operation(summary = "修改当前管理员密码")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "已更新，须重新登录"),
            @ApiResponse(responseCode = "400", description = "旧密码错误或新密码不合法"),
            @ApiResponse(responseCode = "401", description = "JWT 缺失或无效")
    })
    @PostMapping("/password")
    public ChangePasswordResponse changePassword(
            @Valid @RequestBody ChangePasswordRequest requestBody,
            HttpServletRequest request) {
        CurrentUser currentUser = AgentAuthAttributes.requireCurrentUser(request);
        authService.changePassword(
                currentUser.getUsername(),
                requestBody.getOldPassword(),
                requestBody.getNewPassword());
        return new ChangePasswordResponse(true);
    }

    private AdminMeProfile loadProfile(HttpServletRequest request) {
        Object attr = request.getAttribute(AgentAuthAttributes.ADMIN_USER);
        if (attr instanceof AdminUser user) {
            return authService.getProfile(user);
        }
        CurrentUser currentUser = AgentAuthAttributes.requireCurrentUser(request);
        return authService.getProfile(currentUser.getUsername());
    }
}
