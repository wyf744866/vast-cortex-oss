package cn.com.vastbase.vastcortex.agent.session.history.dto;

import cn.com.vastbase.vastcortex.agent.session.history.model.AgentToolStepSnapshot;

import java.util.List;

/**
 * 控制台会话消息（UI 展示）。
 * <p>
 * {@code modelId} 仅 assistant 有意义：本轮实际使用的目录模型；跟随系统 {@code default} 时为 null。
 */
public record AgentSessionMessageRecord(
        long id,
        String role,
        String content,
        Integer thinkingMs,
        List<AgentToolStepSnapshot> toolSteps,
        String scenarioId,
        String modelId,
        String finishReason,
        String errorCode,
        String errorMessage,
        long createdAtEpochMs) {
}
