package cn.com.vastbase.vastcortex.auth.model;

/**
 * 当前登录管理员资料。
 */
public record AdminMeProfile(
        String id,
        String username,
        String displayName,
        String role,
        boolean passwordChangeRecommended) {
}
