package cn.com.vastbase.vastcortex.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 确认安装草稿。
 */
@Schema(description = "确认 Skill 安装草稿")
public class SkillInstallConfirmRequest {

    @Schema(description = "runtime 已存在同名时是否覆盖", example = "false")
    private boolean overwrite;

    @Schema(description = "能力上限：read / write；缺省沿用草稿（未声明则为 read）", example = "read")
    private String maxCapability;

    public boolean isOverwrite() {
        return overwrite;
    }

    public void setOverwrite(boolean overwrite) {
        this.overwrite = overwrite;
    }

    public String getMaxCapability() {
        return maxCapability;
    }

    public void setMaxCapability(String maxCapability) {
        this.maxCapability = maxCapability;
    }
}
