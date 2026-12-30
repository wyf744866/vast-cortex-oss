package cn.com.vastbase.vastcortex.usage;

import cn.com.vastbase.vastcortex.agent.usage.AgentRunAuditRecord;
import cn.com.vastbase.vastcortex.agent.usage.AgentRunAuditSink;
import cn.com.vastbase.vastcortex.auth.service.ApiKeyService;
import cn.com.vastbase.vastcortex.platform.usage.dto.AgentRunAuditWriteRequest;
import cn.com.vastbase.vastcortex.platform.usage.service.AgentRunAuditService;
import cn.com.vastbase.vastcortex.platform.usage.support.UsageAuditExecutors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 将 agent SPI 审计记录写入 platform。项目名在写入线程按 id 解析，不阻塞调用方。
 */
@Component
public class AgentRunAuditSinkImpl implements AgentRunAuditSink {

    private static final Logger logger = LoggerFactory.getLogger(AgentRunAuditSinkImpl.class);

    private final AgentRunAuditService auditService;
    private final ApiKeyService apiKeyService;
    private final UsageAuditExecutors executors;

    public AgentRunAuditSinkImpl(
            AgentRunAuditService auditService,
            ApiKeyService apiKeyService,
            UsageAuditExecutors executors) {
        this.auditService = auditService;
        this.apiKeyService = apiKeyService;
        this.executors = executors;
    }

    @Override
    public void record(AgentRunAuditRecord record) {
        if (record == null) {
            return;
        }
        try {
            AgentRunAuditWriteRequest request = toRequest(record);
            executors.execute(() -> {
                request.setApiKeyName(resolveKeyName(record));
                auditService.record(request);
            });
        } catch (RuntimeException e) {
            logger.warn("agent run audit sink failed, runId={}", record.getRunId(), e);
        }
    }

    private static AgentRunAuditWriteRequest toRequest(AgentRunAuditRecord record) {
        AgentRunAuditWriteRequest request = new AgentRunAuditWriteRequest();
        request.setRunId(record.getRunId());
        request.setSessionId(record.getSessionId());
        request.setSource(record.getSource());
        request.setAgentId(record.getAgentId());
        request.setAgentName(record.getAgentName());
        request.setUserId(record.getUserId());
        request.setEndUserId(record.getEndUserId());
        request.setApiKeyId(record.getApiKeyId());
        request.setApiKeyName(record.getApiKeyName());
        request.setSandboxMode(record.getSandboxMode());
        request.setStatus(record.getStatus());
        request.setErrorCode(record.getErrorCode());
        request.setToolCallCount(record.getToolCallCount());
        request.setToolSummary(record.getToolSummary());
        request.setPromptTokens(record.getPromptTokens());
        request.setCompletionTokens(record.getCompletionTokens());
        request.setTotalTokens(record.getTotalTokens());
        request.setLatencyMs(record.getLatencyMs());
        request.setStartedAt(record.getStartedAt());
        request.setFinishedAt(record.getFinishedAt());
        request.setTurnId(record.getTurnId());
        return request;
    }

    private String resolveKeyName(AgentRunAuditRecord record) {
        if (record.getApiKeyName() != null && !record.getApiKeyName().isBlank()) {
            return record.getApiKeyName();
        }
        if (record.getApiKeyId() == null || record.getApiKeyId().isBlank()) {
            return null;
        }
        try {
            return apiKeyService.findNameById(record.getApiKeyId());
        } catch (RuntimeException e) {
            logger.warn("api key name snapshot lookup failed, keyId={}", record.getApiKeyId());
            return null;
        }
    }
}
