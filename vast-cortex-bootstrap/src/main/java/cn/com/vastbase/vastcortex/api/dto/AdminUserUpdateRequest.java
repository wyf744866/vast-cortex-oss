package cn.com.vastbase.vastcortex.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 更新控制台用户（字段可选）。
 */
@Schema(description = "更新控制台用户请求；未传字段不改")
public class AdminUserUpdateRequest {

    @Schema(description = "展示名", example = "张三")
    private String displayName;

    @Schema(description = "角色：user / admin / superadmin；提权仅 superadmin", example = "admin")
    private String role;

    @Schema(description = "状态：active / disabled", example = "active")
    private String status;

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

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }
}
