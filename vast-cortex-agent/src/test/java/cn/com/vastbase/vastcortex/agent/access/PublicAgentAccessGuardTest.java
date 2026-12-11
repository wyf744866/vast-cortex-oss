package cn.com.vastbase.vastcortex.agent.access;

import cn.com.vastbase.vastcortex.agent.definition.AgentDefinitionConstants;
import cn.com.vastbase.vastcortex.agent.definition.dto.AgentDefinitionView;
import cn.com.vastbase.vastcortex.agent.definition.service.AgentDefinitionService;
import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PublicAgentAccessGuardTest {

    private AgentDefinitionService definitionService;
    private PublicAgentAccessGuard guard;

    @BeforeEach
    void setUp() {
        definitionService = mock(AgentDefinitionService.class);
        guard = new PublicAgentAccessGuard(definitionService);
    }

    @Test
    void requireCallableReturnsEnabledView() {
        AgentDefinitionView view = mock(AgentDefinitionView.class);
        when(definitionService.requireEnabled("ops")).thenReturn(view);

        assertSame(view, guard.requireCallable("ops"));
        verify(definitionService).requireEnabled("ops");
    }

    @Test
    void rejectProbeAgentIdWithoutLookingUpDefinition() {
        assertThrows(
                VastCortexNotFoundException.class,
                () -> guard.requireCallable(AgentDefinitionConstants.PROBE_AGENT_ID));
        verifyNoInteractions(definitionService);
    }

    @Test
    void propagatesDisabledAsBadRequest() {
        when(definitionService.requireEnabled("ops"))
                .thenThrow(new VastCortexBadRequestException("agent is disabled: ops"));

        assertThrows(VastCortexBadRequestException.class, () -> guard.requireCallable("ops"));
    }

    @Test
    void propagatesMissingAsNotFound() {
        when(definitionService.requireEnabled("missing"))
                .thenThrow(new VastCortexNotFoundException("agent not found: missing"));

        assertThrows(VastCortexNotFoundException.class, () -> guard.requireCallable("missing"));
    }
}
