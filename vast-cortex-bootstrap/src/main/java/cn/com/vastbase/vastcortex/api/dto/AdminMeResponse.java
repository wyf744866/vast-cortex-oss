package cn.com.vastbase.vastcortex.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 当前登录管理员信息。
 */
@Schema(description = "当前管理员身份与密码策略提示")
public class AdminMeResponse {

    @Schema(description = "用户 id")
    private String id;

    @Schema(description = "用户名")
    private String username;

    @Schema(description = "展示名")
    private String displayName;

    @Schema(description = "角色：user / admin / superadmin")
    private String role;

    @Schema(description = "是否建议修改密码（如仍为初始密码）")
    private boolean passwordChangeRecommended;

    public AdminMeResponse() {
    }

    public AdminMeResponse(
            String id,
            String username,
            String displayName,
            String role,
            boolean passwordChangeRecommended) {
        this.id = id;
        this.username = username;
        this.displayName = displayName;
        this.role = role;
        this.passwordChangeRecommended = passwordChangeRecommended;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getDisplayName() {
        return displayName;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public String getRole() {
        return role;
    }

    public void setRole(String role) {
        this.role = role;
    }

    public boolean isPasswordChangeRecommended() {
        return passwordChangeRecommended;
    }

    public void setPasswordChangeRecommended(boolean passwordChangeRecommended) {
        this.passwordChangeRecommended = passwordChangeRecommended;
    }
}
