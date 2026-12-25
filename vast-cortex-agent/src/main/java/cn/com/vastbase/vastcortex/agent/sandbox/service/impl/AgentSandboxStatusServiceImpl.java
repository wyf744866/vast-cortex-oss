package cn.com.vastbase.vastcortex.agent.sandbox.service.impl;

import cn.com.vastbase.vastcortex.agent.config.AgentProperties;
import cn.com.vastbase.vastcortex.agent.sandbox.dto.AgentSandboxImageStatus;
import cn.com.vastbase.vastcortex.agent.sandbox.dto.AgentSandboxStatus;
import cn.com.vastbase.vastcortex.agent.sandbox.probe.DockerSandboxProbe;
import cn.com.vastbase.vastcortex.agent.sandbox.service.AgentSandboxStatusService;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 只读沙盒状态：探测 daemon 与本地镜像，不 pull、不创建容器、不改配置。
 */
@Service
public class AgentSandboxStatusServiceImpl implements AgentSandboxStatusService {

    private final AgentProperties properties;
    private final DockerSandboxProbe probe;

    public AgentSandboxStatusServiceImpl(AgentProperties properties, DockerSandboxProbe probe) {
        this.properties = Objects.requireNonNull(properties, "properties");
        this.probe = Objects.requireNonNull(probe, "probe");
    }

    @Override
    public AgentSandboxStatus current() {
        AgentProperties.Sandbox sandbox = properties.getSandbox();
        boolean reachable = probe.daemonReachable();
        String defaultImage = sandbox.resolvedDefaultImage();
        boolean defaultReady = reachable && probe.imagePresentLocally(defaultImage);
        List<AgentSandboxImageStatus> allowed = new ArrayList<>();
        for (String image : sandbox.resolvedAllowedImages()) {
            boolean ready = reachable && probe.imagePresentLocally(image);
            allowed.add(new AgentSandboxImageStatus(image, ready));
        }
        return new AgentSandboxStatus(
                sandbox.isEnabled(),
                sandbox.isRequireSandboxForShell(),
                sandbox.getBackend(),
                reachable,
                defaultImage,
                defaultReady,
                List.copyOf(allowed),
                sandbox.getMemoryLimit(),
                sandbox.getCpuCount(),
                sandbox.getPidsLimit(),
                sandbox.getNetwork(),
                properties.sandboxWorkspacePath().toString());
    }
}
