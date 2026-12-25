package cn.com.vastbase.vastcortex.api.dto;

import cn.com.vastbase.vastcortex.agent.sandbox.dto.AgentSandboxImageStatus;
import cn.com.vastbase.vastcortex.agent.sandbox.dto.AgentSandboxStatus;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.ArrayList;
import java.util.List;

/**
 * {@code GET /api/v1/admin/agent/sandbox/status} 出参。
 */
@Schema(description = "站点 Docker 沙盒只读状态")
public class AgentSandboxStatusResponse {

    private boolean enabled;
    private boolean requireSandboxForShell;
    private String backend;
    private boolean dockerReachable;
    private String defaultImage;
    private boolean defaultImageReady;
    private List<AgentSandboxImageStatusResponse> allowedImages;
    private String memoryLimit;
    private int cpuCount;
    private int pidsLimit;
    private String network;
    private String workspaceRoot;

    public static AgentSandboxStatusResponse from(AgentSandboxStatus status) {
        AgentSandboxStatusResponse out = new AgentSandboxStatusResponse();
        out.enabled = status.enabled();
        out.requireSandboxForShell = status.requireSandboxForShell();
        out.backend = status.backend();
        out.dockerReachable = status.dockerReachable();
        out.defaultImage = status.defaultImage();
        out.defaultImageReady = status.defaultImageReady();
        List<AgentSandboxImageStatusResponse> images = new ArrayList<>();
        for (AgentSandboxImageStatus item : status.allowedImages()) {
            images.add(AgentSandboxImageStatusResponse.from(item));
        }
        out.allowedImages = images;
        out.memoryLimit = status.memoryLimit();
        out.cpuCount = status.cpuCount();
        out.pidsLimit = status.pidsLimit();
        out.network = status.network();
        out.workspaceRoot = status.workspaceRoot();
        return out;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public boolean isRequireSandboxForShell() {
        return requireSandboxForShell;
    }

    public String getBackend() {
        return backend;
    }

    public boolean isDockerReachable() {
        return dockerReachable;
    }

    public String getDefaultImage() {
        return defaultImage;
    }

    public boolean isDefaultImageReady() {
        return defaultImageReady;
    }

    public List<AgentSandboxImageStatusResponse> getAllowedImages() {
        return allowedImages;
    }

    public String getMemoryLimit() {
        return memoryLimit;
    }

    public int getCpuCount() {
        return cpuCount;
    }

    public int getPidsLimit() {
        return pidsLimit;
    }

    public String getNetwork() {
        return network;
    }

    public String getWorkspaceRoot() {
        return workspaceRoot;
    }
}
