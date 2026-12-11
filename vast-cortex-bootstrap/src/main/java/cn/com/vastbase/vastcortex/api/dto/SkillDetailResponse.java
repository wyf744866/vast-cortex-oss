package cn.com.vastbase.vastcortex.api.dto;

import cn.com.vastbase.vastcortex.agent.skill.admin.SkillAdminService;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.Map;

/**
 * Skill 管理面详情：列表字段 + 完整 SKILL.md + 附属资源。
 */
@Schema(description = "Skill 管理面详情（生效来源合成后）")
public class SkillDetailResponse {

    @Schema(description = "技能名", example = "knowledge-qa")
    private String name;

    @Schema(description = "技能描述")
    private String description;

    @Schema(description = "生效来源：bundled 或 runtime", example = "bundled")
    private String source;

    @Schema(description = "是否启用")
    private boolean enabled;

    @Schema(description = "metadata_json 规范化后的形状")
    private Map<String, Object> metadata;

    @Schema(description = "完整 SKILL.md（含 frontmatter）")
    private String skillMarkdown;

    @Schema(description = "附属资源：相对路径 → 文本内容")
    private Map<String, String> resources;

    public static SkillDetailResponse from(SkillAdminService.SkillDetail detail) {
        SkillDetailResponse r = new SkillDetailResponse();
        r.name = detail.name();
        r.description = detail.description();
        r.source = detail.source();
        r.enabled = detail.enabled();
        r.metadata = detail.metadata();
        r.skillMarkdown = detail.skillMarkdown();
        r.resources = detail.resources();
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

    public String getSource() {
        return source;
    }

    public void setSource(String source) {
        this.source = source;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public Map<String, Object> getMetadata() {
        return metadata;
    }

    public void setMetadata(Map<String, Object> metadata) {
        this.metadata = metadata;
    }

    public String getSkillMarkdown() {
        return skillMarkdown;
    }

    public void setSkillMarkdown(String skillMarkdown) {
        this.skillMarkdown = skillMarkdown;
    }

    public Map<String, String> getResources() {
        return resources;
    }

    public void setResources(Map<String, String> resources) {
        this.resources = resources;
    }
}