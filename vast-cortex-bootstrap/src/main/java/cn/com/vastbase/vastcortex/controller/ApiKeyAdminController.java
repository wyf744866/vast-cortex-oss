package cn.com.vastbase.vastcortex.controller;

import cn.com.vastbase.vastcortex.api.dto.ApiKeyCreateRequest;
import cn.com.vastbase.vastcortex.api.dto.ApiKeyResponse;
import cn.com.vastbase.vastcortex.auth.service.ApiKeyAdminAppService;
import cn.com.vastbase.vastcortex.service.ProjectResourceMatrixService;
import cn.com.vastbase.vastcortex.auth.entity.ApiKeyRecord;
import cn.com.vastbase.vastcortex.auth.service.ApiKeyService;
import cn.com.vastbase.vastcortex.support.PublicApiBaseResolver;
import cn.com.vastbase.vastcortex.auth.model.UserRole;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.List;

@Tag(name = "API Keys", description = "业务面 API Key 管理。需用户 JWT 鉴权。")
@SecurityRequirement(name = "bearerAuth")
@RequireRoles({UserRole.ADMIN, UserRole.SUPERADMIN})
@RestController
@RequestMapping("/api/v1/admin/api-keys")
public class ApiKeyAdminController {

    private final ApiKeyService apiKeyService;
    private final ApiKeyAdminAppService apiKeyAdminAppService;
    private final ProjectResourceMatrixService projectResourceMatrixService;
    private final PublicApiBaseResolver publicApiBaseResolver;

    public ApiKeyAdminController(ApiKeyService apiKeyService,
                                 ApiKeyAdminAppService apiKeyAdminAppService,
                                 ProjectResourceMatrixService projectResourceMatrixService,
                                 PublicApiBaseResolver publicApiBaseResolver) {
        this.apiKeyService = apiKeyService;
        this.apiKeyAdminAppService = apiKeyAdminAppService;
        this.projectResourceMatrixService = projectResourceMatrixService;
        this.publicApiBaseResolver = publicApiBaseResolver;
    }

    @Operation(summary = "列出 API Keys（不含明文）")
    @GetMapping
    public List<ApiKeyResponse> list() {
        List<ApiKeyRecord> records = apiKeyService.list();
        List<ApiKeyResponse> out = new ArrayList<>(records.size());
        for (ApiKeyRecord r : records) {
            out.add(ApiKeyResponse.ofListItem(r.getId(), r.getName(), r.getKeyPrefix(), r.getCreatedAt()));
        }
        return out;
    }

    @Operation(summary = "创建 API Key")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiKeyResponse create(@Valid @RequestBody ApiKeyCreateRequest request, HttpServletRequest httpRequest) {
        ApiKeyService.CreatedApiKey created = apiKeyService.create(request.getName());
        return toDetail(created, httpRequest);
    }

    @Operation(summary = "查看 API Key（含明文、业务面 URL Base 与该项目关联资源摘要）")
    @GetMapping("/{id}")
    public ApiKeyResponse get(@PathVariable String id, HttpServletRequest httpRequest) {
        ApiKeyService.CreatedApiKey found = apiKeyService.get(id);
        ApiKeyResponse response = toDetail(found, httpRequest);
        projectResourceMatrixService.rowOf(found.getName())
                .ifPresent(response::setResources);
        return response;
    }

    @Operation(summary = "删除 API Key")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String id) {
        apiKeyAdminAppService.requireDeletable(id);
        apiKeyAdminAppService.delete(id);
    }

    private ApiKeyResponse toDetail(ApiKeyService.CreatedApiKey created, HttpServletRequest httpRequest) {
        return ApiKeyResponse.ofDetail(
                created.getId(),
                created.getName(),
                created.getKeyPrefix(),
                created.getPlainKey(),
                publicApiBaseResolver.resolve(httpRequest));
    }
}
