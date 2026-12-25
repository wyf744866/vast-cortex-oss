package cn.com.vastbase.vastcortex.agent.definition.runtime;

import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionConfig;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentSandboxConfig;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class AgentHarnessSpecTest {

    @Test
    void fromResolvesDefaultDockerImageIntoCacheKey() {
        AgentDefinitionConfig snapshot = AgentDefinitionConfig.of(
                "p",
                "chat-1",
                true,
                List.of(),
                List.of(),
                List.of("read_file"),
                true,
                null,
                null,
                AgentSandboxConfig.of("DOCKER", "", "USER"));

        AgentHarnessSpec spec = AgentHarnessSpec.from(snapshot, "vastcortex-agent-sandbox:3.13");
        assertEquals("DOCKER", spec.sandboxMode());
        assertEquals("vastcortex-agent-sandbox:3.13", spec.sandboxImage());
        assertEquals("USER", spec.sandboxIsolationScope());
    }

    @Test
    void sandboxChangeProducesDifferentSpec() {
        AgentDefinitionConfig local = AgentDefinitionConfig.of("p", "chat-1", true, List.of());
        AgentDefinitionConfig docker = AgentDefinitionConfig.of(
                "p",
                "chat-1",
                true,
                List.of(),
                List.of(),
                local.builtins(),
                false,
                null,
                null,
                AgentSandboxConfig.of("DOCKER", "vastcortex-agent-sandbox:3.13", "SESSION"));

        assertNotEquals(AgentHarnessSpec.from(local), AgentHarnessSpec.from(docker));
    }
}
