package cn.com.vastbase.vastcortex.agent.sandbox.runtime;

import cn.com.vastbase.vastcortex.agent.config.AgentProperties;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentRuntimeConfig;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentSandboxConfig;
import cn.com.vastbase.vastcortex.agent.definition.runtime.AgentHarnessSpec;
import cn.com.vastbase.vastcortex.agent.definition.runtime.AgentRuntimeSurface;
import cn.com.vastbase.vastcortex.agent.sandbox.probe.FakeDockerSandboxProbe;
import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexSandboxUnavailableException;
import io.agentscope.harness.agent.IsolationScope;
import io.agentscope.harness.agent.sandbox.SandboxContext;
import io.agentscope.harness.agent.sandbox.impl.docker.DockerFilesystemSpec;
import io.agentscope.harness.agent.sandbox.impl.docker.DockerSandboxClientOptions;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AgentSandboxFilesystemFactoryTest {

    @Test
    void dockerSpecUsesExplicitImageAndNeverUbuntuDefault() {
        AgentProperties properties = enabledProperties();
        FakeDockerSandboxProbe probe = new FakeDockerSandboxProbe()
                .reachable(true)
                .withImage("vastcortex-agent-sandbox:3.13");
        AgentSandboxFilesystemFactory factory = new AgentSandboxFilesystemFactory(properties, probe);
        AgentHarnessSpec spec = dockerSpec("USER");

        DockerFilesystemSpec docker = factory.createDockerSpec(spec, AgentRuntimeSurface.CONSOLE);
        SandboxContext context = docker.toSandboxContext();
        DockerSandboxClientOptions options = (DockerSandboxClientOptions) context.getClientOptions();

        assertEquals("vastcortex-agent-sandbox:3.13", options.getImage());
        assertFalse("ubuntu:22.04".equals(options.getImage()));
        assertEquals("none", options.getNetwork());
        assertTrue(options.getAdditionalRunArgs().contains("--pull=never"));
        assertTrue(options.getAdditionalRunArgs().contains("--pids-limit=256"));
        assertTrue(options.getAdditionalRunArgs().contains("--user=1000:1000"));
        assertEquals(IsolationScope.USER, context.getIsolationScope());
    }

    @Test
    void publicSurfaceForcesSessionIsolation() {
        AgentProperties properties = enabledProperties();
        FakeDockerSandboxProbe probe = new FakeDockerSandboxProbe()
                .reachable(true)
                .withImage("vastcortex-agent-sandbox:3.13");
        AgentSandboxFilesystemFactory factory = new AgentSandboxFilesystemFactory(properties, probe);

        DockerFilesystemSpec docker =
                factory.createDockerSpec(dockerSpec("USER"), AgentRuntimeSurface.PUBLIC);

        assertEquals(IsolationScope.SESSION, docker.toSandboxContext().getIsolationScope());
        assertEquals(
                IsolationScope.SESSION,
                factory.effectiveIsolation(dockerSpec("USER"), AgentRuntimeSurface.PUBLIC));
    }

    @Test
    void siteDisabledYields400() {
        AgentProperties properties = new AgentProperties();
        FakeDockerSandboxProbe probe = new FakeDockerSandboxProbe().reachable(true);
        AgentSandboxFilesystemFactory factory = new AgentSandboxFilesystemFactory(properties, probe);
        assertThrows(
                VastCortexBadRequestException.class,
                () -> factory.createDockerSpec(dockerSpec("USER"), AgentRuntimeSurface.CONSOLE));
        assertEquals(0, probe.daemonChecks());
    }

    @Test
    void unreachableDockerYields503() {
        AgentProperties properties = enabledProperties();
        FakeDockerSandboxProbe probe = new FakeDockerSandboxProbe().reachable(false);
        AgentSandboxFilesystemFactory factory = new AgentSandboxFilesystemFactory(properties, probe);
        assertThrows(
                VastCortexSandboxUnavailableException.class,
                () -> factory.createDockerSpec(dockerSpec("USER"), AgentRuntimeSurface.CONSOLE));
    }

    @Test
    void missingLocalImageYields503() {
        AgentProperties properties = enabledProperties();
        FakeDockerSandboxProbe probe = new FakeDockerSandboxProbe().reachable(true);
        AgentSandboxFilesystemFactory factory = new AgentSandboxFilesystemFactory(properties, probe);
        assertThrows(
                VastCortexSandboxUnavailableException.class,
                () -> factory.createDockerSpec(dockerSpec("USER"), AgentRuntimeSurface.CONSOLE));
    }

    private static AgentProperties enabledProperties() {
        AgentProperties properties = new AgentProperties();
        properties.getSandbox().setEnabled(true);
        return properties;
    }

    private static AgentHarnessSpec dockerSpec(String isolation) {
        return AgentHarnessSpec.of(
                List.of("read_file"),
                true,
                AgentRuntimeConfig.defaults(),
                AgentSandboxConfig.MODE_DOCKER,
                "vastcortex-agent-sandbox:3.13",
                isolation);
    }
}
