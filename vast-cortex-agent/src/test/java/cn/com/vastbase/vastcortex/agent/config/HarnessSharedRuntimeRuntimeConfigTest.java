package cn.com.vastbase.vastcortex.agent.config;

import cn.com.vastbase.vastcortex.agent.assembly.BuiltinToolCatalog;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentCompactionConfig;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentRuntimeConfig;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentToolResultEvictionConfig;
import cn.com.vastbase.vastcortex.agent.definition.runtime.AgentRuntimeSurface;
import cn.com.vastbase.vastcortex.agent.definition.runtime.AgentHarnessSpec;
import cn.com.vastbase.vastcortex.agent.definition.turn.AgentPromptMiddleware;
import cn.com.vastbase.vastcortex.agent.skill.catalog.OverlaySkillCatalog;
import cn.com.vastbase.vastcortex.agent.skill.load.SkillToolGroupMiddleware;
import cn.com.vastbase.vastcortex.agent.toolscope.filter.ToolScopeMiddleware;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class HarnessSharedRuntimeRuntimeConfigTest {

    @TempDir
    Path tempDir;

    @Test
    void createOrchestratedAppliesRuntimeLimitsAndDisables() throws Exception {
        HarnessSharedRuntime runtime = newRuntime(tempDir);
        AgentRuntimeConfig cfg = AgentRuntimeConfig.of(
                25,
                4,
                AgentCompactionConfig.of(false, 12_000, 0, 8),
                AgentToolResultEvictionConfig.of(false, 9_000));
        AgentHarnessSpec harnessSpec =
                AgentHarnessSpec.of(BuiltinToolCatalog.readOnlyDefaults(), false, cfg);

        try (HarnessAgent agent = runtime.createOrchestrated(
                "ops-assistant",
                "prompt",
                runtime.orchestratedWorkspace("ops-assistant"),
                harnessSpec,
                AgentRuntimeSurface.CONSOLE)) {
            assertEquals(25, agent.getMaxIters());
            assertNull(agent.getCompactionHook());
        }
    }

    @Test
    void createOrchestratedEnablesCompactionWithStaticTriggers() throws Exception {
        HarnessSharedRuntime runtime = newRuntime(tempDir);
        AgentRuntimeConfig cfg = AgentRuntimeConfig.of(
                10,
                2,
                AgentCompactionConfig.of(true, 120_000, 40, 15),
                AgentToolResultEvictionConfig.of(true, 50_000));

        try (HarnessAgent agent = runtime.createOrchestrated(
                "ops-assistant",
                "prompt",
                runtime.orchestratedWorkspace("ops-assistant"),
                List.of("read_file"),
                false,
                AgentRuntimeSurface.CONSOLE,
                cfg)) {
            assertEquals(10, agent.getMaxIters());
            assertNotNull(agent.getCompactionHook());
        }
    }

    @Test
    void createProbeKeepsFrameworkDefaultsWithoutRuntimeOverride() throws Exception {
        HarnessSharedRuntime runtime = newRuntime(tempDir);
        try (HarnessAgent agent = runtime.create("vast-cortex", "probe")) {
            assertEquals(10, agent.getMaxIters());
            assertNotNull(agent.getCompactionHook());
        }
    }

    private static HarnessSharedRuntime newRuntime(Path root) {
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
                root,
                catalog,
                new InMemoryAgentStateStore(),
                mock(AgentPromptMiddleware.class),
                mock(ToolScopeMiddleware.class),
                mock(SkillToolGroupMiddleware.class));
    }
}
