package cn.com.vastbase.vastcortex.controller;

import cn.com.vastbase.vastcortex.api.dto.RemoteMcpResponse;
import cn.com.vastbase.vastcortex.api.dto.RemoteMcpWriteRequest;
import cn.com.vastbase.vastcortex.api.dto.ResourceProjectsRequest;
import cn.com.vastbase.vastcortex.mcp.model.RemoteMcpEndpoint;
import cn.com.vastbase.vastcortex.mcp.service.RemoteMcpService;
import cn.com.vastbase.vastcortex.mcp.support.McpDefaults;
import cn.com.vastbase.vastcortex.auth.model.UserRole;
import cn.com.vastbase.vastcortex.interceptor.RequireRoles;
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
import java.util.Map;

@RestController
@RequestMapping("/api/v1/admin/remote-mcp")
public class RemoteMcpAdminController {

    private static final String MASKED_API_KEY = "****";

    private final RemoteMcpService remoteMcpService;

    public RemoteMcpAdminController(RemoteMcpService remoteMcpService) {
        this.remoteMcpService = remoteMcpService;
    }

    /** 列表只读：user 可见，不可写登记。 */
    @RequireRoles({UserRole.USER, UserRole.ADMIN, UserRole.SUPERADMIN})
    @GetMapping
    public List<RemoteMcpResponse> list() {
        List<RemoteMcpEndpoint> rows = remoteMcpService.list();
        Map<String, List<String>> annotations = remoteMcpService.listProjectAnnotations();
        List<RemoteMcpResponse> out = new ArrayList<>(rows.size());
        for (RemoteMcpEndpoint row : rows) {
            RemoteMcpResponse response = toResponse(row, true);
            response.setProjects(annotations.getOrDefault(row.getId(), List.of()));
            out.add(response);
        }
        return out;
    }

    @RequireRoles({UserRole.USER, UserRole.ADMIN, UserRole.SUPERADMIN})
    @GetMapping("/{id}")
    public RemoteMcpResponse get(@PathVariable String id) {
        RemoteMcpResponse response = toResponse(remoteMcpService.get(id), false);
        response.setProjects(remoteMcpService.listProjects(id));
        return response;
    }

    /** 项目标注为仅登记语义：不影响 mcpServers[] 下发，也不递增 revision。admin+。 */
    @RequireRoles({UserRole.ADMIN, UserRole.SUPERADMIN})
    @PutMapping("/{id}/projects")
    public RemoteMcpResponse saveProjects(@PathVariable String id,
                                          @Valid @RequestBody ResourceProjectsRequest request) {
        remoteMcpService.saveProjects(id, request.getProjects());
        return get(id);
    }

    @RequireRoles(UserRole.SUPERADMIN)
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public RemoteMcpResponse create(@Valid @RequestBody RemoteMcpWriteRequest request) {
        return toResponse(remoteMcpService.create(toEndpoint(null, request)), false);
    }

    @RequireRoles(UserRole.SUPERADMIN)
    @PutMapping("/{id}")
    public RemoteMcpResponse update(@PathVariable String id,
                                    @Valid @RequestBody RemoteMcpWriteRequest request) {
        return toResponse(remoteMcpService.update(toEndpoint(id, request)), false);
    }

    @RequireRoles({UserRole.USER, UserRole.ADMIN, UserRole.SUPERADMIN})
    @PostMapping("/{id}/probe")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void refreshProbe(@PathVariable String id) {
        remoteMcpService.refreshProbe(id);
    }

    @RequireRoles(UserRole.SUPERADMIN)
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String id) {
        remoteMcpService.delete(id);
    }

    private static RemoteMcpEndpoint toEndpoint(String id, RemoteMcpWriteRequest request) {
        RemoteMcpEndpoint row = new RemoteMcpEndpoint();
        row.setId(id);
        row.setName(request.getName().trim());
        row.setDescription(McpDefaults.descriptionOrNull(request.getDescription()));
        row.setEndpoint(request.getEndpoint().trim());
        row.setProtocol(McpDefaults.protocolOrDefault(request.getProtocol()));
        row.setStatus(McpDefaults.statusOrDefault(request.getStatus()));
        row.setTimeout(McpDefaults.timeoutOrDefault(request.getTimeout()));
        row.setHeaders(request.getHeaders());
        row.setApiKey(request.getApiKey());
        return row;
    }

    private static RemoteMcpResponse toResponse(RemoteMcpEndpoint row, boolean maskKey) {
        String apiKey = row.getApiKey();
        if (maskKey && apiKey != null && !apiKey.isBlank()) {
            apiKey = MASKED_API_KEY;
        }
        return RemoteMcpResponse.from(row, apiKey);
    }
}
