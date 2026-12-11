package cn.com.vastbase.vastcortex.controller;

import cn.com.vastbase.vastcortex.api.dto.LoginRequest;
import cn.com.vastbase.vastcortex.api.dto.LoginResponse;
import cn.com.vastbase.vastcortex.auth.AuthConstants;
import cn.com.vastbase.vastcortex.auth.model.AuthLoginResult;
import cn.com.vastbase.vastcortex.auth.service.AuthService;
import cn.com.vastbase.vastcortex.auth.service.LoginAttemptGuard;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "认证", description = "控制台用户登录，签发 JWT（sub=用户 id）。"
        + "平台身份升级后旧 token 失效，须重新登录。公开接口，无需鉴权。")
@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthService authService;
    private final LoginAttemptGuard loginAttemptGuard;

    public AuthController(AuthService authService, LoginAttemptGuard loginAttemptGuard) {
        this.authService = authService;
        this.loginAttemptGuard = loginAttemptGuard;
    }

    @Operation(summary = "用户名密码登录")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "登录成功，返回 JWT"),
            @ApiResponse(responseCode = "401", description = "凭据无效"),
            @ApiResponse(responseCode = "429", description = "尝试过于频繁")
    })
    @PostMapping("/login")
    public LoginResponse login(@Valid @RequestBody LoginRequest request, HttpServletRequest httpRequest) {
        loginAttemptGuard.consumeOrThrow(httpRequest.getRemoteAddr());
        AuthLoginResult result = authService.login(request.getUsername(), request.getPassword());
        long expiresIn = AuthConstants.JWT_TTL_HOURS * 3600L;
        return new LoginResponse(result.accessToken(), expiresIn, result.passwordChangeRecommended());
    }
}
