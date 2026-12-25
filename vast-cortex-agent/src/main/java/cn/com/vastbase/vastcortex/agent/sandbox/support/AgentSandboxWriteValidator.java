package cn.com.vastbase.vastcortex.agent.sandbox.support;

import cn.com.vastbase.vastcortex.agent.config.AgentProperties;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionConfig;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentSandboxConfig;
import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;

/**
 * 定义写入闸门：白名单、站点开关、强制沙盒。失败时不改写 mode。
 */
public final class AgentSandboxWriteValidator {

    private AgentSandboxWriteValidator() {
    }

    /**
     * 校验定义中的沙盒配置是否允许写入。
     *
     * @param config  待写入的定义配置
     * @param sandbox 站点沙盒配置
     */
    public static void validate(AgentDefinitionConfig config, AgentProperties.Sandbox sandbox) {
        AgentSandboxConfig sandboxConfig = config.sandbox();
        if (!sandboxConfig.image().isEmpty() && !sandbox.imageAllowed(sandboxConfig.image())) {
            throw new VastCortexBadRequestException(
                    "sandbox.image is not in allowed-images: " + sandboxConfig.image());
        }
        if (sandboxConfig.dockerMode()) {
            if (!sandbox.isEnabled()) {
                throw new VastCortexBadRequestException(
                        "sandbox.mode=DOCKER requires vast-cortex.agent.sandbox.enabled=true");
            }
            String backend = sandbox.getBackend() == null ? "" : sandbox.getBackend().trim();
            if (!AgentProperties.Sandbox.DEFAULT_BACKEND.equalsIgnoreCase(backend)) {
                throw new VastCortexBadRequestException(
                        "sandbox.mode=DOCKER requires backend=DOCKER");
            }
            String resolved = sandboxConfig.resolvedImage(sandbox.resolvedDefaultImage());
            if (!sandbox.imageAllowed(resolved)) {
                throw new VastCortexBadRequestException(
                        "sandbox.image is not in allowed-images: " + resolved);
            }
        }
        if (sandbox.isRequireSandboxForShell()
                && config.shell()
                && !sandboxConfig.dockerMode()) {
            throw new VastCortexBadRequestException(
                    "shell=true requires sandbox.mode=DOCKER when require-sandbox-for-shell=true");
        }
    }
}
