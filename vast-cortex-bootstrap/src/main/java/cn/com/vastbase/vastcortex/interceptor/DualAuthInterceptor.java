package cn.com.vastbase.vastcortex.interceptor;

import cn.com.vastbase.vastcortex.auth.AuthConstants;
import cn.com.vastbase.vastcortex.auth.entity.ApiKeyRecord;
import cn.com.vastbase.vastcortex.auth.service.ApiKeyService;
import cn.com.vastbase.vastcortex.auth.service.JwtService;
import cn.com.vastbase.vastcortex.common.exception.VastCortexErrorCode;
import cn.com.vastbase.vastcortex.common.exception.VastCortexException;
import cn.com.vastbase.vastcortex.controller.GlobalExceptionHandler;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * models 管理面双鉴权：JWT <b>或</b> 业务 API Key（OR，一次请求一种凭证）。
 * 覆盖 {@code /api/v1/admin/models}、{@code /api/v1/admin/models/**}。
 * 按 Bearer 前缀分流：{@code vc_} → API Key，否则 → JWT。
 * 异常由 {@link GlobalExceptionHandler} 统一渲染。
 */
@Component
public class DualAuthInterceptor implements HandlerInterceptor {

    private final JwtService jwtService;
    private final ApiKeyService apiKeyService;

    public DualAuthInterceptor(JwtService jwtService, ApiKeyService apiKeyService) {
        this.jwtService = jwtService;
        this.apiKeyService = apiKeyService;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (request.getDispatcherType() != DispatcherType.ASYNC) {
            authenticate(request);
        }
        return true;
    }

    private void authenticate(HttpServletRequest request) {
        String presented = AdminJwtInterceptor.bearerToken(request);
        if (presented.isBlank()) {
            throw new VastCortexException(VastCortexErrorCode.ADMIN_UNAUTHORIZED);
        }
        if (presented.startsWith(AuthConstants.API_KEY_PLAIN_PREFIX)) {
            ApiKeyRecord record = apiKeyService.requireValid(presented);
            ApiKeyAuditSupport.bind(request, record);
            request.setAttribute(AgentAuthAttributes.AUTH_MODE, AgentAuthAttributes.MODE_API_KEY);
            return;
        }
        AgentAuthAttributes.bindJwtPrincipal(request, jwtService.requirePrincipal(presented));
        request.setAttribute(AgentAuthAttributes.AUTH_MODE, AgentAuthAttributes.MODE_JWT);
    }
}
