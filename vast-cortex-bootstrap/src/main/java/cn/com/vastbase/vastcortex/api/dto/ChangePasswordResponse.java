package cn.com.vastbase.vastcortex.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 管理员修改密码响应。
 */
@Schema(description = "修改密码结果；通常要求重新登录")
public class ChangePasswordResponse {

    @Schema(description = "是否需要重新登录", example = "true")
    private boolean reloginRequired = true;

    public ChangePasswordResponse() {
    }

    public ChangePasswordResponse(boolean reloginRequired) {
        this.reloginRequired = reloginRequired;
    }

    public boolean isReloginRequired() {
        return reloginRequired;
    }

    public void setReloginRequired(boolean reloginRequired) {
        this.reloginRequired = reloginRequired;
    }
}
