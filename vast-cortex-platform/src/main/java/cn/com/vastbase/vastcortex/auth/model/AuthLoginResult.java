package cn.com.vastbase.vastcortex.auth.model;

/**
 * 登录成功结果：JWT 以及是否仍建议修改默认密码。
 */
public record AuthLoginResult(String accessToken, boolean passwordChangeRecommended) {
}
