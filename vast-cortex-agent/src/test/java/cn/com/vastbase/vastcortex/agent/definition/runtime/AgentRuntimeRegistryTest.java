package cn.com.vastbase.vastcortex.agent.definition.runtime;

import cn.com.vastbase.vastcortex.agent.assembly.BuiltinToolCatalog;
import cn.com.vastbase.vastcortex.agent.config.AgentProperties;
import cn.com.vastbase.vastcortex.agent.config.HarnessSharedRuntime;
import cn.com.vastbase.vastcortex.agent.sandbox.runtime.AgentSandboxFilesystemFactory;
import cn.com.vastbase.vastcortex.agent.sandbox.probe.FakeDockerSandboxProbe;
import cn.com.vastbase.vastcortex.common.exception.VastCortexSandboxUnavailableException;
import cn.com.vastbase.vastcortex.agent.definition.AgentDefinitionConstants;
import cn.com.vastbase.vastcortex.agent.definition.entity.AgentDefinition;
import cn.com.vastbase.vastcortex.agent.definition.mapper.AgentDefinitionMapper;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionConfig;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentRuntimeConfig;
import cn.com.vastbase.vastcortex.common.exception.VastCortexNotFoundException;
import io.agentscope.harness.agent.HarnessAgent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AgentRuntimeRegistryTest {

    @TempDir
    Path tempDir;

    private HarnessSharedRuntime sharedRuntime;
    private AgentDefinitionMapper mapper;
    private AgentRuntimeRegistry registry;
    private Path opsWorkspace;

    @BeforeEach
    void setUp() {
        sharedRuntime = mock(HarnessSharedRuntime.class);
        mapper = mock(AgentDefinitionMapper.class);
        registry = new AgentRuntimeRegistry(sharedRuntime, mapper);
        opsWorkspace = tempDir.resolve(AgentDefinitionConstants.WORKSPACE_AGENTS_DIR).resolve("ops-assistant");
        when(sharedRuntime.orchestratedWorkspace("ops-assistant")).thenReturn(opsWorkspace);
        when(sharedRuntime.orchestratedWorkspace("a")).thenReturn(
                tempDir.resolve(AgentDefinitionConstants.WORKSPACE_AGENTS_DIR).resolve("a"));
        when(sharedRuntime.orchestratedWorkspace("b")).thenReturn(
                tempDir.resolve(AgentDefinitionConstants.WORKSPACE_AGENTS_DIR).resolve("b"));
        when(sharedRuntime.createOrchestrated(
                        anyString(),
                        anyString(),
                        any(Path.class),
                        any(AgentHarnessSpec.class),
                        any(AgentRuntimeSurface.class)))
                .thenAnswer(invocation -> mock(HarnessAgent.class));
    }

    @Test
    void getCachesSameInstanceAndUsesAgentWorkspace() {
        when(mapper.selectById("ops-assistant")).thenReturn(definition("ops-assistant", null));

        HarnessAgent first = registry.get("ops-assistant");
        HarnessAgent second = registry.get("ops-assistant");

        assertSame(first, second);
        verify(sharedRuntime, times(1)).orchestratedWorkspace("ops-assistant");
        verify(sharedRuntime, times(1)).createOrchestrated(
                eq("ops-assistant"),
                eq(AgentDefinitionConstants.DEFAULT_SYS_PROMPT),
                eq(opsWorkspace),
                eq(AgentHarnessSpec.from(null)),
                eq(AgentRuntimeSurface.CONSOLE));
        assertTrue(registry.isCached("ops-assistant"));
    }

    @Test
    void sandboxModeChangeDoesNotReuseOldShell() {
        when(mapper.selectById("ops-assistant")).thenReturn(definition("ops-assistant", null));
        AgentHarnessSpec local = AgentHarnessSpec.of(
                BuiltinToolCatalog.readOnlyDefaults(),
                false,
                AgentRuntimeConfig.defaults());
        AgentHarnessSpec docker = AgentHarnessSpec.of(
                BuiltinToolCatalog.readOnlyDefaults(),
                false,
                AgentRuntimeConfig.defaults(),
                "DOCKER",
                "vastcortex-agent-sandbox:3.13",
                "USER");

        HarnessAgent first = registry.get("ops-assistant", AgentRuntimeSurface.CONSOLE, local);
        HarnessAgent second = registry.get("ops-assistant", AgentRuntimeSurface.CONSOLE, docker);

        assertNotSame(first, second);
        assertEquals(2, registry.cachedShellCount("ops-assistant", AgentRuntimeSurface.CONSOLE));
        assertTrue(registry.isCached("ops-assistant", AgentRuntimeSurface.CONSOLE, local));
        assertTrue(registry.isCached("ops-assistant", AgentRuntimeSurface.CONSOLE, docker));
    }

    @Test
    void cachedDockerShellRechecksLocalImageOnNextGet() {
        when(mapper.selectById("ops-assistant")).thenReturn(definition("ops-assistant", null));
        AgentProperties properties = enabledSandboxProperties();
        FakeDockerSandboxProbe probe = new FakeDockerSandboxProbe()
                .reachable(true)
                .withImage("vastcortex-agent-sandbox:3.13");
        AgentRuntimeRegistry dockerRegistry = new AgentRuntimeRegistry(
                sharedRuntime,
                mapper,
                properties,
                new AgentSandboxFilesystemFactory(properties, probe));
        AgentHarnessSpec docker = dockerSpec();

        dockerRegistry.get("ops-assistant", AgentRuntimeSurface.CONSOLE, docker);
        probe.withoutImage("vastcortex-agent-sandbox:3.13");

        VastCortexSandboxUnavailableException thrown = assertThrows(
                VastCortexSandboxUnavailableException.class,
                () -> dockerRegistry.get("ops-assistant", AgentRuntimeSurface.CONSOLE, docker));
        assertTrue(thrown.getMessage().contains("not loaded locally"));
        assertTrue(dockerRegistry.isCached("ops-assistant", AgentRuntimeSurface.CONSOLE, docker));
    }

    @Test
    void cachedDockerShellRechecksDaemonOnNextGet() {
        when(mapper.selectById("ops-assistant")).thenReturn(definition("ops-assistant", null));
        AgentProperties properties = enabledSandboxProperties();
        FakeDockerSandboxProbe probe = new FakeDockerSandboxProbe()
                .reachable(true)
                .withImage("vastcortex-agent-sandbox:3.13");
        AgentRuntimeRegistry dockerRegistry = new AgentRuntimeRegistry(
                sharedRuntime,
                mapper,
                properties,
                new AgentSandboxFilesystemFactory(properties, probe));
        AgentHarnessSpec docker = dockerSpec();

        dockerRegistry.get("ops-assistant", AgentRuntimeSurface.CONSOLE, docker);
        probe.reachable(false);

        assertThrows(
                VastCortexSandboxUnavailableException.class,
                () -> dockerRegistry.get("ops-assistant", AgentRuntimeSurface.CONSOLE, docker));
    }

    @Test
    void getPublicSurfaceIsSeparateFromConsole() {
        when(mapper.selectById("ops-assistant")).thenReturn(definition("ops-assistant", null));

        HarnessAgent console = registry.get("ops-assistant", AgentRuntimeSurface.CONSOLE);
        HarnessAgent pub = registry.get("ops-assistant", AgentRuntimeSurface.PUBLIC);

        assertNotSame(console, pub);
        verify(sharedRuntime).createOrchestrated(
                eq("ops-assistant"),
                anyString(),
                eq(opsWorkspace),
                any(AgentHarnessSpec.class),
                eq(AgentRuntimeSurface.CONSOLE));
        verify(sharedRuntime).createOrchestrated(
                eq("ops-assistant"),
                anyString(),
                eq(opsWorkspace),
                any(AgentHarnessSpec.class),
                eq(AgentRuntimeSurface.PUBLIC));
        assertTrue(registry.isCached("ops-assistant", AgentRuntimeSurface.CONSOLE));
        assertTrue(registry.isCached("ops-assistant", AgentRuntimeSurface.PUBLIC));
    }

    @Test
    void getUsesDefinitionSysPrompt() {
        when(mapper.selectById("ops-assistant")).thenReturn(
                definition("ops-assistant", AgentDefinitionConfig.of("custom prompt", "", true, List.of())));

        registry.get("ops-assistant");

        verify(sharedRuntime).createOrchestrated(
                eq("ops-assistant"),
                eq("custom prompt"),
                eq(opsWorkspace),
                eq(AgentHarnessSpec.from(AgentDefinitionConfig.of("custom prompt", "", true, List.of()))),
                eq(AgentRuntimeSurface.CONSOLE));
    }

    @Test
    void getWithHarnessSpecIsolatesDifferentSnapshots() {
        when(mapper.selectById("ops-assistant")).thenReturn(definition("ops-assistant", null));
        AgentHarnessSpec a = AgentHarnessSpec.of(
                BuiltinToolCatalog.readOnlyDefaults(),
                false,
                AgentRuntimeConfig.of(10, 2, null, null));
        AgentHarnessSpec b = AgentHarnessSpec.of(
                BuiltinToolCatalog.readOnlyDefaults(),
                false,
                AgentRuntimeConfig.of(20, 2, null, null));

        HarnessAgent first = registry.get("ops-assistant", AgentRuntimeSurface.CONSOLE, a);
        HarnessAgent second = registry.get("ops-assistant", AgentRuntimeSurface.CONSOLE, b);

        assertNotSame(first, second);
        assertEquals(2, registry.cachedShellCount("ops-assistant", AgentRuntimeSurface.CONSOLE));
        assertTrue(registry.isCached("ops-assistant", AgentRuntimeSurface.CONSOLE, a));
        assertTrue(registry.isCached("ops-assistant", AgentRuntimeSurface.CONSOLE, b));
    }

    @Test
    void lruEvictsOldestShellBeyondLimit() {
        when(mapper.selectById("ops-assistant")).thenReturn(definition("ops-assistant", null));
        AgentHarnessSpec[] specs = new AgentHarnessSpec[5];
        HarnessAgent[] agents = new HarnessAgent[5];
        for (int i = 0; i < 5; i++) {
            specs[i] = AgentHarnessSpec.of(
                    BuiltinToolCatalog.readOnlyDefaults(),
                    false,
                    AgentRuntimeConfig.of(10 + i, 2, null, null));
            agents[i] = registry.get("ops-assistant", AgentRuntimeSurface.CONSOLE, specs[i]);
        }

        assertEquals(
                AgentDefinitionConstants.RUNTIME_SHELLS_PER_SURFACE_MAX,
                registry.cachedShellCount("ops-assistant", AgentRuntimeSurface.CONSOLE));
        assertFalse(registry.isCached("ops-assistant", AgentRuntimeSurface.CONSOLE, specs[0]));
        verify(agents[0]).close();
        assertTrue(registry.isCached("ops-assistant", AgentRuntimeSurface.CONSOLE, specs[4]));
    }

    @Test
    void reloadEvictsBothSurfacesAndNextGetCreatesFresh() {
        when(mapper.selectById("ops-assistant")).thenReturn(definition("ops-assistant", null));
        HarnessAgent console = registry.get("ops-assistant", AgentRuntimeSurface.CONSOLE);
        HarnessAgent pub = registry.get("ops-assistant", AgentRuntimeSurface.PUBLIC);

        registry.reload("ops-assistant");

        assertFalse(registry.isCached("ops-assistant", AgentRuntimeSurface.CONSOLE));
        assertFalse(registry.isCached("ops-assistant", AgentRuntimeSurface.PUBLIC));
        verify(console).close();
        verify(pub).close();

        HarnessAgent second = registry.get("ops-assistant");
        assertNotSame(console, second);
        verify(sharedRuntime, times(2)).createOrchestrated(
                eq("ops-assistant"),
                anyString(),
                eq(opsWorkspace),
                any(AgentHarnessSpec.class),
                eq(AgentRuntimeSurface.CONSOLE));
    }

    @Test
    void missingDefinitionDoesNotCreateShell() {
        when(mapper.selectById("ops-assistant")).thenReturn(null);

        assertThrows(VastCortexNotFoundException.class, () -> registry.get("ops-assistant"));

        verify(sharedRuntime, never()).createOrchestrated(
                anyString(),
                anyString(),
                any(Path.class),
                any(AgentHarnessSpec.class),
                any(AgentRuntimeSurface.class));
        assertFalse(registry.isCached("ops-assistant"));
    }

    @Test
    void createRechecksDefinitionAndSkipsBuildWhenGone() {
        // requireDefinition 命中后，建壳前复查行已删 → 不调 createOrchestrated
        when(mapper.selectById("ops-assistant"))
                .thenReturn(definition("ops-assistant", null))
                .thenReturn(null);

        assertThrows(VastCortexNotFoundException.class, () -> registry.get("ops-assistant"));

        verify(sharedRuntime, never()).createOrchestrated(
                anyString(),
                anyString(),
                any(Path.class),
                any(AgentHarnessSpec.class),
                any(AgentRuntimeSurface.class));
        assertFalse(registry.isCached("ops-assistant"));
    }

    @Test
    void getDropsStaleShellWhenDefinitionIsGone() {
        when(mapper.selectById("ops-assistant")).thenReturn(definition("ops-assistant", null));
        HarnessAgent first = registry.get("ops-assistant");
        when(mapper.selectById("ops-assistant")).thenReturn(null);

        assertThrows(VastCortexNotFoundException.class, () -> registry.get("ops-assistant"));

        verify(first).close();
        assertFalse(registry.isCached("ops-assistant"));
    }

    @Test
    void reloadDuringCreateDropsOrphanedShellAndRetries() {
        when(mapper.selectById("ops-assistant")).thenReturn(definition("ops-assistant", null));
        AtomicInteger creates = new AtomicInteger();
        when(sharedRuntime.createOrchestrated(
                        anyString(),
                        anyString(),
                        any(Path.class),
                        any(AgentHarnessSpec.class),
                        any(AgentRuntimeSurface.class)))
                .thenAnswer(invocation -> {
                    HarnessAgent agent = mock(HarnessAgent.class);
                    // 仅第一次建壳窗口内模拟 reload，产生脱管壳
                    if (creates.getAndIncrement() == 0) {
                        registry.reload("ops-assistant");
                    }
                    return agent;
                });

        HarnessAgent shell = registry.get("ops-assistant");

        assertTrue(registry.isCached("ops-assistant"));
        assertSame(shell, registry.get("ops-assistant"));
        // 第一次建壳的孤儿被关掉；第二次装入成功后缓存命中，共 create 两次
        verify(sharedRuntime, times(2)).createOrchestrated(
                eq("ops-assistant"),
                anyString(),
                eq(opsWorkspace),
                any(AgentHarnessSpec.class),
                eq(AgentRuntimeSurface.CONSOLE));
        verify(shell, never()).close();
    }

    @Test
    void discardClosesShellAndDeletesWorkspace() throws Exception {
        when(mapper.selectById("ops-assistant")).thenReturn(definition("ops-assistant", null));
        HarnessAgent first = registry.get("ops-assistant");
        Files.createDirectories(opsWorkspace);
        Files.writeString(opsWorkspace.resolve("AGENTS.md"), "x");

        registry.discard("ops-assistant");

        verify(first).close();
        assertFalse(registry.isCached("ops-assistant"));
        assertFalse(Files.exists(opsWorkspace));
    }

    @Test
    void destroyClosesCachedAgents() {
        when(mapper.selectById("a")).thenReturn(definition("a", null));
        when(mapper.selectById("b")).thenReturn(definition("b", null));
        HarnessAgent agentA = registry.get("a");
        HarnessAgent agentB = registry.get("b");

        registry.destroy();

        verify(agentA).close();
        verify(agentB).close();
        assertTrue(registry.cachedAgentIds().isEmpty());
    }

    private static AgentDefinition definition(String id, AgentDefinitionConfig config) {
        AgentDefinition row = new AgentDefinition();
        row.setId(id);
        row.setConfigJson(config);
        return row;
    }

    private static AgentProperties enabledSandboxProperties() {
        AgentProperties properties = new AgentProperties();
        properties.getSandbox().setEnabled(true);
        return properties;
    }

    private static AgentHarnessSpec dockerSpec() {
        return AgentHarnessSpec.of(
                BuiltinToolCatalog.readOnlyDefaults(),
                true,
                AgentRuntimeConfig.defaults(),
                "DOCKER",
                "vastcortex-agent-sandbox:3.13",
                "SESSION");
    }
}
