package cn.com.vastbase.vastcortex.api.dto;

import cn.com.vastbase.vastcortex.api.validation.AdminPasswordUtf8Length;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

/**
 * 管理员修改密码请求。
 */
@Schema(description = "修改管理员密码请求")
public class ChangePasswordRequest {

    @NotBlank
    @Schema(description = "原密码", requiredMode = Schema.RequiredMode.REQUIRED)
    private String oldPassword;

    @NotBlank
    @AdminPasswordUtf8Length
    @Schema(description = "新密码", requiredMode = Schema.RequiredMode.REQUIRED)
    private String newPassword;

    public String getOldPassword() {
        return oldPassword;
    }

    public void setOldPassword(String oldPassword) {
        this.oldPassword = oldPassword;
    }

    public String getNewPassword() {
        return newPassword;
    }

    public void setNewPassword(String newPassword) {
        this.newPassword = newPassword;
    }
}
