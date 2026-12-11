package cn.com.vastbase.vastcortex.controller;

import cn.com.vastbase.vastcortex.agent.definition.dto.AgentDefinitionView;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionSpec;
import cn.com.vastbase.vastcortex.agent.definition.service.AgentDefinitionService;
import cn.com.vastbase.vastcortex.api.dto.AgentDefinitionCreateRequest;
import cn.com.vastbase.vastcortex.api.dto.AgentDefinitionResponse;
import cn.com.vastbase.vastcortex.api.dto.AgentDefinitionUpdateRequest;
import cn.com.vastbase.vastcortex.auth.model.CurrentUser;
import cn.com.vastbase.vastcortex.auth.model.UserRole;
import cn.com.vastbase.vastcortex.common.exception.VastCortexNotFoundException;
import cn.com.vastbase.vastcortex.interceptor.AgentAuthAttributes;
import cn.com.vastbase.vastcortex.interceptor.RequireRoles;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.List;

/**
 * Agent 定义管理面（JWT admin+）。
 */
@Tag(name = "Agent 定义管理", description = "编排可持久化 Agent 定义；admin+ 可写。")
@SecurityRequirement(name = "bearerAuth")
@RestController
@RequestMapping("/api/v1/admin/agents")
@RequireRoles({UserRole.ADMIN, UserRole.SUPERADMIN})
public class AgentDefinitionAdminController {

    private final AgentDefinitionService definitionService;

    public AgentDefinitionAdminController(AgentDefinitionService definitionService) {
        this.definitionService = definitionService;
    }

    @Operation(summary = "列出全部 Agent 定义（含禁用）")
    @GetMapping
    public List<AgentDefinitionResponse> list() {
        List<AgentDefinitionView> views = definitionService.listAll();
        List<AgentDefinitionResponse> out = new ArrayList<>(views.size());
        for (AgentDefinitionView view : views) {
            out.add(AgentDefinitionResponse.from(view));
        }
        return out;
    }

    @Operation(summary = "获取 Agent 定义详情")
    @GetMapping("/{agentId}")
    public AgentDefinitionResponse get(@PathVariable String agentId) {
        return definitionService.findById(agentId)
                .map(AgentDefinitionResponse::from)
                .orElseThrow(() -> new VastCortexNotFoundException("agent not found: " + agentId));
    }

    @Operation(summary = "创建 Agent 定义")
    @PostMapping
    public AgentDefinitionResponse create(
            @Valid @RequestBody AgentDefinitionCreateRequest body, HttpServletRequest request) {
        CurrentUser actor = AgentAuthAttributes.requireCurrentUser(request);
        AgentDefinitionSpec spec = AgentDefinitionSpec.of(
                body.getAgentId(),
                body.getName(),
                body.getDescription(),
                body.getEnabled(),
                body.getConfig());
        return AgentDefinitionResponse.from(definitionService.create(spec, actor.getId()));
    }

    @Operation(summary = "更新 Agent 定义（省略字段保留；含启停）")
    @PutMapping("/{agentId}")
    public AgentDefinitionResponse update(
            @PathVariable String agentId,
            @Valid @RequestBody AgentDefinitionUpdateRequest body,
            HttpServletRequest request) {
        CurrentUser actor = AgentAuthAttributes.requireCurrentUser(request);
        AgentDefinitionSpec spec = AgentDefinitionSpec.of(
                agentId,
                body.getName(),
                body.getDescription(),
                body.getEnabled(),
                body.getConfig());
        return AgentDefinitionResponse.from(definitionService.update(spec, actor.getId()));
    }

    @Operation(summary = "删除 Agent 定义")
    @DeleteMapping("/{agentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String agentId) {
        definitionService.delete(agentId);
    }
}
