package cn.com.vastbase.vastcortex.agent.usage;

import cn.com.vastbase.vastcortex.agent.definition.AgentDefinitionConstants;
import cn.com.vastbase.vastcortex.agent.definition.entity.AgentDefinition;
import cn.com.vastbase.vastcortex.agent.definition.mapper.AgentDefinitionMapper;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionConfig;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentSandboxConfig;
import cn.com.vastbase.vastcortex.agent.session.history.model.AgentSessionSource;
import cn.com.vastbase.vastcortex.common.exception.VastCortexException;
import io.agentscope.core.agent.RuntimeContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.UUID;

/**
 * 入口装配审计上下文、开流前失败补记。写失败只 warn。
 * 不依赖 {@code AgentDefinitionService}，避免与 Harness 装配成环。
 */
@Component
public class AgentRunAuditSupport {

    private static final Logger logger = LoggerFactory.getLogger(AgentRunAuditSupport.class);

    private final AgentRunAuditSink sink;
    private final AgentDefinitionMapper definitionMapper;

    public AgentRunAuditSupport(
            @Autowired(required = false) AgentRunAuditSink sink,
            ObjectProvider<AgentDefinitionMapper> definitionMapper) {
        this.sink = sink;
        this.definitionMapper = definitionMapper.getIfAvailable();
    }

    public AgentRunAuditContext bindConsoleProbe(
            RuntimeContext runtimeContext, String runId, String sessionId, String userId) {
        AgentRunAuditContext context = base(runId, sessionId, AgentSessionSource.CONSOLE);
        context.setAgentId(AgentDefinitionConstants.PROBE_AGENT_ID);
        context.setAgentName(AgentDefinitionConstants.PROBE_AGENT_ID);
        context.setUserId(userId);
        context.setSandboxMode(AgentSandboxConfig.MODE_LOCAL);
        put(runtimeContext, context);
        return context;
    }

    public AgentRunAuditContext bindConsoleOrchestrated(
            RuntimeContext runtimeContext,
            String runId,
            String sessionId,
            String userId,
            String agentId,
            AgentDefinitionConfig snapshot) {
        return bindConsoleOrchestrated(
                runtimeContext, runId, sessionId, userId, agentId, null, snapshot);
    }

    public AgentRunAuditContext bindConsoleOrchestrated(
            RuntimeContext runtimeContext,
            String runId,
            String sessionId,
            String userId,
            String agentId,
            String agentName,
            AgentDefinitionConfig snapshot) {
        AgentRunAuditContext context = base(runId, sessionId, AgentSessionSource.CONSOLE);
        fillAgent(context, agentId, agentName, snapshot);
        context.setUserId(userId);
        put(runtimeContext, context);
        return context;
    }

    public AgentRunAuditContext bindPublic(
            RuntimeContext runtimeContext,
            String runId,
            String sessionId,
            String source,
            String agentId,
            AgentDefinitionConfig snapshot,
            String apiKeyId,
            String endUserId) {
        return bindPublic(
                runtimeContext, runId, sessionId, source, agentId, null, snapshot, apiKeyId, endUserId);
    }

    public AgentRunAuditContext bindPublic(
            RuntimeContext runtimeContext,
            String runId,
            String sessionId,
            String source,
            String agentId,
            String agentName,
            AgentDefinitionConfig snapshot,
            String apiKeyId,
            String endUserId) {
        AgentRunAuditContext context = base(runId, sessionId, source);
        fillAgent(context, agentId, agentName, snapshot);
        context.setApiKeyId(apiKeyId);
        context.setEndUserId(endUserId);
        put(runtimeContext, context);
        return context;
    }

    public void recordPreStreamFailure(AgentRunAuditContext context, RuntimeException error) {
        if (context == null) {
            return;
        }
        ensureSandboxMode(context);
        String code = "run_error";
        if (error instanceof VastCortexException vex) {
            code = vex.getErrorCode().name().toLowerCase();
        }
        submit(context, AgentRunAuditContext.STATUS_FAILED, code);
    }

    public void recordCanceled(AgentRunAuditContext context, String errorCode) {
        submit(context, AgentRunAuditContext.STATUS_CANCELED, errorCode);
    }

    public void submit(AgentRunAuditContext context, String status, String errorCode) {
        if (context == null || sink == null) {
            return;
        }
        ensureSandboxMode(context);
        boolean firstWrite = context.markSubmitted();
        if (!firstWrite
                && !AgentRunAuditContext.STATUS_COMPLETED.equals(status)
                && !AgentRunAuditContext.STATUS_FAILED.equals(status)
                && !AgentRunAuditContext.STATUS_CANCELED.equals(status)) {
            return;
        }
        try {
            Instant finished = Instant.now();
            AgentRunAuditRecord record = new AgentRunAuditRecord();
            record.setRunId(context.getRunId());
            record.setSessionId(context.getSessionId());
            record.setSource(context.getSource());
            record.setAgentId(context.getAgentId());
            record.setAgentName(context.getAgentName());
            record.setUserId(context.getUserId());
            record.setEndUserId(context.getEndUserId());
            record.setApiKeyId(context.getApiKeyId());
            record.setApiKeyName(context.getApiKeyName());
            if (record.getApiKeyId() != null && !record.getApiKeyId().isBlank()) {
                record.setRunId(AgentRunAuditIds.forPublicCall(
                        record.getApiKeyId(), record.getEndUserId(), context.getRunId()));
            }
            record.setSandboxMode(context.getSandboxMode());
            record.setStatus(status);
            record.setErrorCode(errorCode);
            record.setToolCallCount(context.toolCallCount());
            record.setToolSummary(context.toolSummaryJson());
            record.setPromptTokens(context.promptTokensOrNull());
            record.setCompletionTokens(context.completionTokensOrNull());
            record.setTotalTokens(context.totalTokensOrNull());
            Instant started = context.getStartedAt() == null ? finished : context.getStartedAt();
            record.setStartedAt(started);
            record.setFinishedAt(finished);
            record.setTurnId(context.getTurnId());
            record.setLatencyMs((int) Math.max(0L, finished.toEpochMilli() - started.toEpochMilli()));
            sink.record(record);
        } catch (RuntimeException e) {
            logger.warn("agent run audit submit failed, runId={}", context.getRunId(), e);
        }
    }

    /**
     * 定义展示名快照；查不到时回落 {@code agentId}。
     */
    public String snapshotName(String agentId) {
        return resolveAgentName(agentId, null);
    }

    /**
     * 定义沙盒模式快照；查不到时回落 {@code LOCAL}。
     */
    public String snapshotSandboxMode(String agentId) {
        return resolveSandboxMode(agentId);
    }

    public AgentRunAuditContext contextOf(RuntimeContext runtimeContext) {
        if (runtimeContext == null) {
            return null;
        }
        return runtimeContext.get(AgentRunAuditContext.class);
    }

    private AgentRunAuditContext base(String runId, String sessionId, String source) {
        AgentRunAuditContext context = new AgentRunAuditContext();
        context.setRunId(runId);
        context.setSessionId(sessionId);
        context.setSource(source);
        context.setStartedAt(Instant.now());
        context.setTurnId(UUID.randomUUID().toString());
        return context;
    }

    private void fillAgent(
            AgentRunAuditContext context,
            String agentId,
            String agentName,
            AgentDefinitionConfig snapshot) {
        context.setAgentId(agentId);
        context.setAgentName(resolveAgentName(agentId, agentName));
        String mode = AgentSandboxConfig.MODE_LOCAL;
        if (snapshot != null && snapshot.sandbox() != null && snapshot.sandbox().mode() != null) {
            mode = snapshot.sandbox().mode();
        }
        context.setSandboxMode(mode);
    }

    private String resolveAgentName(String agentId, String agentName) {
        if (agentName != null && !agentName.isBlank()) {
            return agentName.trim();
        }
        if (definitionMapper != null && agentId != null && !agentId.isBlank()) {
            try {
                AgentDefinition row = definitionMapper.selectById(agentId.trim());
                if (row != null && row.getName() != null && !row.getName().isBlank()) {
                    return row.getName().trim();
                }
            } catch (RuntimeException e) {
                logger.warn("agent name snapshot lookup failed, agentId={}", agentId, e);
            }
        }
        return agentId;
    }

    private void ensureSandboxMode(AgentRunAuditContext context) {
        if (context.getSandboxMode() != null && !context.getSandboxMode().isBlank()) {
            return;
        }
        context.setSandboxMode(resolveSandboxMode(context.getAgentId()));
    }

    private String resolveSandboxMode(String agentId) {
        if (agentId == null
                || agentId.isBlank()
                || AgentDefinitionConstants.PROBE_AGENT_ID.equals(agentId.trim())) {
            return AgentSandboxConfig.MODE_LOCAL;
        }
        if (definitionMapper != null) {
            try {
                AgentDefinition row = definitionMapper.selectById(agentId.trim());
                if (row != null
                        && row.getConfigJson() != null
                        && row.getConfigJson().sandbox() != null
                        && row.getConfigJson().sandbox().mode() != null
                        && !row.getConfigJson().sandbox().mode().isBlank()) {
                    return row.getConfigJson().sandbox().mode().trim();
                }
            } catch (RuntimeException e) {
                logger.warn("agent sandbox snapshot lookup failed, agentId={}", agentId, e);
            }
        }
        return AgentSandboxConfig.MODE_LOCAL;
    }

    private static void put(RuntimeContext runtimeContext, AgentRunAuditContext context) {
        if (runtimeContext != null) {
            runtimeContext.put(AgentRunAuditContext.class, context);
        }
    }
}
