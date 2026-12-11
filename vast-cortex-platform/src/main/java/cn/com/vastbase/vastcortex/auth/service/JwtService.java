package cn.com.vastbase.vastcortex.auth.service;

import cn.com.vastbase.vastcortex.common.exception.VastCortexErrorCode;

/**
 * 控制台 JWT 签发与校验。
 */
public interface JwtService {

    /**
     * 签发 JWT；{@code sub} = 用户 {@code id}；{@code passwordHash} 嵌入密码版本。
     */
    String issueToken(String userId, String passwordHash);

    /**
     * 校验 JWT。失败抛 {@link VastCortexErrorCode#ADMIN_UNAUTHORIZED}。
     * 每次按 id 查库；禁用/软删/密码版本不一致均失败。
     */
    JwtPrincipal requirePrincipal(String token);

    /**
     * 校验 JWT 并返回 subject（用户 id）；失败抛 {@link VastCortexErrorCode#ADMIN_UNAUTHORIZED}。
     */
    String requireSubject(String token);

    /**
     * 改密成功后写入新密码版本，使旧 JWT 立即失败（不必等缓存 TTL）。参数为用户 id。
     */
    void onPasswordChanged(String userId, String newPasswordHash);
}
