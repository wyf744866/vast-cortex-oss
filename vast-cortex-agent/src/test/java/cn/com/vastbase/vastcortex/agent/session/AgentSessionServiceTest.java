package cn.com.vastbase.vastcortex.agent.session;

import cn.com.vastbase.vastcortex.agent.access.agui.AguiTurnRunner;
import cn.com.vastbase.vastcortex.agent.context.RuntimeContextAssembler;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionConfig;
import cn.com.vastbase.vastcortex.agent.definition.runtime.AgentRuntimeSurface;
import cn.com.vastbase.vastcortex.agent.definition.runtime.OrchestratedRunPreparer;
import cn.com.vastbase.vastcortex.agent.definition.runtime.PreparedRun;
import cn.com.vastbase.vastcortex.agent.mcp.AgentMcpBinder;
import cn.com.vastbase.vastcortex.agent.definition.service.AgentDefinitionService;
import cn.com.vastbase.vastcortex.agent.definition.service.AgentDefinitionSnapshotService;
import cn.com.vastbase.vastcortex.agent.toolscope.activate.KnowledgeGroupActivator;
import cn.com.vastbase.vastcortex.agent.definition.turn.SessionTurnGuard;
import cn.com.vastbase.vastcortex.agent.session.history.model.AgentSessionSource;
import cn.com.vastbase.vastcortex.agent.session.history.model.SessionAgentBinding;
import cn.com.vastbase.vastcortex.agent.session.history.service.AgentSessionHistoryService;
import cn.com.vastbase.vastcortex.agent.session.scenario.ScenarioSkillResolver;
import cn.com.vastbase.vastcortex.agent.skill.load.SkillAutoLoader;
import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import io.agentscope.core.tool.Toolkit;
import cn.com.vastbase.vastcortex.common.exception.VastCortexNotFoundException;
import cn.com.vastbase.vastcortex.llm.gateway.chat.ChatGateway;
import cn.com.vastbase.vastcortex.mcp.model.RemoteMcpEndpoint;
import cn.com.vastbase.vastcortex.mcp.service.RemoteMcpService;
import cn.com.vastbase.vastcortex.llm.service.ModelConfigService;
import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.agui.model.AguiResume;
import io.agentscope.core.skill.SkillFilter;
import io.agentscope.harness.agent.HarnessAgent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AgentSessionServiceTest {

    private HarnessAgent probeAgent;
    private RuntimeContextAssembler assembler;
    private ChatGateway chatGateway;
    private ScenarioSkillResolver scenarioSkillResolver;
    private SkillAutoLoader skillAutoLoader;
    private AgentSessionHistoryService historyService;
    private ModelConfigService modelConfigService;
    private AgentDefinitionService definitionService;
    private AgentDefinitionSnapshotService snapshotService;
    private SessionTurnGuard sessionTurnGuard;
    private OrchestratedRunPreparer orchestratedRunPreparer;
    private AgentMcpBinder agentMcpBinder;
    private RemoteMcpService remoteMcpService;
    private KnowledgeGroupActivator knowledgeActivator;
    private AguiTurnRunner aguiTurnRunner;
    private AgentSessionService service;

    @BeforeEach
    void setUp() {
        probeAgent = mock(HarnessAgent.class);
        assembler = mock(RuntimeContextAssembler.class);
        chatGateway = mock(ChatGateway.class);
        scenarioSkillResolver = mock(ScenarioSkillResolver.class);
        skillAutoLoader = mock(SkillAutoLoader.class);
        historyService = mock(AgentSessionHistoryService.class);
        modelConfigService = mock(ModelConfigService.class);
        definitionService = mock(AgentDefinitionService.class);
        snapshotService = mock(AgentDefinitionSnapshotService.class);
        sessionTurnGuard = mock(SessionTurnGuard.class);
        orchestratedRunPreparer = mock(OrchestratedRunPreparer.class);
        agentMcpBinder = mock(AgentMcpBinder.class);
        remoteMcpService = mock(RemoteMcpService.class);
        knowledgeActivator = mock(KnowledgeGroupActivator.class);
        when(knowledgeActivator.activate(any(), any(), any()))
                .thenAnswer(inv -> inv.getArgument(2));
        when(sessionTurnGuard.acquire(anyString())).thenReturn(() -> {
        });
        aguiTurnRunner = new AguiTurnRunner(sessionTurnGuard);
        service = new AgentSessionService(
                probeAgent,
                assembler,
                chatGateway,
                scenarioSkillResolver,
                skillAutoLoader,
                historyService,
                modelConfigService,
                definitionService,
                snapshotService,
                orchestratedRunPreparer,
                knowledgeActivator,
                agentMcpBinder,
                remoteMcpService,
                aguiTurnRunner);

        when(historyService.findSessionAgentBinding(anyString(), anyString(), anyString()))
                .thenReturn(Optional.empty());
        when(assembler.composeAgentStateSlotId(anyString(), anyString(), anyString())).thenReturn("slot");
        when(assembler.assemble(anyString(), anyString(), anyString(), any(), any()))
                .thenReturn(RuntimeContext.builder().userId("u").sessionId("s").build());
        when(scenarioSkillResolver.resolve(any())).thenReturn(SkillFilter.all());
        when(probeAgent.getToolkit()).thenReturn(new Toolkit());
        when(skillAutoLoader.ensureForScenario(any(), any(), any(), nullable(String.class)))
                .thenAnswer(invocation -> invocation.getArgument(2));
        when(skillAutoLoader.ensureForIntent(any(), any(), any(), nullable(String.class)))
                .thenAnswer(invocation -> invocation.getArgument(2));
        when(chatGateway.isEnabled()).thenReturn(true);
    }

    @Test
    void probePathUsesSingletonHarnessAndBeginsConsoleTurn() {
        doNothing().when(historyService)
                .beginTurn(anyString(), anyString(), anyString(), anyString(), any(), any(),
                        eq(AgentSessionSource.CONSOLE));

        AgentSessionTurnOutcome outcome = service.openTurn(request("hi", null, null, null));

        assertEquals("s1", outcome.sessionId());
        verify(orchestratedRunPreparer, never()).prepare(
                anyString(), anyString(), anyString(), any(), anyString(), any(), any());
        verify(historyService).beginTurn(
                eq("t"), eq("u"), eq("s1"), eq("hi"), isNull(), isNull(),
                eq(AgentSessionSource.CONSOLE));
    }

    @Test
    void orchestratedPathUsesRegistryAgent() {
        AgentDefinitionConfig snapshot = AgentDefinitionConfig.of("p", "chat-1", true, List.of());
        when(snapshotService.freezeFromDefinition("ops")).thenReturn(snapshot);
        HarnessAgent orchestrated = mock(HarnessAgent.class);
        when(orchestrated.getToolkit()).thenReturn(new Toolkit());
        RuntimeContext ctx = RuntimeContext.builder().userId("u").sessionId("s1").build();
        when(orchestratedRunPreparer.prepare(
                eq("t"), eq("u"), eq("s1"), any(), eq("ops"), eq(snapshot), eq(AgentRuntimeSurface.CONSOLE)))
                .thenReturn(new PreparedRun(orchestrated, ctx, SkillFilter.all(), snapshot));
        doNothing().when(historyService)
                .beginTurn(anyString(), anyString(), anyString(), anyString(), any(), any(),
                        eq(AgentSessionSource.CONSOLE));
        doNothing().when(historyService)
                .bindAgentIfAbsent(anyString(), anyString(), anyString(), anyString(), any());

        service.openTurn(request("hi", "ops", null, null));

        verify(orchestratedRunPreparer).prepare(
                eq("t"), eq("u"), eq("s1"), any(), eq("ops"), eq(snapshot), eq(AgentRuntimeSurface.CONSOLE));
        verify(skillAutoLoader).ensureForIntent(eq(orchestrated), any(), any(), eq("hi"));
        verify(historyService).bindAgentIfAbsent(anyString(), anyString(), eq("s1"), eq("ops"), eq(snapshot));
    }

    @Test
    void rejectsModelIdWithAgentId() {
        assertThrows(
                VastCortexBadRequestException.class,
                () -> service.openTurn(request("hi", "ops", null, "mdl-1")));
        verify(orchestratedRunPreparer, never()).prepare(
                anyString(), anyString(), anyString(), any(), anyString(), any(), any());
    }

    @Test
    void rejectsScenarioIdWithAgentId() {
        assertThrows(
                VastCortexBadRequestException.class,
                () -> service.openTurn(request("hi", "ops", "knowledge_qa", null)));
    }

    @Test
    void rejectsBindingAgentToExistingUnboundSession() {
        when(historyService.findSessionAgentBinding("t", "u", "s1"))
                .thenReturn(Optional.of(new SessionAgentBinding(null, null)));

        assertThrows(
                VastCortexBadRequestException.class,
                () -> service.openTurn(request("hi", "ops", null, null)));
    }

    @Test
    void boundSessionUsesSnapshotAndSkipsRebind() {
        AgentDefinitionConfig snapshot = AgentDefinitionConfig.of("p", "chat-1", true, List.of());
        when(historyService.findSessionAgentBinding("t", "u", "s1"))
                .thenReturn(Optional.of(new SessionAgentBinding("ops", snapshot)));
        HarnessAgent orchestrated = mock(HarnessAgent.class);
        when(orchestrated.getToolkit()).thenReturn(new Toolkit());
        RuntimeContext ctx = RuntimeContext.builder().userId("u").sessionId("s1").build();
        when(orchestratedRunPreparer.prepare(
                eq("t"), eq("u"), eq("s1"), any(), eq("ops"), eq(snapshot), eq(AgentRuntimeSurface.CONSOLE)))
                .thenReturn(new PreparedRun(orchestrated, ctx, SkillFilter.all(), snapshot));
        doNothing().when(historyService)
                .beginTurn(anyString(), anyString(), anyString(), anyString(), isNull(), eq("chat-1"),
                        eq(AgentSessionSource.CONSOLE));

        service.openTurn(request("hi", null, null, null));

        verify(historyService, never())
                .bindAgentIfAbsent(anyString(), anyString(), anyString(), anyString(), any());
        verify(orchestratedRunPreparer).prepare(
                eq("t"), eq("u"), eq("s1"), any(), eq("ops"), eq(snapshot), eq(AgentRuntimeSurface.CONSOLE));
        verify(skillAutoLoader).ensureForIntent(eq(orchestrated), any(), any(), eq("hi"));
    }

    @Test
    void boundSessionOfDeletedAgentDoesNotOpenTurn() {
        AgentDefinitionConfig snapshot = AgentDefinitionConfig.of("p", "chat-1", true, List.of());
        when(historyService.findSessionAgentBinding("t", "u", "s1"))
                .thenReturn(Optional.of(new SessionAgentBinding("ops", snapshot)));
        when(orchestratedRunPreparer.prepare(
                anyString(), anyString(), anyString(), any(), eq("ops"), eq(snapshot),
                eq(AgentRuntimeSurface.CONSOLE)))
                .thenThrow(new VastCortexNotFoundException("agent not found: ops"));

        assertThrows(
                VastCortexNotFoundException.class,
                () -> service.openTurn(request("hi", null, null, null)));

        verify(agentMcpBinder, never()).ensure(any());
        verify(remoteMcpService, never()).listEnabled();
    }

    @Test
    void sessionWithAgentIdDoesNotFallThroughToProbeWhenSnapshotMissing() {
        when(historyService.findSessionAgentBinding("t", "u", "s1"))
                .thenReturn(Optional.of(new SessionAgentBinding("ops", null)));
        doThrow(new VastCortexNotFoundException("agent not found: ops"))
                .when(definitionService).requireEnabled("ops");

        assertThrows(
                VastCortexNotFoundException.class,
                () -> service.openTurn(request("hi", null, null, null)));

        verify(agentMcpBinder, never()).ensure(any());
        verify(remoteMcpService, never()).listEnabled();
    }

    @Test
    void sessionWithAgentIdRejectsIncompleteSnapshot() {
        AgentDefinitionConfig snapshot = AgentDefinitionConfig.of("p", "", true, List.of());
        when(historyService.findSessionAgentBinding("t", "u", "s1"))
                .thenReturn(Optional.of(new SessionAgentBinding("ops", snapshot)));

        VastCortexBadRequestException error = assertThrows(
                VastCortexBadRequestException.class,
                () -> service.openTurn(request("hi", null, null, null)));

        assertEquals("agent session snapshot is missing", error.getMessage());
        verify(definitionService).requireEnabled("ops");
        verify(agentMcpBinder, never()).ensure(any());
        verify(remoteMcpService, never()).listEnabled();
    }

    @Test
    void probeBindsAllEnabledMcps() {
        when(remoteMcpService.listEnabled()).thenReturn(List.of(endpoint("db-a"), endpoint("db-b")));
        doNothing().when(historyService)
                .beginTurn(anyString(), anyString(), anyString(), anyString(), any(), any(),
                        eq(AgentSessionSource.CONSOLE));

        service.openTurn(request("hi", null, null, null));

        verify(agentMcpBinder).ensure(List.of("db-a", "db-b"));
    }

    @Test
    void resumeSkipsBeginUserTurn() {
        doNothing().when(historyService)
                .beginTurn(anyString(), anyString(), anyString(), anyString(), any(), any(),
                        eq(AgentSessionSource.CONSOLE));

        AgentSessionTurnRequest req = new AgentSessionTurnRequest(
                "t", "u", "s1", "r-1", null, List.of(),
                List.of(new AguiResume("intr-1", AguiResume.STATUS_RESOLVED, Map.of("approved", true))),
                null, null, null, Map.of());
        service.openTurn(req);

        // 覆盖 6/7 参重载，避免只验错签名导致假绿
        verify(historyService, never()).beginTurn(
                anyString(), anyString(), anyString(), anyString(), any(), any());
        verify(historyService, never()).beginTurn(
                anyString(), anyString(), anyString(), anyString(), any(), any(), anyString());
        verify(historyService).resolveAskingMessages("t", "u", "s1");
    }

    @Test
    void rejectsLegacyConfirmResults() {
        VastCortexBadRequestException error = assertThrows(
                VastCortexBadRequestException.class,
                () -> AgentSessionService.rejectLegacyConfirmResults(true));
        assertEquals("confirmResults is no longer supported; use resume[]", error.getMessage());
    }

    @Test
    void rejectsMissingRunId() {
        AgentSessionTurnRequest req = new AgentSessionTurnRequest(
                "t", "u", "s1", "  ", "hi", List.of(), List.of(), null, null, null, Map.of());
        assertThrows(VastCortexBadRequestException.class, () -> service.openTurn(req));
    }

    private static AgentSessionTurnRequest request(
            String message, String agentId, String scenarioId, String modelId) {
        return new AgentSessionTurnRequest(
                "t", "u", "s1", "r-1", message, List.of(), List.of(),
                agentId, scenarioId, modelId, Map.of());
    }

    private static RemoteMcpEndpoint endpoint(String name) {
        RemoteMcpEndpoint endpoint = new RemoteMcpEndpoint();
        endpoint.setName(name);
        endpoint.setEndpoint("http://127.0.0.1:9/mcp");
        endpoint.setProtocol("http");
        return endpoint;
    }
}
