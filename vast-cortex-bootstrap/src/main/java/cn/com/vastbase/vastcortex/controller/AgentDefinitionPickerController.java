package cn.com.vastbase.vastcortex.controller;


import cn.com.vastbase.vastcortex.agent.definition.service.AgentDefinitionService;
import cn.com.vastbase.vastcortex.api.dto.AgentDefinitionResponse;
import cn.com.vastbase.vastcortex.auth.model.UserRole;
import cn.com.vastbase.vastcortex.interceptor.RequireRoles;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 对话页选用已编排 Agent（任意已登录角色，仅 enabled 摘要）。
 */
@Tag(name = "Agent 定义选择", description = "控制台对话页可选 Agent 列表。")
@SecurityRequirement(name = "bearerAuth")
@RestController
@RequestMapping("/api/v1/agent/definitions")
@RequireRoles({UserRole.USER, UserRole.ADMIN, UserRole.SUPERADMIN})
public class AgentDefinitionPickerController {

    private final AgentDefinitionService definitionService;

    public AgentDefinitionPickerController(AgentDefinitionService definitionService) {
        this.definitionService = definitionService;
    }

    @Operation(summary = "列出 enabled Agent 摘要")
    @GetMapping
    public List<AgentDefinitionResponse> listEnabled() {
        return AgentDefinitionResponse.summaries(definitionService.listEnabled());
    }
}
