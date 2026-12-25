package cn.com.vastbase.vastcortex.controller;

import cn.com.vastbase.vastcortex.agent.sandbox.service.AgentSandboxStatusService;
import cn.com.vastbase.vastcortex.api.dto.AgentSandboxStatusResponse;
import cn.com.vastbase.vastcortex.auth.model.UserRole;
import cn.com.vastbase.vastcortex.interceptor.RequireRoles;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 站点 Docker 沙盒只读探活。JWT 任意已登录角色可读；不 pull、不创建容器。
 */
@Tag(name = "Agent 沙盒", description = "站点 Docker 沙盒只读状态。")
@SecurityRequirement(name = "bearerAuth")
@RestController
@RequestMapping("/api/v1/admin/agent/sandbox")
@RequireRoles({UserRole.USER, UserRole.ADMIN, UserRole.SUPERADMIN})
public class AgentSandboxAdminController {

    private final AgentSandboxStatusService statusService;

    public AgentSandboxAdminController(AgentSandboxStatusService statusService) {
        this.statusService = statusService;
    }

    @Operation(summary = "读取沙盒站点状态与镜像就绪态")
    @GetMapping("/status")
    public AgentSandboxStatusResponse status() {
        return AgentSandboxStatusResponse.from(statusService.current());
    }
}
