package cn.com.vastbase.vastcortex.agent.session;

import io.agentscope.core.agui.model.AguiMessage;
import io.agentscope.core.agui.model.AguiResume;

import java.util.List;
import java.util.Map;

/**
 * 控制台会话一轮对话的业务入参（AG-UI 语义；不含 HTTP / SSE 细节）。
 */
public record AgentSessionTurnRequest(
        String tenantId,
        String userId,
        String sessionId,
        String runId,
        String message,
        List<AguiMessage> messages,
        List<AguiResume> resume,
        String agentId,
        String scenarioId,
        String modelId,
        Map<String, String> knowledgeHeaders) {

    public AgentSessionTurnRequest {
        knowledgeHeaders = knowledgeHeaders == null ? Map.of() : Map.copyOf(knowledgeHeaders);
        messages = messages == null ? List.of() : List.copyOf(messages);
        resume = resume == null ? List.of() : List.copyOf(resume);
    }
}
