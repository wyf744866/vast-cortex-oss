package cn.com.vastbase.vastcortex.platform.usage.entity;

import cn.com.vastbase.vastcortex.common.typehandler.JsonbStringTypeHandler;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.Instant;

/**
 * Agent Run 审计行（{@code vc_agent_run_audit}）。{@code toolSummary} 只含工具名与成败次数。
 */
@TableName(value = "vc_agent_run_audit", autoResultMap = true)
public class AgentRunAudit {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String runId;

    private String sessionId;

    private String source;

    private String agentId;

    private String agentName;

    private String userId;

    private String endUserId;

    private String apiKeyId;

    private String apiKeyName;

    private String sandboxMode;

    private String status;

    /** HITL resume 成功后须把中断码写回 NULL，不能走默认 NOT_NULL 跳过。 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String errorCode;

    private Integer toolCallCount;

    @TableField(typeHandler = JsonbStringTypeHandler.class)
    private String toolSummary;

    private Integer promptTokens;

    private Integer completionTokens;

    private Integer totalTokens;

    private Integer latencyMs;

    private Instant startedAt;

    private Instant finishedAt;

    private String turnId;

    private Instant turnStartedAt;

    private Integer turnToolCallCount;

    @TableField(typeHandler = JsonbStringTypeHandler.class)
    private String turnToolSummary;

    /** 本轮未返回 usage 时须写回 NULL，不能让上一轮贡献残留。 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Integer turnPromptTokens;

    /** 本轮未返回 usage 时须写回 NULL，不能让上一轮贡献残留。 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Integer turnCompletionTokens;

    /** 本轮未返回 usage 时须写回 NULL，不能让上一轮贡献残留。 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Integer turnTotalTokens;

    private Instant createdAt;

    private Instant updatedAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getRunId() {
        return runId;
    }

    public void setRunId(String runId) {
        this.runId = runId;
    }

    public String getSessionId() {
        return sessionId;
    }

    public void setSessionId(String sessionId) {
        this.sessionId = sessionId;
    }

    public String getSource() {
        return source;
    }

    public void setSource(String source) {
        this.source = source;
    }

    public String getAgentId() {
        return agentId;
    }

    public void setAgentId(String agentId) {
        this.agentId = agentId;
    }

    public String getAgentName() {
        return agentName;
    }

    public void setAgentName(String agentName) {
        this.agentName = agentName;
    }

    public String getUserId() {
        return userId;
    }

    public void setUserId(String userId) {
        this.userId = userId;
    }

    public String getEndUserId() {
        return endUserId;
    }

    public void setEndUserId(String endUserId) {
        this.endUserId = endUserId;
    }

    public String getApiKeyId() {
        return apiKeyId;
    }

    public void setApiKeyId(String apiKeyId) {
        this.apiKeyId = apiKeyId;
    }

    public String getApiKeyName() {
        return apiKeyName;
    }

    public void setApiKeyName(String apiKeyName) {
        this.apiKeyName = apiKeyName;
    }

    public String getSandboxMode() {
        return sandboxMode;
    }

    public void setSandboxMode(String sandboxMode) {
        this.sandboxMode = sandboxMode;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getErrorCode() {
        return errorCode;
    }

    public void setErrorCode(String errorCode) {
        this.errorCode = errorCode;
    }

    public Integer getToolCallCount() {
        return toolCallCount;
    }

    public void setToolCallCount(Integer toolCallCount) {
        this.toolCallCount = toolCallCount;
    }

    public String getToolSummary() {
        return toolSummary;
    }

    public void setToolSummary(String toolSummary) {
        this.toolSummary = toolSummary;
    }

    public Integer getPromptTokens() {
        return promptTokens;
    }

    public void setPromptTokens(Integer promptTokens) {
        this.promptTokens = promptTokens;
    }

    public Integer getCompletionTokens() {
        return completionTokens;
    }

    public void setCompletionTokens(Integer completionTokens) {
        this.completionTokens = completionTokens;
    }

    public Integer getTotalTokens() {
        return totalTokens;
    }

    public void setTotalTokens(Integer totalTokens) {
        this.totalTokens = totalTokens;
    }

    public Integer getLatencyMs() {
        return latencyMs;
    }

    public void setLatencyMs(Integer latencyMs) {
        this.latencyMs = latencyMs;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public void setStartedAt(Instant startedAt) {
        this.startedAt = startedAt;
    }

    public Instant getFinishedAt() {
        return finishedAt;
    }

    public void setFinishedAt(Instant finishedAt) {
        this.finishedAt = finishedAt;
    }

    public String getTurnId() {
        return turnId;
    }

    public void setTurnId(String turnId) {
        this.turnId = turnId;
    }

    public Instant getTurnStartedAt() {
        return turnStartedAt;
    }

    public void setTurnStartedAt(Instant turnStartedAt) {
        this.turnStartedAt = turnStartedAt;
    }

    public Integer getTurnToolCallCount() {
        return turnToolCallCount;
    }

    public void setTurnToolCallCount(Integer turnToolCallCount) {
        this.turnToolCallCount = turnToolCallCount;
    }

    public String getTurnToolSummary() {
        return turnToolSummary;
    }

    public void setTurnToolSummary(String turnToolSummary) {
        this.turnToolSummary = turnToolSummary;
    }

    public Integer getTurnPromptTokens() {
        return turnPromptTokens;
    }

    public void setTurnPromptTokens(Integer turnPromptTokens) {
        this.turnPromptTokens = turnPromptTokens;
    }

    public Integer getTurnCompletionTokens() {
        return turnCompletionTokens;
    }

    public void setTurnCompletionTokens(Integer turnCompletionTokens) {
        this.turnCompletionTokens = turnCompletionTokens;
    }

    public Integer getTurnTotalTokens() {
        return turnTotalTokens;
    }

    public void setTurnTotalTokens(Integer turnTotalTokens) {
        this.turnTotalTokens = turnTotalTokens;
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
