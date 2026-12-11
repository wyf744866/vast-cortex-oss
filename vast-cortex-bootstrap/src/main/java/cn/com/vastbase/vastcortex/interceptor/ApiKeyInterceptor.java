package cn.com.vastbase.vastcortex.interceptor;

import cn.com.vastbase.vastcortex.auth.entity.ApiKeyRecord;
import cn.com.vastbase.vastcortex.auth.service.ApiKeyService;
import cn.com.vastbase.vastcortex.common.exception.VastCortexErrorCode;
import cn.com.vastbase.vastcortex.common.exception.VastCortexException;
import cn.com.vastbase.vastcortex.controller.GlobalExceptionHandler;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 业务面鉴权：校验 API Key。覆盖 {@code /api/v1/**}（排除 auth 与整棵 admin）与模型网关。
 * models 管理路径的 API Key 准入由 {@link DualAuthInterceptor} 处理，不经本拦截器。
 * 异常由 {@link GlobalExceptionHandler} 统一渲染。
 */
@Component
public class ApiKeyInterceptor implements HandlerInterceptor {

    private final ApiKeyService apiKeyService;

    public ApiKeyInterceptor(ApiKeyService apiKeyService) {
        this.apiKeyService = apiKeyService;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        String presented = AdminJwtInterceptor.bearerToken(request);
        if (presented.isBlank()) {
            throw new VastCortexException(VastCortexErrorCode.API_KEY_UNAUTHORIZED);
        }
        ApiKeyRecord record = apiKeyService.requireValid(presented);
        ApiKeyAuditSupport.bind(request, record);
        return true;
    }
}
