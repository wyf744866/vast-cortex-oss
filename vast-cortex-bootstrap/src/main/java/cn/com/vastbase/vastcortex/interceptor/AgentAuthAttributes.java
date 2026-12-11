package cn.com.vastbase.vastcortex.interceptor;

import cn.com.vastbase.vastcortex.auth.entity.AdminUser;
import cn.com.vastbase.vastcortex.auth.model.CurrentUser;
import cn.com.vastbase.vastcortex.auth.service.JwtPrincipal;
import cn.com.vastbase.vastcortex.common.exception.VastCortexErrorCode;
import cn.com.vastbase.vastcortex.common.exception.VastCortexException;
import jakarta.servlet.http.HttpServletRequest;

/**
 * 鉴权拦截器写入的请求属性名。
 */
public final class AgentAuthAttributes {

    public static final String AUTH_MODE = "vastCortex.authMode";
    public static final String JWT_SUBJECT = "vastCortex.jwtSubject";
    public static final String ADMIN_USER = "vastCortex.adminUser";
    /** JWT 鉴权后注入的 {@link CurrentUser}（含 role / status）。 */
    public static final String CURRENT_USER = "vastCortex.currentUser";

    public static final String MODE_JWT = "JWT";
    public static final String MODE_API_KEY = "API_KEY";

    private AgentAuthAttributes() {
    }

    public static void bindJwtPrincipal(HttpServletRequest request, JwtPrincipal principal) {
        request.setAttribute(JWT_SUBJECT, principal.userId());
        AdminUser user = principal.user();
        if (user != null) {
            request.setAttribute(ADMIN_USER, user);
        }
        CurrentUser current = principal.currentUser();
        if (current == null && user != null) {
            current = CurrentUser.from(user);
        }
        if (current != null) {
            request.setAttribute(CURRENT_USER, current);
        }
    }

    /**
     * 读取已注入的当前用户；未注入时回落到 {@link #ADMIN_USER} 行；仍无则返回 {@code null}。
     */
    public static CurrentUser currentUser(HttpServletRequest request) {
        Object attr = request.getAttribute(CURRENT_USER);
        if (attr instanceof CurrentUser current) {
            return current;
        }
        Object row = request.getAttribute(ADMIN_USER);
        if (row instanceof AdminUser adminUser) {
            return CurrentUser.from(adminUser);
        }
        return null;
    }

    /**
     * 同 {@link #currentUser(HttpServletRequest)}，缺失时抛 401。
     */
    public static CurrentUser requireCurrentUser(HttpServletRequest request) {
        CurrentUser user = currentUser(request);
        if (user == null) {
            throw new VastCortexException(VastCortexErrorCode.ADMIN_UNAUTHORIZED);
        }
        return user;
    }
}
