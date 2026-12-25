package cn.com.vastbase.vastcortex.agent.definition.model;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AgentSandboxConfigTest {

    private static final ObjectMapper MAPPER = JsonMapper.builder().build();

    @Test
    void omittedSandboxDefaultsToLocal() throws Exception {
        AgentDefinitionConfig config = MAPPER.readValue("{\"systemPrompt\":\"p\"}", AgentDefinitionConfig.class);
        assertEquals(AgentSandboxConfig.MODE_LOCAL, config.sandbox().mode());
        assertEquals("", config.sandbox().image());
        assertEquals(AgentSandboxConfig.ISOLATION_USER, config.sandbox().isolationScope());
    }

    @Test
    void explicitDockerRoundTrip() throws Exception {
        AgentDefinitionConfig config = MAPPER.readValue(
                "{\"sandbox\":{\"mode\":\"DOCKER\",\"image\":\"vastcortex-agent-sandbox:3.13\","
                        + "\"isolationScope\":\"SESSION\"}}",
                AgentDefinitionConfig.class);
        assertEquals(AgentSandboxConfig.MODE_DOCKER, config.sandbox().mode());
        assertEquals("vastcortex-agent-sandbox:3.13", config.sandbox().image());
        assertEquals(AgentSandboxConfig.ISOLATION_SESSION, config.sandbox().isolationScope());
    }

    @Test
    void unknownSandboxFieldRejected() {
        assertThrows(
                Exception.class,
                () -> MAPPER.readValue(
                        "{\"sandbox\":{\"mode\":\"LOCAL\",\"privileged\":true}}",
                        AgentDefinitionConfig.class));
    }

    @Test
    void illegalModeRejected() {
        assertThrows(
                VastCortexBadRequestException.class,
                () -> AgentSandboxConfig.of("K8S", "", "USER"));
    }
}
