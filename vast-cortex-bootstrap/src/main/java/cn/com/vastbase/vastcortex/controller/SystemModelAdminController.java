package cn.com.vastbase.vastcortex.controller;

import cn.com.vastbase.vastcortex.api.dto.SystemModelAssignRequest;
import cn.com.vastbase.vastcortex.api.dto.SystemModelResponse;
import cn.com.vastbase.vastcortex.llm.entity.SystemModel;
import cn.com.vastbase.vastcortex.llm.model.SystemModelKind;
import cn.com.vastbase.vastcortex.llm.model.SystemModelSpec;
import cn.com.vastbase.vastcortex.llm.service.SystemModelService;
import cn.com.vastbase.vastcortex.auth.model.UserRole;
import cn.com.vastbase.vastcortex.interceptor.RequireRoles;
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

@RestController
@RequestMapping("/api/v1/admin/system-models")
public class SystemModelAdminController {

    private final SystemModelService systemModelService;

    public SystemModelAdminController(SystemModelService systemModelService) {
        this.systemModelService = systemModelService;
    }

    @RequireRoles({UserRole.USER, UserRole.ADMIN, UserRole.SUPERADMIN})
    @GetMapping
    public List<SystemModelResponse> list() {
        List<SystemModel> rows = systemModelService.list();
        List<SystemModelResponse> out = new ArrayList<>(rows.size());
        for (SystemModel row : rows) {
            out.add(SystemModelResponse.from(row));
        }
        return out;
    }

    /**
     * 新建自定义对话别名。别名已存在或为保留名时失败，避免「新增」覆盖已有指定。
     */
    @RequireRoles(UserRole.SUPERADMIN)
    @PostMapping("/{alias}")
    @ResponseStatus(HttpStatus.CREATED)
    public SystemModelResponse create(@PathVariable String alias,
                                      @RequestBody SystemModelAssignRequest request) {
        SystemModelSpec spec = toSpec(alias, request);
        systemModelService.create(spec);
        return SystemModelResponse.from(spec);
    }

    /**
     * 更新一条别名（含首次为保留名落库）。未传 description 时保留库内原值。
     */
    @RequireRoles(UserRole.SUPERADMIN)
    @PutMapping("/{alias}")
    public SystemModelResponse assign(@PathVariable String alias,
                                      @RequestBody SystemModelAssignRequest request) {
        SystemModelSpec spec = toSpec(alias, request);
        systemModelService.assign(spec);
        return SystemModelResponse.from(spec);
    }

    @RequireRoles(UserRole.SUPERADMIN)
    @DeleteMapping("/{alias}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@PathVariable String alias) {
        systemModelService.remove(alias);
    }

    private static SystemModelSpec toSpec(String alias, SystemModelAssignRequest request) {
        SystemModelKind kind = null;
        if (request.getKind() != null && !request.getKind().isBlank()) {
            kind = SystemModelKind.fromValue(request.getKind());
        }
        return SystemModelSpec.of(
                alias,
                kind,
                request.getRequiresVision(),
                request.getDescription(),
                request.getModelId(),
                request.getFallbacks());
    }
}
