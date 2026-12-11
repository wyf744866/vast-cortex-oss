package cn.com.vastbase.vastcortex.agent.access.session;

import cn.com.vastbase.vastcortex.agent.access.PublicAgentIdentity;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionConfig;
import cn.com.vastbase.vastcortex.agent.session.history.model.AgentSessionSource;
import cn.com.vastbase.vastcortex.agent.session.history.model.AgentToolStepSnapshot;
import cn.com.vastbase.vastcortex.agent.session.history.model.FinishReason;
import cn.com.vastbase.vastcortex.agent.session.history.model.SessionAgentBinding;
import cn.com.vastbase.vastcortex.agent.session.history.service.AgentSessionHistoryService;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * 对外会话落库：复用历史服务字段，写入 {@code source}/{@code agent_id}/{@code config_snapshot}
 * 与 user / assistant 消息。业务表 {@code session_id} 使用客户端 id。
 */
@Component
public class PublicAgentTurnRecorder {

    private final AgentSessionHistoryService historyService;

    public PublicAgentTurnRecorder(AgentSessionHistoryService historyService) {
        this.historyService = historyService;
    }

    /**
     * 开流 / 提交任务时：写 user 消息与会话行（含来源）。
     */
    public void beginUserTurn(
            PublicAgentIdentity identity,
            String clientSessionId,
            String message,
            String modelId,
            String source) {
        Objects.requireNonNull(identity, "identity");
        String resolvedSource = AgentSessionSource.requireKnown(source);
        historyService.beginTurn(
                identity.tenantId(),
                identity.userId(),
                clientSessionId,
                message,
                null,
                modelId,
                resolvedSource);
    }

    /**
     * 首轮绑定编排 Agent 与冻结快照；已绑定则忽略。
     */
    public void bindAgentIfAbsent(
            PublicAgentIdentity identity,
            String clientSessionId,
            String agentId,
            AgentDefinitionConfig snapshot,
            String source) {
        Objects.requireNonNull(identity, "identity");
        String resolvedSource = AgentSessionSource.requireKnown(source);
        historyService.bindAgentIfAbsent(
                identity.tenantId(),
                identity.userId(),
                clientSessionId,
                agentId,
                snapshot,
                resolvedSource);
    }

    /**
     * 按来源读取会话编排绑定；会话不存在或 source 不匹配返回 empty。
     */
    public Optional<SessionAgentBinding> findBinding(
            PublicAgentIdentity identity, String clientSessionId, String source) {
        Objects.requireNonNull(identity, "identity");
        String resolvedSource = AgentSessionSource.requireKnown(source);
        return historyService.findSessionAgentBinding(
                identity.tenantId(), identity.userId(), clientSessionId, resolvedSource);
    }

    /**
     * resume 受理后收口会话内 ASKING 消息。
     */
    public void resolveAskingMessages(PublicAgentIdentity identity, String clientSessionId) {
        Objects.requireNonNull(identity, "identity");
        historyService.resolveAskingMessages(
                identity.tenantId(), identity.userId(), clientSessionId);
    }

    /**
     * 终态写 assistant 消息。
     */
    public void finishAssistantTurn(
            PublicAgentIdentity identity,
            String clientSessionId,
            String content,
            String modelId,
            FinishReason finishReason,
            String errorCode,
            String errorMessage) {
        finishAssistantTurn(
                identity,
                clientSessionId,
                content,
                List.of(),
                modelId,
                finishReason,
                errorCode,
                errorMessage);
    }

    /**
     * 终态写 assistant 消息（可带工具步骤）。
     */
    public void finishAssistantTurn(
            PublicAgentIdentity identity,
            String clientSessionId,
            String content,
            List<AgentToolStepSnapshot> toolSteps,
            String modelId,
            FinishReason finishReason,
            String errorCode,
            String errorMessage) {
        finishAssistantTurn(
                identity,
                clientSessionId,
                content,
                toolSteps,
                modelId,
                finishReason,
                errorCode,
                errorMessage,
                false);
    }

    /**
     * 终态写 assistant；{@code resumeContinuation=true} 时回填最近一条，不新增气泡。
     */
    public void finishAssistantTurn(
            PublicAgentIdentity identity,
            String clientSessionId,
            String content,
            List<AgentToolStepSnapshot> toolSteps,
            String modelId,
            FinishReason finishReason,
            String errorCode,
            String errorMessage,
            boolean resumeContinuation) {
        Objects.requireNonNull(identity, "identity");
        List<AgentToolStepSnapshot> steps = toolSteps == null ? List.of() : toolSteps;
        if (resumeContinuation) {
            historyService.finishResumeTurn(
                    identity.tenantId(),
                    identity.userId(),
                    clientSessionId,
                    content,
                    null,
                    steps,
                    null,
                    modelId,
                    finishReason,
                    errorCode,
                    errorMessage);
            return;
        }
        historyService.finishTurn(
                identity.tenantId(),
                identity.userId(),
                clientSessionId,
                content,
                null,
                steps,
                null,
                modelId,
                finishReason,
                errorCode,
                errorMessage);
    }
}
