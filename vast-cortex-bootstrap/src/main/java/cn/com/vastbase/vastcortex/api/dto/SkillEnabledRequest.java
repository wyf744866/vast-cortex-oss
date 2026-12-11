package cn.com.vastbase.vastcortex.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Skill 启停请求。
 */
@Schema(description = "Skill 启停请求")
public class SkillEnabledRequest {

    @Schema(description = "是否启用", requiredMode = Schema.RequiredMode.REQUIRED)
    private boolean enabled;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }
}
