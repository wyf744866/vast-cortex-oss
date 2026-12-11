package cn.com.vastbase.vastcortex.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

import java.util.ArrayList;
import java.util.List;

/**
 * 手录组装 Skill 的 prepare 入参。
 */
@Schema(description = "手录组装 Skill（prepare）")
public class SkillComposePrepareRequest {

    @NotBlank
    @Schema(description = "Skill 机器名", example = "ops-checklist")
    private String name;

    @NotBlank
    @Schema(description = "描述", example = "按清单核对运维步骤")
    private String description;

    @NotBlank
    @Schema(description = "SKILL.md 正文（不含 frontmatter）")
    private String body;

    @Schema(description = "schemaVersion，缺省 1")
    private Integer schemaVersion;

    @Schema(description = "maxCapability，缺省 read")
    private String maxCapability;

    @Schema(description = "requiredTools")
    private List<String> requiredTools = new ArrayList<>();

    @Schema(description = "knowledgeCorpora")
    private List<String> knowledgeCorpora = new ArrayList<>();

    @Schema(description = "enabled，缺省 true")
    private Boolean enabled;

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

    public String getBody() {
        return body;
    }

    public void setBody(String body) {
        this.body = body;
    }

    public Integer getSchemaVersion() {
        return schemaVersion;
    }

    public void setSchemaVersion(Integer schemaVersion) {
        this.schemaVersion = schemaVersion;
    }

    public String getMaxCapability() {
        return maxCapability;
    }

    public void setMaxCapability(String maxCapability) {
        this.maxCapability = maxCapability;
    }

    public List<String> getRequiredTools() {
        return requiredTools;
    }

    public void setRequiredTools(List<String> requiredTools) {
        this.requiredTools = requiredTools;
    }

    public List<String> getKnowledgeCorpora() {
        return knowledgeCorpora;
    }

    public void setKnowledgeCorpora(List<String> knowledgeCorpora) {
        this.knowledgeCorpora = knowledgeCorpora;
    }

    public Boolean getEnabled() {
        return enabled;
    }

    public void setEnabled(Boolean enabled) {
        this.enabled = enabled;
    }
}
