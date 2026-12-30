package cn.com.vastbase.vastcortex.agent.usage;

import cn.com.vastbase.vastcortex.agent.definition.entity.AgentDefinition;
import cn.com.vastbase.vastcortex.agent.definition.mapper.AgentDefinitionMapper;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionConfig;
import cn.com.vastbase.vastcortex.common.exception.VastCortexErrorCode;
import cn.com.vastbase.vastcortex.common.exception.VastCortexException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexLLMUnavailableException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.agentscope.core.agent.Agent;
import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.event.ModelCallEndEvent;
import io.agentscope.core.event.ToolResultEndEvent;
import io.agentscope.core.message.ToolResultState;
import io.agentscope.core.middleware.ActingInput;
import io.agentscope.core.middleware.AgentInput;
import io.agentscope.core.middleware.ModelCallInput;
import io.agentscope.core.model.ChatUsage;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Flux;
import org.springframework.beans.factory.ObjectProvider;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 开流前失败补记与 token 空值口径。
 */
class UsageAuditMiddlewareTest {

    @Test
    void llmUnavailableRecordsFailedWithoutTokens() {
        List<AgentRunAuditRecord> rows = new ArrayList<>();
        AgentRunAuditSink sink = rows::add;
        AgentRunAuditSupport support = newSupport(sink);
        RuntimeContext ctx = RuntimeContext.builder().sessionId("s1").userId("u1").build();
        AgentRunAuditContext audit = support.bindConsoleProbe(ctx, "run-1", "s1", "u1");
        support.recordPreStreamFailure(audit, new VastCortexLLMUnavailableException());
        assertEquals(1, rows.size());
        assertEquals("FAILED", rows.get(0).getStatus());
        assertEquals("llm_unavailable", rows.get(0).getErrorCode());
        assertEquals("vast-cortex", rows.get(0).getAgentId());
        assertEquals("LOCAL", rows.get(0).getSandboxMode());
        assertNull(rows.get(0).getPromptTokens());
        assertNull(rows.get(0).getTotalTokens());
    }

    @Test
    void sandboxUnavailableRecordsFailed() {
        List<AgentRunAuditRecord> rows = new ArrayList<>();
        AgentRunAuditSink sink = rows::add;
        AgentRunAuditSupport support = newSupport(sink);
        AgentRunAuditContext audit = new AgentRunAuditContext();
        audit.setRunId("run-sb");
        audit.setSessionId("s1");
        audit.setSource("console");
        support.recordPreStreamFailure(
                audit, new VastCortexException(VastCortexErrorCode.SANDBOX_UNAVAILABLE));
        assertEquals("FAILED", rows.get(0).getStatus());
        assertEquals("sandbox_unavailable", rows.get(0).getErrorCode());
    }

    @Test
    void dockerSandboxUnavailableKeepsDockerModeBeforeHarness() throws Exception {
        List<AgentRunAuditRecord> rows = new ArrayList<>();
        AgentRunAuditSink sink = rows::add;
        AgentDefinitionMapper mapper = mock(AgentDefinitionMapper.class);
        AgentDefinition row = new AgentDefinition();
        row.setId("docker-agent");
        row.setName("Docker Agent");
        row.setConfigJson(new ObjectMapper().readValue(
                "{\"sandbox\":{\"mode\":\"DOCKER\"}}", AgentDefinitionConfig.class));
        when(mapper.selectById("docker-agent")).thenReturn(row);
        @SuppressWarnings("unchecked")
        ObjectProvider<AgentDefinitionMapper> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(mapper);
        AgentRunAuditSupport support = new AgentRunAuditSupport(sink, provider);

        AgentRunAuditContext audit = new AgentRunAuditContext();
        audit.setRunId("run-docker");
        audit.setSessionId("s1");
        audit.setSource("console");
        audit.setAgentId("docker-agent");
        support.recordPreStreamFailure(
                audit, new VastCortexException(VastCortexErrorCode.SANDBOX_UNAVAILABLE));

        assertEquals(1, rows.size());
        assertEquals("FAILED", rows.get(0).getStatus());
        assertEquals("sandbox_unavailable", rows.get(0).getErrorCode());
        assertEquals("DOCKER", rows.get(0).getSandboxMode());
    }

    @Test
    void modelAndToolEventsAreCountedOnceAcrossHooks() {
        List<AgentRunAuditRecord> rows = new ArrayList<>();
        AgentRunAuditSupport support = newSupport(rows::add);
        UsageAuditMiddleware middleware = new UsageAuditMiddleware(support);
        RuntimeContext ctx = RuntimeContext.builder().sessionId("s1").userId("u1").build();
        AgentRunAuditContext audit = support.bindConsoleProbe(ctx, "run-once", "s1", "u1");
        Agent agent = mock(Agent.class);
        ModelCallEndEvent modelEnd = new ModelCallEndEvent("reply-1", new ChatUsage(3, 4, 0.1d));
        ToolResultEndEvent toolEnd = new ToolResultEndEvent("reply-1", "call-1", "search", ToolResultState.SUCCESS);

        Flux.from(middleware.onModelCall(
                        agent,
                        ctx,
                        new ModelCallInput(List.of(), List.of(), null, null),
                        next -> Flux.just(modelEnd)))
                .blockLast();
        Flux.from(middleware.onActing(
                        agent,
                        ctx,
                        new ActingInput(List.of()),
                        next -> Flux.just(toolEnd)))
                .blockLast();
        Flux.from(middleware.onAgent(
                        agent,
                        ctx,
                        new AgentInput(List.of()),
                        next -> Flux.just(modelEnd, toolEnd)))
                .blockLast();

        assertEquals(1, rows.size());
        assertEquals(7, rows.get(0).getTotalTokens());
        assertEquals(1, rows.get(0).getToolCallCount());
        assertEquals("COMPLETED", rows.get(0).getStatus());
        assertEquals(audit.getRunId(), rows.get(0).getRunId());
    }

    @Test
    void normalToolFailureIsCountedOnce() {
        List<AgentRunAuditRecord> rows = new ArrayList<>();
        AgentRunAuditSupport support = newSupport(rows::add);
        UsageAuditMiddleware middleware = new UsageAuditMiddleware(support);
        RuntimeContext ctx = RuntimeContext.builder().sessionId("s1").userId("u1").build();
        support.bindConsoleProbe(ctx, "run-fail", "s1", "u1");
        Agent agent = mock(Agent.class);
        ToolResultEndEvent toolEnd = new ToolResultEndEvent(
                "reply-1", "call-fail", "search", ToolResultState.ERROR);

        Flux.from(middleware.onActing(
                        agent, ctx, new ActingInput(List.of()), next -> Flux.just(toolEnd)))
                .blockLast();
        Flux.from(middleware.onAgent(
                        agent, ctx, new AgentInput(List.of()), next -> Flux.just(toolEnd)))
                .blockLast();

        assertEquals(1, rows.size());
        assertEquals(1, rows.get(0).getToolCallCount());
        assertTrue(rows.get(0).getToolSummary().contains("\"failure\":1"));
    }

    @Test
    void userRejectedConfirmationIsCountedFromOnAgent() {
        assertOnAgentOnlyFailure("call-deny", "dangerous", ToolResultState.DENIED);
    }

    @Test
    void malformedToolArgumentsAreCountedFromOnAgent() {
        assertOnAgentOnlyFailure("call-bad", "search", ToolResultState.ERROR);
    }

    @Test
    void toolScopeOuterRejectionIsCountedFromOnAgent() {
        assertOnAgentOnlyFailure("call-scope", "shell", ToolResultState.ERROR);
    }

    private static void assertOnAgentOnlyFailure(String callId, String toolName, ToolResultState state) {
        List<AgentRunAuditRecord> rows = new ArrayList<>();
        AgentRunAuditSupport support = newSupport(rows::add);
        UsageAuditMiddleware middleware = new UsageAuditMiddleware(support);
        RuntimeContext ctx = RuntimeContext.builder().sessionId("s1").userId("u1").build();
        support.bindConsoleProbe(ctx, "run-" + callId, "s1", "u1");
        Agent agent = mock(Agent.class);
        ToolResultEndEvent toolEnd = new ToolResultEndEvent("reply-1", callId, toolName, state);

        Flux.from(middleware.onAgent(
                        agent, ctx, new AgentInput(List.of()), next -> Flux.just(toolEnd)))
                .blockLast();

        assertEquals(1, rows.size());
        assertEquals(1, rows.get(0).getToolCallCount());
        assertTrue(rows.get(0).getToolSummary().contains(toolName));
        assertTrue(rows.get(0).getToolSummary().contains("\"failure\":1"));
    }

    private static AgentRunAuditSupport newSupport(AgentRunAuditSink sink) {
        @SuppressWarnings("unchecked")
        ObjectProvider<AgentDefinitionMapper> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(null);
        return new AgentRunAuditSupport(sink, provider);
    }
}
