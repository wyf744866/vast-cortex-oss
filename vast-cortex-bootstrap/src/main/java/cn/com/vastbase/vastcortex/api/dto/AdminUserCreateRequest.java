package cn.com.vastbase.vastcortex.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

/**
 * 创建控制台用户。
 */
@Schema(description = "创建控制台用户请求")
public class AdminUserCreateRequest {

    @NotBlank
    @Schema(description = "登录用户名；创建后作为稳定 id", example = "zhangsan",
            requiredMode = Schema.RequiredMode.REQUIRED)
    private String username;

    @Schema(description = "展示名；可空，空则界面回落 username", example = "张三")
    private String displayName;

    @Schema(description = "角色：user / admin / superadmin；缺省 user；提权仅 superadmin",
            example = "user")
    private String role;

    @NotBlank
    @Schema(description = "初始密码", requiredMode = Schema.RequiredMode.REQUIRED)
    private String initialPassword;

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

    public String getInitialPassword() {
        return initialPassword;
    }

    public void setInitialPassword(String initialPassword) {
        this.initialPassword = initialPassword;
    }
}
