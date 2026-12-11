package cn.com.vastbase.vastcortex.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 管理面登录响应。
 */
@Schema(description = "管理员登录成功响应")
public class LoginResponse {

    @Schema(description = "访问令牌")
    private String accessToken;

    @Schema(description = "令牌类型", example = "Bearer")
    private String tokenType = "Bearer";

    @Schema(description = "令牌有效期（秒）")
    private long expiresInSeconds;

    @Schema(description = "是否建议修改密码（如仍为初始密码）")
    private boolean passwordChangeRecommended;

    public LoginResponse() {
    }

    public LoginResponse(String accessToken, long expiresInSeconds, boolean passwordChangeRecommended) {
        this.accessToken = accessToken;
        this.expiresInSeconds = expiresInSeconds;
        this.passwordChangeRecommended = passwordChangeRecommended;
    }

    public String getAccessToken() {
        return accessToken;
    }

    public void setAccessToken(String accessToken) {
        this.accessToken = accessToken;
    }

    public String getTokenType() {
        return tokenType;
    }

    public void setTokenType(String tokenType) {
        this.tokenType = tokenType;
    }

    public long getExpiresInSeconds() {
        return expiresInSeconds;
    }

    public void setExpiresInSeconds(long expiresInSeconds) {
        this.expiresInSeconds = expiresInSeconds;
    }

    public boolean isPasswordChangeRecommended() {
        return passwordChangeRecommended;
    }

    public void setPasswordChangeRecommended(boolean passwordChangeRecommended) {
        this.passwordChangeRecommended = passwordChangeRecommended;
    }
}
