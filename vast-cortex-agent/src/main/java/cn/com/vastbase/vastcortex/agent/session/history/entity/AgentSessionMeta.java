package cn.com.vastbase.vastcortex.agent.session.history.entity;

import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionConfig;
import cn.com.vastbase.vastcortex.agent.typehandler.AgentDefinitionConfigTypeHandler;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.Instant;

/**
 * 会话元数据表行（vc_agent_session，复合主键 tenant_id + user_id + session_id）。
 * {@code @TableId} 仅满足 MP 元数据；真实主键为复合键，业务访问一律 Wrapper，勿用 xxById。
 * 展示 DTO {@link cn.com.vastbase.vastcortex.agent.session.history.dto.AgentSessionMetaRecord} 分离，转换在 Service。
 */
@TableName(value = "vc_agent_session", autoResultMap = true)
public class AgentSessionMeta {

    private String tenantId;

    private String userId;

    @TableId(type = IdType.INPUT)
    private String sessionId;

    private String title;

    private String preview;

    private String scenarioId;

    private String modelId;

    private String agentId;

    @TableField(typeHandler = AgentDefinitionConfigTypeHandler.class)
    private AgentDefinitionConfig configSnapshot;

    /** {@link cn.com.vastbase.vastcortex.agent.session.history.model.AgentSessionSource} */
    private String source;

    private boolean pinned;

    private Instant createdAt;

    private Instant updatedAt;

    public String getTenantId() {
        return tenantId;
    }

    public void setTenantId(String tenantId) {
        this.tenantId = tenantId;
    }

    public String getUserId() {
        return userId;
    }

    public void setUserId(String userId) {
        this.userId = userId;
    }

    public String getSessionId() {
        return sessionId;
    }

    public void setSessionId(String sessionId) {
        this.sessionId = sessionId;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getPreview() {
        return preview;
    }

    public void setPreview(String preview) {
        this.preview = preview;
    }

    public String getScenarioId() {
        return scenarioId;
    }

    public void setScenarioId(String scenarioId) {
        this.scenarioId = scenarioId;
    }

    public String getModelId() {
        return modelId;
    }

    public void setModelId(String modelId) {
        this.modelId = modelId;
    }

    public String getAgentId() {
        return agentId;
    }

    public void setAgentId(String agentId) {
        this.agentId = agentId;
    }

    public AgentDefinitionConfig getConfigSnapshot() {
        return configSnapshot;
    }

    public void setConfigSnapshot(AgentDefinitionConfig configSnapshot) {
        this.configSnapshot = configSnapshot;
    }

    public String getSource() {
        return source;
    }

    public void setSource(String source) {
        this.source = source;
    }

    public boolean isPinned() {
        return pinned;
    }

    public void setPinned(boolean pinned) {
        this.pinned = pinned;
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
