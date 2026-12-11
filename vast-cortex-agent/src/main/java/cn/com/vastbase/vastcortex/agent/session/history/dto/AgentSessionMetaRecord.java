package cn.com.vastbase.vastcortex.agent.session.history.dto;

import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionConfig;

/**
 * 控制台会话元数据（UI 展示）。
 * {@code modelId} 可空：NULL = 跟随系统别名 {@code default}（当前选用）。
 * {@code agentId} 可空：NULL = 未绑定编排 Agent。
 */
public record AgentSessionMetaRecord(
        String sessionId,
        String title,
        String preview,
        String scenarioId,
        String modelId,
        String agentId,
        AgentDefinitionConfig configSnapshot,
        boolean pinned,
        long updatedAtEpochMs,
        long createdAtEpochMs,
        String source) {
}
