package cn.com.vastbase.vastcortex.agent.sandbox.dto;

/**
 * 白名单镜像及其本机就绪态。
 */
public record AgentSandboxImageStatus(String image, boolean ready) {
}
