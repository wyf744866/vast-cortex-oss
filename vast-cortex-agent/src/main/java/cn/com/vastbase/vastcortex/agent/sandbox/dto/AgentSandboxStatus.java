package cn.com.vastbase.vastcortex.agent.sandbox.dto;

import java.util.List;

/**
 * 管理面沙盒探活结果。Docker 不可达时仍返回本对象，由字段表达失败。
 */
public record AgentSandboxStatus(
        boolean enabled,
        boolean requireSandboxForShell,
        String backend,
        boolean dockerReachable,
        String defaultImage,
        boolean defaultImageReady,
        List<AgentSandboxImageStatus> allowedImages,
        String memoryLimit,
        int cpuCount,
        int pidsLimit,
        String network,
        String workspaceRoot) {

    public AgentSandboxStatus {
        allowedImages = allowedImages == null ? List.of() : List.copyOf(allowedImages);
    }
}
