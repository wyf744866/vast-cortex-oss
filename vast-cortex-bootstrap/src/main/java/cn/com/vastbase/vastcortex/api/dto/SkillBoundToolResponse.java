package cn.com.vastbase.vastcortex.api.dto;

import cn.com.vastbase.vastcortex.agent.skill.admin.SkillAdminService;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Skill 可绑定的业务工具（{@code requiredTools} 候选）。
 */
@Schema(description = "Skill 可绑定业务工具")
public class SkillBoundToolResponse {

    @Schema(description = "工具注册名", example = "convert_ddl")
    private String name;

    @Schema(description = "工具说明")
    private String description;

    public static SkillBoundToolResponse from(SkillAdminService.BoundToolView view) {
        SkillBoundToolResponse r = new SkillBoundToolResponse();
        r.name = view.name();
        r.description = view.description();
        return r;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }
}
