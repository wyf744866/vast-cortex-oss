package cn.com.vastbase.vastcortex.agent.definition.runtime;

import cn.com.vastbase.vastcortex.agent.assembly.BuiltinToolCatalog;
import cn.com.vastbase.vastcortex.agent.config.AgentProperties;
import cn.com.vastbase.vastcortex.agent.config.HarnessSharedRuntime;
import cn.com.vastbase.vastcortex.agent.context.RuntimeContextAssembler;
import cn.com.vastbase.vastcortex.agent.definition.entity.AgentDefinition;
import cn.com.vastbase.vastcortex.agent.definition.mapper.AgentDefinitionMapper;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionConfig;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentRuntimeConfig;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentSandboxConfig;
import cn.com.vastbase.vastcortex.agent.sandbox.runtime.AgentSandboxFilesystemFactory;
import cn.com.vastbase.vastcortex.agent.sandbox.probe.FakeDockerSandboxProbe;
import cn.com.vastbase.vastcortex.common.exception.VastCortexSandboxUnavailableException;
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

import java.nio.file.Path;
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

    @Test
    void prepareFailsWhenCachedDockerImageDisappears() {
        AgentDefinitionService definitionService = mock(AgentDefinitionService.class);
        RuntimeContextAssembler assembler = mock(RuntimeContextAssembler.class);
        AgentSnapshotContextApplier snapshotContextApplier = mock(AgentSnapshotContextApplier.class);
        AgentMcpBinder agentMcpBinder = mock(AgentMcpBinder.class);
        ChatGateway chatGateway = mock(ChatGateway.class);
        HarnessSharedRuntime sharedRuntime = mock(HarnessSharedRuntime.class);
        AgentDefinitionMapper mapper = mock(AgentDefinitionMapper.class);
        AgentProperties properties = new AgentProperties();
        properties.getSandbox().setEnabled(true);
        FakeDockerSandboxProbe probe = new FakeDockerSandboxProbe()
                .reachable(true)
                .withImage("vastcortex-agent-sandbox:3.13");
        AgentRuntimeRegistry registry = new AgentRuntimeRegistry(
                sharedRuntime,
                mapper,
                properties,
                new AgentSandboxFilesystemFactory(properties, probe));
        OrchestratedRunPreparer dockerPreparer = new OrchestratedRunPreparer(
                definitionService,
                assembler,
                snapshotContextApplier,
                agentMcpBinder,
                registry,
                chatGateway,
                properties);

        AgentDefinition row = new AgentDefinition();
        row.setId("ops");
        when(mapper.selectById("ops")).thenReturn(row);
        when(sharedRuntime.orchestratedWorkspace("ops")).thenReturn(Path.of("/tmp/ops"));
        HarnessAgent shell = mock(HarnessAgent.class);
        Toolkit toolkit = mock(Toolkit.class);
        when(shell.getToolkit()).thenReturn(toolkit);
        when(sharedRuntime.createOrchestrated(
                        anyString(),
                        anyString(),
                        any(Path.class),
                        any(AgentHarnessSpec.class),
                        any(AgentRuntimeSurface.class)))
                .thenReturn(shell);
        AgentDefinitionConfig snapshot = AgentDefinitionConfig.of(
                "p",
                "chat-1",
                true,
                List.of(),
                List.of(),
                BuiltinToolCatalog.readOnlyDefaults(),
                true,
                null,
                AgentRuntimeConfig.defaults(),
                AgentSandboxConfig.of("DOCKER", "vastcortex-agent-sandbox:3.13", "SESSION"));
        SkillFilter skillFilter = SkillFilter.all();
        RuntimeContext base = RuntimeContext.builder().userId("u").sessionId("s").build();
        RuntimeContext applied = RuntimeContext.builder(base)
                .put(SkillFilter.class, skillFilter)
                .build();
        when(assembler.assemble(eq("t"), eq("u"), eq("s"), any(), any(ChatModelSelection.class)))
                .thenReturn(base);
        when(snapshotContextApplier.apply(base, snapshot, "t")).thenReturn(applied);
        when(chatGateway.runtimeFor(any(ChatModelSelection.class))).thenReturn(Optional.empty());

        dockerPreparer.prepare("t", "u", "s", Map.of(), "ops", snapshot, AgentRuntimeSurface.CONSOLE);
        probe.withoutImage("vastcortex-agent-sandbox:3.13");

        assertThrows(
                VastCortexSandboxUnavailableException.class,
                () -> dockerPreparer.prepare(
                        "t", "u", "s", Map.of(), "ops", snapshot, AgentRuntimeSurface.CONSOLE));
    }
}
