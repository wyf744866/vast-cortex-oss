package cn.com.vastbase.vastcortex.api.dto;

import cn.com.vastbase.vastcortex.auth.AuthConstants;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 创建 API Key 请求。
 */
@Schema(description = "创建 API Key（项目）请求")
public class ApiKeyCreateRequest {

    @NotBlank
    @Size(max = AuthConstants.API_KEY_NAME_MAX_LENGTH)
    @Schema(description = "项目 / Key 名称", requiredMode = Schema.RequiredMode.REQUIRED)
    private String name;

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }
}
