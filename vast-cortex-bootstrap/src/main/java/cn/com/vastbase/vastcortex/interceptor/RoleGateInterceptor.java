package cn.com.vastbase.vastcortex.interceptor;

import cn.com.vastbase.vastcortex.auth.model.CurrentUser;
import cn.com.vastbase.vastcortex.auth.model.UserRole;
import cn.com.vastbase.vastcortex.common.exception.VastCortexErrorCode;
import cn.com.vastbase.vastcortex.common.exception.VastCortexException;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.annotation.AnnotationUtils;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 控制台 JWT 角色门禁（须在 {@link AdminJwtInterceptor} / {@link DualAuthInterceptor} 之后）。
 * <ul>
 *   <li>{@code AUTH_MODE=API_KEY}（DualAuth models）：跳过，不提升为 superadmin</li>
 *   <li>{@code AUTH_MODE=JWT}：按 {@link RequireRoles}（方法优先于类）校验，不足 → 403 FORBIDDEN</li>
 *   <li>{@code /api/v1/admin/**} 未标注：默认 admin+（design Decision 10）</li>
 *   <li>{@code /api/v1/agent/**} 未标注：任意已登录角色</li>
 * </ul>
 * 无状态，由 {@link AuthWebConfig} 直接实例化。拒绝走异常以便全局错误体一致；
 * {@code preHandle} 在放行时返回 {@code true}，不可识别门禁结果时返回 {@code false} 中止链路。
 */
public class RoleGateInterceptor implements HandlerInterceptor {

    static final String ADMIN_PATH_PREFIX = "/api/v1/admin/";

    private static final UserRole[] DEFAULT_ADMIN_ROLES = {UserRole.ADMIN, UserRole.SUPERADMIN};

    /** 空数组表示不限制角色（仅需已登录）。 */
    private static final UserRole[] NO_ROLE_LIMIT = {};

    private enum Gate {
        /** 继续调用链 */
        PASS,
        /** 未按 JWT 呈现身份 */
        REJECT_UNAUTHORIZED,
        /** 已登录但角色不足 */
        REJECT_FORBIDDEN
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        Gate gate = resolveGate(request, handler);
        if (gate == Gate.PASS) {
            return true;
        }
        if (gate == Gate.REJECT_UNAUTHORIZED) {
            throw new VastCortexException(VastCortexErrorCode.ADMIN_UNAUTHORIZED);
        }
        if (gate == Gate.REJECT_FORBIDDEN) {
            throw new VastCortexException(VastCortexErrorCode.FORBIDDEN);
        }
        return false;
    }

    private static Gate resolveGate(HttpServletRequest request, Object handler) {
        if (request.getDispatcherType() == DispatcherType.ASYNC) {
            return Gate.PASS;
        }
        if (!(handler instanceof HandlerMethod handlerMethod)) {
            return Gate.PASS;
        }
        String mode = (String) request.getAttribute(AgentAuthAttributes.AUTH_MODE);
        if (AgentAuthAttributes.MODE_API_KEY.equals(mode)) {
            return Gate.PASS;
        }
        UserRole[] allowedRoles = resolveAllowedRoles(handlerMethod, request);
        if (allowedRoles.length == 0) {
            return Gate.PASS;
        }
        if (!AgentAuthAttributes.MODE_JWT.equals(mode)) {
            return Gate.REJECT_UNAUTHORIZED;
        }
        CurrentUser currentUser = AgentAuthAttributes.currentUser(request);
        if (currentUser == null) {
            return Gate.REJECT_UNAUTHORIZED;
        }
        if (roleAllowed(currentUser.getRole(), allowedRoles)) {
            return Gate.PASS;
        }
        return Gate.REJECT_FORBIDDEN;
    }

    private static boolean roleAllowed(UserRole role, UserRole[] allowedRoles) {
        for (UserRole allowed : allowedRoles) {
            if (allowed == role) {
                return true;
            }
        }
        return false;
    }

    /** 空数组表示不限制角色（仅需已登录）。 */
    private static UserRole[] resolveAllowedRoles(HandlerMethod handlerMethod, HttpServletRequest request) {
        RequireRoles requireRoles = AnnotationUtils.findAnnotation(handlerMethod.getMethod(), RequireRoles.class);
        if (requireRoles == null) {
            requireRoles = AnnotationUtils.findAnnotation(handlerMethod.getBeanType(), RequireRoles.class);
        }
        if (requireRoles != null && requireRoles.value().length > 0) {
            return requireRoles.value();
        }
        String uri = request.getRequestURI();
        if (uri != null && uri.startsWith(ADMIN_PATH_PREFIX)) {
            return DEFAULT_ADMIN_ROLES;
        }
        return NO_ROLE_LIMIT;
    }
}
