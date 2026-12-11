package cn.com.vastbase.vastcortex.agent.session.history.entity;

import cn.com.vastbase.vastcortex.agent.session.history.dto.AgentSessionMessageRecord;
import cn.com.vastbase.vastcortex.agent.session.history.model.AgentToolStepSnapshot;
import cn.com.vastbase.vastcortex.agent.typehandler.AgentToolStepListTypeHandler;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.Instant;
import java.util.List;

/**
 * 会话消息表行（vc_agent_message）。id 为库侧 BIGSERIAL 自增（{@code IdType.AUTO}，insert 后回填）；
 * tool_steps 走 JSONB TypeHandler。展示 DTO {@link AgentSessionMessageRecord} 分离，转换在 Service。
 */
@TableName(value = "vc_agent_message", autoResultMap = true)
public class AgentSessionMessage {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String tenantId;

    private String userId;

    private String sessionId;

    private String role;

    private String content;

    private Integer thinkingMs;

    @TableField(typeHandler = AgentToolStepListTypeHandler.class)
    private List<AgentToolStepSnapshot> toolSteps;

    private String scenarioId;

    private String modelId;

    private String finishReason;

    private String errorCode;

    private String errorMessage;

    private Instant createdAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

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

    public String getRole() {
        return role;
    }

    public void setRole(String role) {
        this.role = role;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public Integer getThinkingMs() {
        return thinkingMs;
    }

    public void setThinkingMs(Integer thinkingMs) {
        this.thinkingMs = thinkingMs;
    }

    public List<AgentToolStepSnapshot> getToolSteps() {
        return toolSteps;
    }

    public void setToolSteps(List<AgentToolStepSnapshot> toolSteps) {
        this.toolSteps = toolSteps;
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

    public String getFinishReason() {
        return finishReason;
    }

    public void setFinishReason(String finishReason) {
        this.finishReason = finishReason;
    }

    public String getErrorCode() {
        return errorCode;
    }

    public void setErrorCode(String errorCode) {
        this.errorCode = errorCode;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
