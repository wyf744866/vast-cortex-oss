package cn.com.vastbase.vastcortex.agent.sandbox.support;

import cn.com.vastbase.vastcortex.agent.config.AgentProperties;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionConfig;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentSandboxConfig;
import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AgentSandboxWriteValidatorTest {

    @Test
    void dockerRejectedWhenSiteDisabled() {
        AgentProperties.Sandbox sandbox = new AgentProperties.Sandbox();
        AgentDefinitionConfig config = dockerConfig("vastcortex-agent-sandbox:3.13");
        assertThrows(
                VastCortexBadRequestException.class,
                () -> AgentSandboxWriteValidator.validate(config, sandbox));
    }

    @Test
    void imageOutsideAllowListRejected() {
        AgentProperties.Sandbox sandbox = enabledSandbox();
        AgentDefinitionConfig config = dockerConfig("ubuntu:22.04");
        assertThrows(
                VastCortexBadRequestException.class,
                () -> AgentSandboxWriteValidator.validate(config, sandbox));
    }

    @Test
    void shellLocalRejectedWhenRequired() {
        AgentProperties.Sandbox sandbox = new AgentProperties.Sandbox();
        sandbox.setRequireSandboxForShell(true);
        AgentDefinitionConfig config = AgentDefinitionConfig.of(
                "", "", true, List.of(), List.of(), List.of("read_file"), true);
        assertThrows(
                VastCortexBadRequestException.class,
                () -> AgentSandboxWriteValidator.validate(config, sandbox));
    }

    @Test
    void shellLocalAllowedWhenNotRequired() {
        AgentProperties.Sandbox sandbox = new AgentProperties.Sandbox();
        AgentDefinitionConfig config = AgentDefinitionConfig.of(
                "", "", true, List.of(), List.of(), List.of("read_file"), true);
        assertDoesNotThrow(() -> AgentSandboxWriteValidator.validate(config, sandbox));
    }

    private static AgentProperties.Sandbox enabledSandbox() {
        AgentProperties.Sandbox sandbox = new AgentProperties.Sandbox();
        sandbox.setEnabled(true);
        return sandbox;
    }

    private static AgentDefinitionConfig dockerConfig(String image) {
        return AgentDefinitionConfig.of(
                "",
                "",
                true,
                List.of(),
                List.of(),
                List.of("read_file"),
                true,
                null,
                null,
                AgentSandboxConfig.of("DOCKER", image, "USER"));
    }
}
