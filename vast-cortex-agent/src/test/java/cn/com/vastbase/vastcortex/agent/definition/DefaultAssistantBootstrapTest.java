package cn.com.vastbase.vastcortex.agent.definition;

import cn.com.vastbase.vastcortex.agent.assembly.BuiltinToolCatalog;
import cn.com.vastbase.vastcortex.agent.definition.dto.AgentDefinitionView;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionConfig;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionSpec;
import cn.com.vastbase.vastcortex.agent.definition.service.AgentDefinitionService;
import cn.com.vastbase.vastcortex.common.exception.VastCortexConflictException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DefaultAssistantBootstrapTest {

    private AgentDefinitionService agentDefinitionService;
    private DefaultAssistantBootstrap bootstrap;

    @BeforeEach
    void setUp() {
        agentDefinitionService = mock(AgentDefinitionService.class);
        bootstrap = new DefaultAssistantBootstrap(agentDefinitionService);
    }

    @Test
    void seedsWhenTableEmpty() {
        when(agentDefinitionService.hasAnyDefinition()).thenReturn(false);
        when(agentDefinitionService.create(any(AgentDefinitionSpec.class), eq(AgentDefinitionConstants.SYSTEM_ACTOR)))
                .thenReturn(dummyView());

        bootstrap.run(null);

        ArgumentCaptor<AgentDefinitionSpec> captor = ArgumentCaptor.forClass(AgentDefinitionSpec.class);
        verify(agentDefinitionService).create(captor.capture(), eq(AgentDefinitionConstants.SYSTEM_ACTOR));
        AgentDefinitionSpec spec = captor.getValue().forCreate();
        assertEquals(AgentDefinitionConstants.DEFAULT_ASSISTANT_AGENT_ID, spec.agentId());
        assertEquals(AgentDefinitionConstants.DEFAULT_ASSISTANT_NAME, spec.name());
        assertEquals(AgentDefinitionConstants.DEFAULT_ASSISTANT_DESCRIPTION, spec.description());
        assertTrue(spec.enabled());
        AgentDefinitionConfig config = spec.config();
        assertTrue(config.allSkills());
        assertTrue(config.followSystemDefaultModel());
        assertEquals(BuiltinToolCatalog.readOnlyDefaults(), config.builtins());
        assertFalse(config.shell());
        assertEquals(List.of(), config.mcps());
        assertTrue(config.knowledges().isEmpty());
    }

    @Test
    void skipsWhenTableNotEmpty() {
        when(agentDefinitionService.hasAnyDefinition()).thenReturn(true);

        bootstrap.run(null);

        verify(agentDefinitionService, never()).create(any(), any());
    }

    @Test
    void ignoresConflictRace() {
        when(agentDefinitionService.hasAnyDefinition()).thenReturn(false);
        when(agentDefinitionService.create(any(), any()))
                .thenThrow(new VastCortexConflictException("dup"));

        assertDoesNotThrow(() -> bootstrap.run(null));
    }

    @Test
    void ignoresOtherCreateFailures() {
        when(agentDefinitionService.hasAnyDefinition()).thenReturn(false);
        when(agentDefinitionService.create(any(), any()))
                .thenThrow(new RuntimeException("db down"));

        assertDoesNotThrow(() -> bootstrap.run(null));
    }

    private static AgentDefinitionView dummyView() {
        return new AgentDefinitionView(
                AgentDefinitionConstants.DEFAULT_ASSISTANT_AGENT_ID,
                AgentDefinitionConstants.DEFAULT_ASSISTANT_NAME,
                AgentDefinitionConstants.DEFAULT_ASSISTANT_DESCRIPTION,
                true,
                AgentDefinitionConfig.defaults(),
                AgentDefinitionConstants.SYSTEM_ACTOR,
                AgentDefinitionConstants.SYSTEM_ACTOR,
                0L,
                0L);
    }
}
