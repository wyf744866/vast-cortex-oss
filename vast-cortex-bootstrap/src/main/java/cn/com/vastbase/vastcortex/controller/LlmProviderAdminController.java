package cn.com.vastbase.vastcortex.controller;

import cn.com.vastbase.vastcortex.api.dto.LlmProviderResponse;
import cn.com.vastbase.vastcortex.api.dto.LlmProviderWriteRequest;
import cn.com.vastbase.vastcortex.llm.entity.LlmProvider;
import cn.com.vastbase.vastcortex.llm.service.LlmProviderService;
import cn.com.vastbase.vastcortex.llm.support.SecretWriteGuard;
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
@RequestMapping("/api/v1/admin/providers")
public class LlmProviderAdminController {

    private final LlmProviderService providerService;

    public LlmProviderAdminController(LlmProviderService providerService) {
        this.providerService = providerService;
    }

    @RequireRoles({UserRole.USER, UserRole.ADMIN, UserRole.SUPERADMIN})
    @GetMapping
    public List<LlmProviderResponse> list() {
        List<LlmProvider> rows = providerService.list();
        List<LlmProviderResponse> out = new ArrayList<>(rows.size());
        for (LlmProvider row : rows) {
            out.add(LlmProviderResponse.from(row, true));
        }
        return out;
    }

    @RequireRoles(UserRole.SUPERADMIN)
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public LlmProviderResponse create(@Valid @RequestBody LlmProviderWriteRequest request) {
        return LlmProviderResponse.from(providerService.create(toProvider(null, request)), true);
    }

    @RequireRoles(UserRole.SUPERADMIN)
    @PutMapping("/{id}")
    public LlmProviderResponse update(@PathVariable String id,
                                      @Valid @RequestBody LlmProviderWriteRequest request) {
        return LlmProviderResponse.from(providerService.update(toProvider(id, request)), true);
    }

    @RequireRoles(UserRole.SUPERADMIN)
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String id) {
        providerService.delete(id);
    }

    @RequireRoles(UserRole.SUPERADMIN)
    @PostMapping("/{id}/test")
    public Map<String, String> test(@PathVariable String id) {
        providerService.checkConnectivity(id);
        return Map.of("providerId", id, "status", "ok");
    }

    private static LlmProvider toProvider(String id, LlmProviderWriteRequest request) {
        LlmProvider row = new LlmProvider();
        row.setId(id);
        row.setName(request.getName().trim());
        row.setBaseUrl(request.getBaseUrl().trim());
        row.setApiKey(SecretWriteGuard.normalizeIncoming(request.getApiKey()));
        row.setHeaders(request.getHeaders());
        return row;
    }
}
