package cn.com.vastbase.vastcortex.agent.access.agui;

import cn.com.vastbase.vastcortex.agent.access.PublicAgentAccessGuard;
import cn.com.vastbase.vastcortex.agent.access.PublicAgentIdentity;
import cn.com.vastbase.vastcortex.agent.access.session.PublicAgentTurnRecorder;
import cn.com.vastbase.vastcortex.agent.access.session.PublicStoreSessionKeyCodec;
import cn.com.vastbase.vastcortex.agent.context.RuntimeContextAssembler;
import cn.com.vastbase.vastcortex.agent.definition.dto.AgentDefinitionView;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionConfig;
import cn.com.vastbase.vastcortex.agent.definition.runtime.AgentRuntimeSurface;
import cn.com.vastbase.vastcortex.agent.definition.runtime.OrchestratedRunPreparer;
import cn.com.vastbase.vastcortex.agent.definition.runtime.PreparedRun;
import cn.com.vastbase.vastcortex.agent.definition.service.AgentDefinitionSnapshotService;
import cn.com.vastbase.vastcortex.agent.toolscope.activate.KnowledgeGroupActivator;
import cn.com.vastbase.vastcortex.agent.definition.turn.SessionTurnGuard;
import cn.com.vastbase.vastcortex.agent.session.history.model.AgentSessionSource;
import cn.com.vastbase.vastcortex.agent.session.history.model.SessionAgentBinding;
import cn.com.vastbase.vastcortex.agent.skill.load.SkillAutoLoader;
import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.agui.model.AguiMessage;
import io.agentscope.core.agui.model.RunAgentInput;
import io.agentscope.core.skill.SkillFilter;
import io.agentscope.core.tool.Toolkit;
import io.agentscope.harness.agent.HarnessAgent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PublicAguiRunServiceTest {

    private PublicAgentAccessGuard accessGuard;
    private PublicStoreSessionKeyCodec storeSessionKeyCodec;
    private PublicAgentTurnRecorder turnRecorder;
    private AgentDefinitionSnapshotService snapshotService;
    private OrchestratedRunPreparer preparer;
    private RuntimeContextAssembler assembler;
    private SessionTurnGuard sessionTurnGuard;
    private SkillAutoLoader skillAutoLoader;
    private KnowledgeGroupActivator knowledgeActivator;
    private AguiTurnRunner aguiTurnRunner;
    private PublicAguiRunService service;

    @BeforeEach
    void setUp() {
        accessGuard = mock(PublicAgentAccessGuard.class);
        storeSessionKeyCodec = new PublicStoreSessionKeyCodec();
        turnRecorder = mock(PublicAgentTurnRecorder.class);
        snapshotService = mock(AgentDefinitionSnapshotService.class);
        preparer = mock(OrchestratedRunPreparer.class);
        assembler = mock(RuntimeContextAssembler.class);
        sessionTurnGuard = mock(SessionTurnGuard.class);
        skillAutoLoader = mock(SkillAutoLoader.class);
        knowledgeActivator = mock(KnowledgeGroupActivator.class);
        when(knowledgeActivator.activate(any(), any(), any()))
                .thenAnswer(inv -> inv.getArgument(2));
        when(sessionTurnGuard.acquire(anyString())).thenReturn(() -> {
        });
        aguiTurnRunner = new AguiTurnRunner(sessionTurnGuard);
        service = new PublicAguiRunService(
                accessGuard,
                storeSessionKeyCodec,
                turnRecorder,
                snapshotService,
                preparer,
                assembler,
                knowledgeActivator,
                skillAutoLoader,
                aguiTurnRunner);
        when(accessGuard.requireCallable(anyString())).thenReturn(mock(AgentDefinitionView.class));
        when(assembler.composeAgentStateSlotId(anyString(), anyString(), anyString()))
                .thenReturn("slot");
        when(skillAutoLoader.ensureForIntent(any(), any(), any(), nullable(String.class)))
                .thenAnswer(invocation -> invocation.getArgument(2));
    }

    @Test
    void rejectsMissingThreadId() {
        PublicAgentIdentity identity = PublicAgentIdentity.fromApiKey("ak-1", "alice");
        RunAgentInput input = RunAgentInput.builder()
                .threadId("  ")
                .runId("r1")
                .messages(List.of(AguiMessage.userMessage("m1", "hi")))
                .build();

        assertThrows(
                VastCortexBadRequestException.class,
                () -> service.open(identity, "ops", input));
    }

    @Test
    void rejectsBoundThreadWithDifferentAgent() {
        PublicAgentIdentity identity = PublicAgentIdentity.fromApiKey("ak-1", "alice");
        AgentDefinitionConfig snapshot = AgentDefinitionConfig.of("p", "chat-1", true, List.of());
        when(turnRecorder.findBinding(identity, "t-1", AgentSessionSource.AGUI))
                .thenReturn(Optional.of(new SessionAgentBinding("ops", snapshot)));
        RunAgentInput input = RunAgentInput.builder()
                .threadId("t-1")
                .runId("r1")
                .messages(List.of(AguiMessage.userMessage("m1", "hi")))
                .build();

        VastCortexBadRequestException error = assertThrows(
                VastCortexBadRequestException.class,
                () -> service.open(identity, "other", input));
        assertEquals("agent_id cannot be changed for existing thread", error.getMessage());
        verify(preparer, never()).prepare(
                anyString(), anyString(), anyString(), any(), anyString(), any(), any());
    }

    @Test
    void rejectsNoUserAndNoResume() {
        PublicAgentIdentity identity = PublicAgentIdentity.fromApiKey("ak-1", "alice");
        when(turnRecorder.findBinding(identity, "t-1", AgentSessionSource.AGUI))
                .thenReturn(Optional.empty());
        when(snapshotService.freezeFromDefinition("ops"))
                .thenReturn(AgentDefinitionConfig.of("p", "chat-1", true, List.of()));
        RunAgentInput input = RunAgentInput.builder()
                .threadId("t-1")
                .runId("r1")
                .messages(List.of(AguiMessage.assistantMessage("m1", "hello")))
                .build();

        assertThrows(
                VastCortexBadRequestException.class,
                () -> service.open(identity, "ops", input));
        verify(sessionTurnGuard, never()).acquire(anyString());
    }

    @Test
    void rejectsUnsafeThreadId() {
        PublicAgentIdentity identity = PublicAgentIdentity.fromApiKey("ak-1", "alice");
        RunAgentInput input = RunAgentInput.builder()
                .threadId("bad\"id")
                .runId("r1")
                .messages(List.of(AguiMessage.userMessage("m1", "hi")))
                .build();

        assertThrows(
                VastCortexBadRequestException.class,
                () -> service.open(identity, "ops", input));
    }

    @Test
    void firstTurnFreezesAndPreparesPublicShell() {
        PublicAgentIdentity identity = PublicAgentIdentity.fromApiKey("ak-1", "alice");
        AgentDefinitionConfig snapshot = AgentDefinitionConfig.of("p", "chat-1", true, List.of());
        when(turnRecorder.findBinding(identity, "t-1", AgentSessionSource.AGUI))
                .thenReturn(Optional.empty());
        when(snapshotService.freezeFromDefinition("ops")).thenReturn(snapshot);
        HarnessAgent shell = mock(HarnessAgent.class);
        when(shell.getToolkit()).thenReturn(new Toolkit());
        RuntimeContext ctx = RuntimeContext.builder()
                .userId("alice")
                .sessionId("key-ak-1__t-1")
                .build();
        when(preparer.prepare(
                eq("key-ak-1"),
                eq("alice"),
                eq("t-1"),
                any(),
                eq("ops"),
                eq(snapshot),
                eq(AgentRuntimeSurface.PUBLIC)))
                .thenReturn(new PreparedRun(shell, ctx, SkillFilter.all(), snapshot));

        RunAgentInput input = RunAgentInput.builder()
                .threadId("t-1")
                .runId("r1")
                .messages(List.of(AguiMessage.userMessage("m1", "hi")))
                .build();

        PublicAguiRunOutcome outcome = service.open(identity, "ops", input);

        assertEquals("t-1", outcome.clientThreadId());
        assertEquals("key-ak-1__t-1", outcome.storeThreadId());
        verify(turnRecorder).bindAgentIfAbsent(
                identity, "t-1", "ops", snapshot, AgentSessionSource.AGUI);
        verify(turnRecorder).beginUserTurn(
                identity, "t-1", "hi", "chat-1", AgentSessionSource.AGUI);
        verify(preparer).prepare(
                eq("key-ak-1"),
                eq("alice"),
                eq("t-1"),
                any(),
                eq("ops"),
                eq(snapshot),
                eq(AgentRuntimeSurface.PUBLIC));
        verify(skillAutoLoader).ensureForIntent(eq(shell), any(), any(), eq("hi"));
    }

    @Test
    void takesLastUserWhenSystemComesFirst() {
        PublicAgentIdentity identity = PublicAgentIdentity.fromApiKey("ak-1", "alice");
        AgentDefinitionConfig snapshot = AgentDefinitionConfig.of("p", "chat-1", true, List.of());
        when(turnRecorder.findBinding(identity, "t-1", AgentSessionSource.AGUI))
                .thenReturn(Optional.empty());
        when(snapshotService.freezeFromDefinition("ops")).thenReturn(snapshot);
        HarnessAgent shell = mock(HarnessAgent.class);
        when(shell.getToolkit()).thenReturn(new Toolkit());
        RuntimeContext ctx = RuntimeContext.builder()
                .userId("alice")
                .sessionId("key-ak-1__t-1")
                .build();
        when(preparer.prepare(
                anyString(), anyString(), anyString(), any(), anyString(), any(), any()))
                .thenReturn(new PreparedRun(shell, ctx, SkillFilter.all(), snapshot));

        RunAgentInput input = RunAgentInput.builder()
                .threadId("t-1")
                .runId("r1")
                .messages(List.of(
                        AguiMessage.systemMessage("s1", "you are helpful"),
                        AguiMessage.userMessage("m1", "真实提问")))
                .build();

        service.open(identity, "ops", input);

        verify(turnRecorder).beginUserTurn(
                identity, "t-1", "真实提问", "chat-1", AgentSessionSource.AGUI);
        verify(skillAutoLoader).ensureForIntent(eq(shell), any(), any(), eq("真实提问"));
    }
}
