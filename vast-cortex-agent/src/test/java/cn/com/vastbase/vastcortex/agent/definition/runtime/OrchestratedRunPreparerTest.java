package cn.com.vastbase.vastcortex.agent.definition.runtime;

import cn.com.vastbase.vastcortex.agent.context.RuntimeContextAssembler;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionConfig;
import cn.com.vastbase.vastcortex.agent.definition.service.AgentDefinitionService;
import cn.com.vastbase.vastcortex.agent.definition.turn.AgentSnapshotContextApplier;
import cn.com.vastbase.vastcortex.agent.mcp.AgentMcpBinder;
import cn.com.vastbase.vastcortex.common.exception.VastCortexNotFoundException;
import cn.com.vastbase.vastcortex.llm.gateway.chat.ChatGateway;
import cn.com.vastbase.vastcortex.llm.gateway.chat.ChatModelSelection;
import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.skill.SkillFilter;
import io.agentscope.core.tool.Toolkit;
import io.agentscope.harness.agent.HarnessAgent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OrchestratedRunPreparerTest {

    private AgentDefinitionService definitionService;
    private RuntimeContextAssembler assembler;
    private AgentSnapshotContextApplier snapshotContextApplier;
    private AgentMcpBinder agentMcpBinder;
    private AgentRuntimeRegistry agentRuntimeRegistry;
    private ChatGateway chatGateway;
    private OrchestratedRunPreparer preparer;

    @BeforeEach
    void setUp() {
        definitionService = mock(AgentDefinitionService.class);
        assembler = mock(RuntimeContextAssembler.class);
        snapshotContextApplier = mock(AgentSnapshotContextApplier.class);
        agentMcpBinder = mock(AgentMcpBinder.class);
        agentRuntimeRegistry = mock(AgentRuntimeRegistry.class);
        chatGateway = mock(ChatGateway.class);
        preparer = new OrchestratedRunPreparer(
                definitionService,
                assembler,
                snapshotContextApplier,
                agentMcpBinder,
                agentRuntimeRegistry,
                chatGateway);
    }

    @Test
    void prepareAssemblesContextAndSyncsShell() {
        AgentDefinitionConfig snapshot = AgentDefinitionConfig.of(
                "p", "chat-1", true, List.of(), List.of("mcp-a"));
        SkillFilter skillFilter = SkillFilter.all();
        RuntimeContext base = RuntimeContext.builder().userId("u").sessionId("s").build();
        RuntimeContext applied = RuntimeContext.builder(base)
                .put(SkillFilter.class, skillFilter)
                .build();
        HarnessAgent shell = mock(HarnessAgent.class);
        Toolkit toolkit = mock(Toolkit.class);
        when(shell.getToolkit()).thenReturn(toolkit);
        when(assembler.assemble(eq("t"), eq("u"), eq("s"), any(), any(ChatModelSelection.class)))
                .thenReturn(base);
        when(snapshotContextApplier.apply(base, snapshot, "t")).thenReturn(applied);
        when(agentRuntimeRegistry.get(
                        eq("ops"),
                        eq(AgentRuntimeSurface.PUBLIC),
                        eq(AgentHarnessSpec.from(snapshot))))
                .thenReturn(shell);
        when(chatGateway.runtimeFor(any(ChatModelSelection.class))).thenReturn(Optional.empty());

        PreparedRun prepared = preparer.prepare(
                "t", "u", "s", Map.of(), "ops", snapshot, AgentRuntimeSurface.PUBLIC);

        assertSame(shell, prepared.shell());
        assertSame(applied, prepared.runtimeContext());
        assertSame(skillFilter, prepared.skillFilter());
        assertSame(snapshot, prepared.snapshot());
        verify(definitionService).requireEnabled("ops");
        verify(agentMcpBinder).ensure(List.of("mcp-a"));
        verify(agentMcpBinder).syncShell(toolkit);
        verify(agentRuntimeRegistry).get(
                "ops", AgentRuntimeSurface.PUBLIC, AgentHarnessSpec.from(snapshot));
    }

    @Test
    void prepareFailsWhenAgentDisabled() {
        AgentDefinitionConfig snapshot = AgentDefinitionConfig.of("p", "chat-1", true, List.of());
        doThrow(new VastCortexNotFoundException("agent not found: ops"))
                .when(definitionService).requireEnabled("ops");

        assertThrows(
                VastCortexNotFoundException.class,
                () -> preparer.prepare(
                        "t", "u", "s", Map.of(), "ops", snapshot, AgentRuntimeSurface.CONSOLE));
    }
}
