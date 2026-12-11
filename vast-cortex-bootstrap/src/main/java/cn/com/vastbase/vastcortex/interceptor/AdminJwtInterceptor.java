package cn.com.vastbase.vastcortex.interceptor;

import cn.com.vastbase.vastcortex.auth.AuthConstants;
import cn.com.vastbase.vastcortex.auth.service.JwtService;
import cn.com.vastbase.vastcortex.common.exception.VastCortexErrorCode;
import cn.com.vastbase.vastcortex.common.exception.VastCortexException;
import cn.com.vastbase.vastcortex.controller.GlobalExceptionHandler;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 控制台 JWT 鉴权：覆盖 {@code /api/v1/admin/**}（排除 models，见 {@link DualAuthInterceptor}）
 * 与 {@code /api/v1/agent/**}（「测一测」仅界面，不接业务 API Key）。
 * 异常由 {@link GlobalExceptionHandler} 统一渲染。
 */
@Component
public class AdminJwtInterceptor implements HandlerInterceptor {

    private final JwtService jwtService;

    public AdminJwtInterceptor(JwtService jwtService) {
        this.jwtService = jwtService;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        String presented = bearerToken(request);
        if (presented.isBlank()) {
            throw new VastCortexException(VastCortexErrorCode.ADMIN_UNAUTHORIZED);
        }
        AgentAuthAttributes.bindJwtPrincipal(request, jwtService.requirePrincipal(presented));
        request.setAttribute(AgentAuthAttributes.AUTH_MODE, AgentAuthAttributes.MODE_JWT);
        return true;
    }

    static String bearerToken(HttpServletRequest request) {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header != null && header.startsWith(AuthConstants.BEARER_PREFIX)) {
            return header.substring(AuthConstants.BEARER_PREFIX.length()).trim();
        }
        return "";
    }
}
