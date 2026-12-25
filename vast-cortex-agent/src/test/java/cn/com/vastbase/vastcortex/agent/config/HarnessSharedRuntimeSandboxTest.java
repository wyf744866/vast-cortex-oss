package cn.com.vastbase.vastcortex.agent.config;

import cn.com.vastbase.vastcortex.agent.definition.model.AgentRuntimeConfig;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentSandboxConfig;
import cn.com.vastbase.vastcortex.agent.definition.runtime.AgentHarnessSpec;
import cn.com.vastbase.vastcortex.agent.definition.runtime.AgentRuntimeSurface;
import cn.com.vastbase.vastcortex.agent.definition.turn.AgentPromptMiddleware;
import cn.com.vastbase.vastcortex.agent.sandbox.runtime.AgentSandboxFilesystemFactory;
import cn.com.vastbase.vastcortex.agent.sandbox.probe.FakeDockerSandboxProbe;
import cn.com.vastbase.vastcortex.agent.skill.catalog.OverlaySkillCatalog;
import cn.com.vastbase.vastcortex.agent.skill.load.SkillToolGroupMiddleware;
import cn.com.vastbase.vastcortex.agent.toolscope.filter.ToolScopeMiddleware;
import cn.com.vastbase.vastcortex.common.exception.VastCortexSandboxUnavailableException;
import cn.com.vastbase.vastcortex.llm.agentscope.AgentScopeModelFactory;
import io.agentscope.core.model.Model;
import io.agentscope.core.skill.repository.AgentSkillRepository;
import io.agentscope.core.state.InMemoryAgentStateStore;
import io.agentscope.core.tool.Toolkit;
import io.agentscope.harness.agent.HarnessAgent;
import io.agentscope.harness.agent.tools.ToolsConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.function.IntSupplier;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class HarnessSharedRuntimeSandboxTest {

    @TempDir
    Path tempDir;

    @Test
    void localModeDoesNotRequireDocker() {
        HarnessSharedRuntime runtime = newRuntime(disabledFactory());
        AgentHarnessSpec spec = AgentHarnessSpec.of(
                List.of("read_file"), false, AgentRuntimeConfig.defaults());
        try (HarnessAgent agent = runtime.createOrchestrated(
                "ops-assistant",
                "prompt",
                runtime.orchestratedWorkspace("ops-assistant"),
                spec,
                AgentRuntimeSurface.CONSOLE)) {
            assertTrue(agent.getToolkit().getToolNames().contains("read_file"));
        }
    }

    @Test
    void dockerModeDoesNotFallBackWhenImageMissing() {
        AgentProperties properties = new AgentProperties();
        properties.getSandbox().setEnabled(true);
        FakeDockerSandboxProbe probe = new FakeDockerSandboxProbe().reachable(true);
        AgentSandboxFilesystemFactory factory = new AgentSandboxFilesystemFactory(properties, probe);
        HarnessSharedRuntime runtime = newRuntime(factory);
        AgentHarnessSpec spec = AgentHarnessSpec.of(
                List.of("read_file"),
                true,
                AgentRuntimeConfig.defaults(),
                AgentSandboxConfig.MODE_DOCKER,
                "vastcortex-agent-sandbox:3.13",
                AgentSandboxConfig.ISOLATION_USER);

        assertThrows(
                VastCortexSandboxUnavailableException.class,
                () -> runtime.createOrchestrated(
                        "ops-assistant",
                        "prompt",
                        runtime.orchestratedWorkspace("ops-assistant"),
                        spec,
                        AgentRuntimeSurface.CONSOLE));
    }

    @Test
    void probeShellDoesNotEnableSandboxOrExecute() {
        HarnessSharedRuntime runtime = newRuntime(disabledFactory());
        try (HarnessAgent agent = runtime.create("vast-cortex", "probe")) {
            assertFalse(agent.getToolkit().getToolNames().contains("execute"));
        }
    }

    private AgentSandboxFilesystemFactory disabledFactory() {
        return new AgentSandboxFilesystemFactory(
                new AgentProperties(), new FakeDockerSandboxProbe().reachable(false));
    }

    private HarnessSharedRuntime newRuntime(AgentSandboxFilesystemFactory factory) {
        AgentScopeModelFactory modelFactory = mock(AgentScopeModelFactory.class);
        when(modelFactory.hotSwapModel(any(IntSupplier.class))).thenReturn(mock(Model.class));
        OverlaySkillCatalog catalog = mock(OverlaySkillCatalog.class);
        when(catalog.bundled()).thenReturn(mock(AgentSkillRepository.class));
        when(catalog.runtime()).thenReturn(null);
        return new HarnessSharedRuntime(
                modelFactory,
                () -> 0,
                new Toolkit(),
                new ToolsConfig(),
                tempDir,
                catalog,
                new InMemoryAgentStateStore(),
                mock(AgentPromptMiddleware.class),
                mock(ToolScopeMiddleware.class),
                mock(SkillToolGroupMiddleware.class),
                factory);
    }
}
