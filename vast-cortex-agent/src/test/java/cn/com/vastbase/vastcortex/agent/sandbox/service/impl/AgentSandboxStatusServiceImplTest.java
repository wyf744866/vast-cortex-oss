package cn.com.vastbase.vastcortex.agent.sandbox.service.impl;

import cn.com.vastbase.vastcortex.agent.config.AgentProperties;
import cn.com.vastbase.vastcortex.agent.sandbox.dto.AgentSandboxStatus;
import cn.com.vastbase.vastcortex.agent.sandbox.probe.FakeDockerSandboxProbe;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AgentSandboxStatusServiceImplTest {

    @Test
    void unreachableDockerStillReturnsStatus() {
        AgentProperties properties = new AgentProperties();
        FakeDockerSandboxProbe probe = new FakeDockerSandboxProbe().reachable(false);
        AgentSandboxStatus status = new AgentSandboxStatusServiceImpl(properties, probe).current();

        assertFalse(status.enabled());
        assertFalse(status.dockerReachable());
        assertFalse(status.defaultImageReady());
        assertEquals("vastcortex-agent-sandbox:3.13", status.defaultImage());
    }

    @Test
    void allowListReadinessIsVisible() {
        AgentProperties properties = new AgentProperties();
        properties.getSandbox().setAllowedImages(List.of("image-a", "image-b"));
        properties.getSandbox().setDefaultImage("image-a");
        FakeDockerSandboxProbe probe = new FakeDockerSandboxProbe()
                .reachable(true)
                .withImage("image-a");
        AgentSandboxStatus status = new AgentSandboxStatusServiceImpl(properties, probe).current();

        assertTrue(status.dockerReachable());
        assertTrue(status.defaultImageReady());
        assertEquals(2, status.allowedImages().size());
        assertTrue(status.allowedImages().get(0).ready());
        assertFalse(status.allowedImages().get(1).ready());
    }
}
