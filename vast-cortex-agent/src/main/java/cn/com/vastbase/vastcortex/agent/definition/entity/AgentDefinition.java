package cn.com.vastbase.vastcortex.agent.definition.entity;

import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionConfig;
import cn.com.vastbase.vastcortex.agent.typehandler.AgentDefinitionConfigTypeHandler;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.Instant;

/**
 * Agent 定义表行（{@code vc_agent_definition}）。{@code id} 即对外 {@code agent_id} / slug。
 */
@TableName(value = "vc_agent_definition", autoResultMap = true)
public class AgentDefinition {

    @TableId(type = IdType.INPUT)
    private String id;

    private String name;

    private String description;

    private Boolean enabled;

    @TableField(typeHandler = AgentDefinitionConfigTypeHandler.class)
    private AgentDefinitionConfig configJson;

    private String createdBy;

    private String updatedBy;

    private Instant createdAt;

    private Instant updatedAt;

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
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

    public AgentDefinitionConfig getConfigJson() {
        return configJson;
    }

    public void setConfigJson(AgentDefinitionConfig configJson) {
        this.configJson = configJson;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(String createdBy) {
        this.createdBy = createdBy;
    }

    public String getUpdatedBy() {
        return updatedBy;
    }

    public void setUpdatedBy(String updatedBy) {
        this.updatedBy = updatedBy;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
