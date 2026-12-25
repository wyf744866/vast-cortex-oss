package cn.com.vastbase.vastcortex.api.dto;

import cn.com.vastbase.vastcortex.agent.sandbox.dto.AgentSandboxImageStatus;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 白名单镜像就绪态。
 */
@Schema(description = "沙盒白名单镜像及其本机就绪态")
public class AgentSandboxImageStatusResponse {

    @Schema(description = "镜像引用")
    private String image;

    @Schema(description = "本机是否已 load 该镜像")
    private boolean ready;

    public static AgentSandboxImageStatusResponse from(AgentSandboxImageStatus status) {
        AgentSandboxImageStatusResponse out = new AgentSandboxImageStatusResponse();
        out.image = status.image();
        out.ready = status.ready();
        return out;
    }

    public String getImage() {
        return image;
    }

    public boolean isReady() {
        return ready;
    }
}
