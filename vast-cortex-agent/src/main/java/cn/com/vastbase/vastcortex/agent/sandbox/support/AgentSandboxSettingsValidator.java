package cn.com.vastbase.vastcortex.agent.sandbox.support;

import cn.com.vastbase.vastcortex.agent.config.AgentProperties;
import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import jakarta.annotation.PostConstruct;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.Objects;

/**
 * 启动时校验站点沙盒配置形状。{@code enabled=false} 时不探测 Docker。
 */
@Component
public class AgentSandboxSettingsValidator {

    private final AgentProperties properties;

    public AgentSandboxSettingsValidator(AgentProperties properties) {
        this.properties = Objects.requireNonNull(properties, "properties");
    }

    /**
     * 应用启动后校验站点沙盒配置。
     */
    @PostConstruct
    public void validateOnStartup() {
        validate(properties.getSandbox());
    }

    /**
     * 校验站点沙盒配置形状。非法配置阻止启动。
     *
     * @param sandbox 站点沙盒配置
     */
    public static void validate(AgentProperties.Sandbox sandbox) {
        Objects.requireNonNull(sandbox, "sandbox");
        String backend = sandbox.getBackend() == null ? "" : sandbox.getBackend().trim();
        if (!AgentProperties.Sandbox.DEFAULT_BACKEND.equalsIgnoreCase(backend)) {
            throw new VastCortexBadRequestException(
                    "vast-cortex.agent.sandbox.backend must be DOCKER");
        }
        String network = sandbox.getNetwork() == null
                ? ""
                : sandbox.getNetwork().trim().toLowerCase(Locale.ROOT);
        if (!AgentProperties.Sandbox.DEFAULT_NETWORK.equals(network)
                && !AgentProperties.Sandbox.NETWORK_BRIDGE.equals(network)) {
            throw new VastCortexBadRequestException(
                    "vast-cortex.agent.sandbox.network must be none or bridge");
        }
        if (sandbox.getCpuCount() < 1) {
            throw new VastCortexBadRequestException("vast-cortex.agent.sandbox.cpu-count must be >= 1");
        }
        if (sandbox.getPidsLimit() < 1) {
            throw new VastCortexBadRequestException("vast-cortex.agent.sandbox.pids-limit must be >= 1");
        }
        AgentSandboxMemory.toBytes(sandbox.getMemoryLimit());
        String defaultImage = sandbox.resolvedDefaultImage();
        if (defaultImage.isBlank()) {
            throw new VastCortexBadRequestException(
                    "vast-cortex.agent.sandbox.default-image must not be blank");
        }
        if (!sandbox.imageAllowed(defaultImage)) {
            throw new VastCortexBadRequestException(
                    "vast-cortex.agent.sandbox.default-image must be listed in allowed-images");
        }
    }
}
