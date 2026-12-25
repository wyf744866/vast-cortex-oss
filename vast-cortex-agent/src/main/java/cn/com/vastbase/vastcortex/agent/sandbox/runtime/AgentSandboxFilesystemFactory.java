package cn.com.vastbase.vastcortex.agent.sandbox.runtime;

import cn.com.vastbase.vastcortex.agent.config.AgentProperties;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentSandboxConfig;
import cn.com.vastbase.vastcortex.agent.definition.runtime.AgentHarnessSpec;
import cn.com.vastbase.vastcortex.agent.definition.runtime.AgentRuntimeSurface;
import cn.com.vastbase.vastcortex.agent.sandbox.probe.DockerSandboxProbe;
import cn.com.vastbase.vastcortex.agent.sandbox.support.AgentSandboxMemory;
import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexSandboxUnavailableException;
import io.agentscope.harness.agent.IsolationScope;
import io.agentscope.harness.agent.sandbox.impl.docker.DockerFilesystemSpec;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.Objects;

/**
 * 按快照沙盒规格装配 {@link DockerFilesystemSpec}。失败时不回落本地文件系统，也不使用默认 ubuntu 镜像。
 */
@Component
public class AgentSandboxFilesystemFactory {

    static final String CONTAINER_USER = "1000:1000";

    private final AgentProperties properties;
    private final DockerSandboxProbe probe;

    public AgentSandboxFilesystemFactory(AgentProperties properties, DockerSandboxProbe probe) {
        this.properties = Objects.requireNonNull(properties, "properties");
        this.probe = Objects.requireNonNull(probe, "probe");
    }

    /**
     * 计算实际隔离粒度。PUBLIC 面强制 SESSION。
     */
    public IsolationScope effectiveIsolation(
            AgentHarnessSpec harnessSpec, AgentRuntimeSurface surface) {
        if (surface == AgentRuntimeSurface.PUBLIC) {
            return IsolationScope.SESSION;
        }
        if (AgentSandboxConfig.ISOLATION_SESSION.equals(harnessSpec.sandboxIsolationScope())) {
            return IsolationScope.SESSION;
        }
        return IsolationScope.USER;
    }

    /**
     * 每次取壳（含缓存命中）都要复核：站点开关、白名单、daemon、本地镜像。
     * LOCAL 规格直接返回。
     */
    public void requireReady(AgentHarnessSpec harnessSpec) {
        if (harnessSpec == null || !harnessSpec.dockerSandbox()) {
            return;
        }
        resolveReadyImage(harnessSpec);
    }

    /**
     * 校验并装配 Docker 规格。LOCAL 模式不得调用本方法。
     */
    public DockerFilesystemSpec createDockerSpec(
            AgentHarnessSpec harnessSpec, AgentRuntimeSurface surface) {
        Objects.requireNonNull(harnessSpec, "harnessSpec");
        if (!harnessSpec.dockerSandbox()) {
            throw new VastCortexBadRequestException("docker spec requested for LOCAL sandbox");
        }
        String image = resolveReadyImage(harnessSpec);
        AgentProperties.Sandbox sandbox = properties.getSandbox();
        String network = sandbox.getNetwork() == null
                ? ""
                : sandbox.getNetwork().trim().toLowerCase(Locale.ROOT);
        IsolationScope isolation = effectiveIsolation(harnessSpec, surface);
        DockerFilesystemSpec spec = new DockerFilesystemSpec()
                .image(image)
                .workspaceRoot(properties.sandboxWorkspacePath().toAbsolutePath().toString())
                .memorySizeBytes(AgentSandboxMemory.toBytes(sandbox.getMemoryLimit()))
                .cpuCount((long) sandbox.getCpuCount())
                .network(network)
                .additionalRunArgs(
                        "--pull=never",
                        "--pids-limit=" + sandbox.getPidsLimit(),
                        "--user=" + CONTAINER_USER);
        spec.isolationScope(isolation);
        return spec;
    }

    private String resolveReadyImage(AgentHarnessSpec harnessSpec) {
        AgentProperties.Sandbox sandbox = properties.getSandbox();
        if (!sandbox.isEnabled()) {
            throw new VastCortexBadRequestException(
                    "sandbox.mode=DOCKER but site sandbox is disabled");
        }
        String backend = sandbox.getBackend() == null ? "" : sandbox.getBackend().trim();
        if (!AgentProperties.Sandbox.DEFAULT_BACKEND.equalsIgnoreCase(backend)) {
            throw new VastCortexBadRequestException("sandbox backend must be DOCKER");
        }
        String network = sandbox.getNetwork() == null
                ? ""
                : sandbox.getNetwork().trim().toLowerCase(Locale.ROOT);
        if (!AgentProperties.Sandbox.DEFAULT_NETWORK.equals(network)
                && !AgentProperties.Sandbox.NETWORK_BRIDGE.equals(network)) {
            throw new VastCortexBadRequestException(
                    "sandbox.network must be none or bridge");
        }
        String image = harnessSpec.sandboxImage();
        if (image == null || image.isBlank()) {
            image = sandbox.resolvedDefaultImage();
        }
        if (!sandbox.imageAllowed(image)) {
            throw new VastCortexBadRequestException(
                    "sandbox.image is not in allowed-images: " + image);
        }
        if (!probe.daemonReachable()) {
            throw new VastCortexSandboxUnavailableException(
                    "Docker daemon is unreachable; sandbox cannot start");
        }
        if (!probe.imagePresentLocally(image)) {
            throw new VastCortexSandboxUnavailableException(
                    "sandbox image is not loaded locally: " + image);
        }
        return image;
    }
}
