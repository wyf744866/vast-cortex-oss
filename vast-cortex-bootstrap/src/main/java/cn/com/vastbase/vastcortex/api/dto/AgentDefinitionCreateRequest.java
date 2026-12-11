package cn.com.vastbase.vastcortex.api.dto;

import cn.com.vastbase.vastcortex.agent.definition.AgentDefinitionConstants;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionConfig;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 创建 Agent 定义入参；{@code agentId} 创建后不可改。
 */
@Schema(description = "创建 Agent 定义")
public class AgentDefinitionCreateRequest {

    @NotBlank
    @Size(min = AgentDefinitionConstants.AGENT_ID_MIN_LENGTH, max = AgentDefinitionConstants.AGENT_ID_MAX_LENGTH)
    @Schema(description = "对外 agentId / slug", requiredMode = Schema.RequiredMode.REQUIRED, example = "ops-assistant")
    private String agentId;

    @NotBlank
    @Size(max = AgentDefinitionConstants.AGENT_NAME_MAX_LENGTH)
    @Schema(description = "展示名", requiredMode = Schema.RequiredMode.REQUIRED)
    private String name;

    @Size(max = AgentDefinitionConstants.AGENT_DESCRIPTION_MAX_CHARS)
    @Schema(description = "说明；可空")
    private String description;

    @Schema(description = "是否启用；缺省 true")
    private Boolean enabled;

    @Valid
    @Schema(description = "配置；省略则用缺省（空提示词、跟随 default、allSkills=true、knowledges 为空）")
    private AgentDefinitionConfig config;

    public String getAgentId() {
        return agentId;
    }

    public void setAgentId(String agentId) {
        this.agentId = agentId;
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

    public Boolean getEnabled() {
        return enabled;
    }

    public void setEnabled(Boolean enabled) {
        this.enabled = enabled;
    }

    public AgentDefinitionConfig getConfig() {
        return config;
    }

    public void setConfig(AgentDefinitionConfig config) {
        this.config = config;
    }
}
