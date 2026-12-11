package cn.com.vastbase.vastcortex.agent.config;

import cn.com.vastbase.vastcortex.agent.definition.AgentDefinitionConstants;
import cn.com.vastbase.vastcortex.agent.definition.turn.AgentPromptMiddleware;
import cn.com.vastbase.vastcortex.agent.toolscope.filter.ToolScopeMiddleware;
import cn.com.vastbase.vastcortex.agent.skill.load.SkillToolGroupMiddleware;
import cn.com.vastbase.vastcortex.llm.agentscope.AgentScopeModelFactory;
import cn.com.vastbase.vastcortex.agent.skill.catalog.OverlaySkillCatalog;
import io.agentscope.core.state.InMemoryAgentStateStore;
import io.agentscope.core.tool.Toolkit;
import io.agentscope.harness.agent.tools.ToolsConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

class HarnessSharedRuntimeWorkspaceTest {

    @TempDir
    Path tempDir;

    @Test
    void probeAndOrchestratedWorkspacesAreSiblingsUnderAgents() {
        HarnessSharedRuntime runtime = newHarnessSharedRuntime(tempDir);

        Path probe = runtime.probeWorkspace();
        Path orchestrated = runtime.orchestratedWorkspace("ops-assistant");

        assertEquals(
                tempDir.resolve(AgentDefinitionConstants.WORKSPACE_AGENTS_DIR)
                        .resolve(AgentDefinitionConstants.PROBE_AGENT_ID),
                probe);
        assertEquals(
                tempDir.resolve(AgentDefinitionConstants.WORKSPACE_AGENTS_DIR).resolve("ops-assistant"),
                orchestrated);
        assertEquals(probe.getParent(), orchestrated.getParent());
        assertEquals(runtime.workspaceRoot(), tempDir);
    }

    @Test
    void orchestratedWorkspaceRejectsProbeAgentId() {
        HarnessSharedRuntime runtime = newHarnessSharedRuntime(tempDir);

        assertThrows(
                IllegalArgumentException.class,
                () -> runtime.orchestratedWorkspace(AgentDefinitionConstants.PROBE_AGENT_ID));
    }

    private static HarnessSharedRuntime newHarnessSharedRuntime(Path root) {
        return new HarnessSharedRuntime(
                mock(AgentScopeModelFactory.class),
                () -> 0,
                new Toolkit(),
                new ToolsConfig(),
                root,
                mock(OverlaySkillCatalog.class),
                new InMemoryAgentStateStore(),
                mock(AgentPromptMiddleware.class),
                mock(ToolScopeMiddleware.class),
                mock(SkillToolGroupMiddleware.class));
    }
}
