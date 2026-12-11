package cn.com.vastbase.vastcortex.auth.service;

import cn.com.vastbase.vastcortex.auth.entity.AdminUser;
import cn.com.vastbase.vastcortex.auth.model.AdminMeProfile;
import cn.com.vastbase.vastcortex.auth.model.AuthLoginResult;

/**
 * 控制台管理员认证。
 */
public interface AuthService {

    /**
     * 校验用户名密码并签发 JWT；失败统一抛未授权。
     */
    AuthLoginResult login(String username, String password);

    /**
     * 校验旧密码后写入新哈希。旧密码错误、新密码不合法或与旧密码相同抛出 {@code BAD_REQUEST}，不改库。
     */
    void changePassword(String username, String oldPassword, String newPassword);

    /**
     * 当前用户资料（含是否仍建议修改默认密码）。
     */
    AdminMeProfile getProfile(String username);

    /**
     * 使用拦截器已加载的用户行，避免 {@code GET /me} 二次查库。
     */
    AdminMeProfile getProfile(AdminUser user);
}
