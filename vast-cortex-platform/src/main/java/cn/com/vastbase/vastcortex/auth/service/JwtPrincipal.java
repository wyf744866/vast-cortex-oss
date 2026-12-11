package cn.com.vastbase.vastcortex.auth.service;

import cn.com.vastbase.vastcortex.auth.entity.AdminUser;
import cn.com.vastbase.vastcortex.auth.model.CurrentUser;

/**
 * JWT 校验结果。{@code user} 每次鉴权均从库加载（非空）。
 */
public record JwtPrincipal(String userId, AdminUser user, CurrentUser currentUser) {

    /**
     * @deprecated 兼容旧调用；请用 {@link #userId()}。
     */
    @Deprecated
    public String username() {
        return user != null ? user.getUsername() : userId;
    }
}
