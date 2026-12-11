package cn.com.vastbase.vastcortex.api.dto;

import cn.com.vastbase.vastcortex.agent.definition.AgentDefinitionConstants;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionConfig;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;

/**
 * 更新 Agent 定义入参；省略字段保留原值，不可改 {@code agentId}。
 * 仅改启停时传 {@code enabled} 即可。
 */
@Schema(description = "更新 Agent 定义（省略字段保留原值；不可改 agentId）")
public class AgentDefinitionUpdateRequest {

    @Size(max = AgentDefinitionConstants.AGENT_NAME_MAX_LENGTH)
    @Schema(description = "展示名；省略不改")
    private String name;

    @Size(max = AgentDefinitionConstants.AGENT_DESCRIPTION_MAX_CHARS)
    @Schema(description = "说明；省略不改")
    private String description;

    @Schema(description = "是否启用；省略不改")
    private Boolean enabled;

    @Valid
    @Schema(description = "整份替换配置（含 knowledges）；省略则不改配置")
    private AgentDefinitionConfig config;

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
