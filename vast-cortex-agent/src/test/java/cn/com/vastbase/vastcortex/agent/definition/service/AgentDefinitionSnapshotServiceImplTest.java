package cn.com.vastbase.vastcortex.agent.definition.service;

import cn.com.vastbase.vastcortex.agent.assembly.BuiltinToolCatalog;
import cn.com.vastbase.vastcortex.agent.definition.AgentDefinitionConstants;
import cn.com.vastbase.vastcortex.agent.definition.dto.AgentDefinitionView;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentCompactionConfig;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionConfig;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentSandboxConfig;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentRuntimeConfig;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentToolResultEvictionConfig;
import cn.com.vastbase.vastcortex.agent.definition.service.impl.AgentDefinitionSnapshotServiceImpl;
import cn.com.vastbase.vastcortex.common.exception.VastCortexLLMUnavailableException;
import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import cn.com.vastbase.vastcortex.llm.model.SystemModelAliases;
import cn.com.vastbase.vastcortex.llm.service.SystemModelService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AgentDefinitionSnapshotServiceImplTest {

    private AgentDefinitionService definitionService;
    private SystemModelService systemModelService;
    private AgentDefinitionSnapshotServiceImpl service;

    @BeforeEach
    void setUp() {
        definitionService = mock(AgentDefinitionService.class);
        systemModelService = mock(SystemModelService.class);
        service = new AgentDefinitionSnapshotServiceImpl(definitionService, systemModelService);
    }

    @Test
    void emptyPromptUsesDefaultConstant() {
        ModelConfig chat = new ModelConfig();
        chat.setId("chat-default");
        when(systemModelService.assigned(SystemModelAliases.DEFAULT)).thenReturn(Optional.of(chat));

        AgentDefinitionConfig snapshot = service.freezeFromConfig(AgentDefinitionConfig.defaults());

        assertEquals(AgentDefinitionConstants.DEFAULT_SYS_PROMPT, snapshot.systemPrompt());
        assertEquals("chat-default", snapshot.modelId());
        assertTrue(snapshot.allSkills());
        assertEquals(List.of(), snapshot.skills());
        assertEquals(List.of(), snapshot.mcps());
        assertEquals(BuiltinToolCatalog.readOnlyDefaults(), snapshot.builtins());
        assertFalse(snapshot.shell());
        assertEquals(AgentDefinitionConstants.RUNTIME_MAX_ITERS_DEFAULT, snapshot.runtime().maxIters());
        assertEquals(
                AgentDefinitionConstants.RUNTIME_MODEL_RETRY_COUNT_DEFAULT,
                snapshot.runtime().modelRetryCount());
        assertEquals("LOCAL", snapshot.sandbox().mode());
        assertEquals("", snapshot.sandbox().image());
        assertEquals("USER", snapshot.sandbox().isolationScope());
    }

    @Test
    void freezePreservesExplicitSandbox() {
        ModelConfig chat = new ModelConfig();
        chat.setId("chat-default");
        when(systemModelService.assigned(SystemModelAliases.DEFAULT)).thenReturn(Optional.of(chat));
        AgentDefinitionConfig config = AgentDefinitionConfig.of(
                "role",
                "",
                true,
                List.of(),
                List.of(),
                BuiltinToolCatalog.readOnlyDefaults(),
                true,
                null,
                null,
                AgentSandboxConfig.of("DOCKER", "vastcortex-agent-sandbox:3.13", "SESSION"));

        AgentDefinitionConfig snapshot = service.freezeFromConfig(config);

        assertEquals("DOCKER", snapshot.sandbox().mode());
        assertEquals("vastcortex-agent-sandbox:3.13", snapshot.sandbox().image());
        assertEquals("SESSION", snapshot.sandbox().isolationScope());
    }

    @Test
    void freezePreservesExplicitRuntime() {
        ModelConfig chat = new ModelConfig();
        chat.setId("chat-default");
        when(systemModelService.assigned(SystemModelAliases.DEFAULT)).thenReturn(Optional.of(chat));
        AgentRuntimeConfig runtime = AgentRuntimeConfig.of(
                33,
                4,
                AgentCompactionConfig.of(false, 12_000, 0, 8),
                AgentToolResultEvictionConfig.of(false, 9_000));
        AgentDefinitionConfig config = AgentDefinitionConfig.of(
                "role",
                "",
                true,
                List.of(),
                List.of(),
                BuiltinToolCatalog.readOnlyDefaults(),
                false,
                null,
                runtime);

        AgentDefinitionConfig snapshot = service.freezeFromConfig(config);

        assertEquals(33, snapshot.runtime().maxIters());
        assertEquals(4, snapshot.runtime().modelRetryCount());
        assertFalse(snapshot.runtime().compaction().enabled());
        assertEquals(12_000, snapshot.runtime().compaction().triggerTokens());
        assertFalse(snapshot.runtime().toolResultEviction().enabled());
        assertEquals(9_000, snapshot.runtime().toolResultEviction().maxResultChars());
    }

    @Test
    void followDefaultFrozenToConcreteId() {
        ModelConfig chat = new ModelConfig();
        chat.setId("chat-a");
        when(systemModelService.assigned(SystemModelAliases.DEFAULT)).thenReturn(Optional.of(chat));
        AgentDefinitionView view = new AgentDefinitionView(
                "ops",
                "Ops",
                "",
                true,
                AgentDefinitionConfig.of("role", "", true, List.of()),
                "admin",
                "admin",
                0L,
                0L);
        when(definitionService.requireEnabled("ops")).thenReturn(view);

        AgentDefinitionConfig snapshot = service.freezeFromDefinition("ops");
        assertEquals("chat-a", snapshot.modelId());
        assertEquals("role", snapshot.systemPrompt());
    }

    @Test
    void followDefaultUnavailableThrows() {
        when(systemModelService.assigned(SystemModelAliases.DEFAULT)).thenReturn(Optional.empty());
        assertThrows(
                VastCortexLLMUnavailableException.class,
                () -> service.freezeFromConfig(AgentDefinitionConfig.defaults()));
    }
}
