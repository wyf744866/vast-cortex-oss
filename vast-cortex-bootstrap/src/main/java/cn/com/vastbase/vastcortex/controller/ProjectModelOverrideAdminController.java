package cn.com.vastbase.vastcortex.controller;

import cn.com.vastbase.vastcortex.api.dto.ProjectModelOverrideResponse;
import cn.com.vastbase.vastcortex.api.dto.ProjectModelOverrideWriteRequest;
import cn.com.vastbase.vastcortex.llm.service.ProjectModelOverrideService;
import cn.com.vastbase.vastcortex.llm.service.ProjectModelOverrideService.ProjectModelOverrideWrite;
import cn.com.vastbase.vastcortex.auth.model.UserRole;
import cn.com.vastbase.vastcortex.interceptor.RequireRoles;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.List;

/**
 * 模型按项目覆盖：default / vision 指向场景别名，embedding / rerank / ocr 指向目录模型。
 * 未覆盖的键走系统默认；覆盖失效不回退，由矩阵与编辑器标红处理。
 */
@Tag(name = "Project Model Overrides", description = "模型按项目覆盖（生效）。需用户 JWT 鉴权。")
@SecurityRequirement(name = "bearerAuth")
@RequireRoles({UserRole.ADMIN, UserRole.SUPERADMIN})
@RestController
@RequestMapping("/api/v1/admin/project-model-overrides")
public class ProjectModelOverrideAdminController {

    private final ProjectModelOverrideService projectModelOverrideService;

    public ProjectModelOverrideAdminController(ProjectModelOverrideService projectModelOverrideService) {
        this.projectModelOverrideService = projectModelOverrideService;
    }

    @Operation(summary = "列出全部项目的模型覆盖（仅含有覆盖行的项目）")
    @GetMapping
    public List<ProjectModelOverrideResponse> list() {
        List<ProjectModelOverrideResponse> out = new ArrayList<>();
        for (ProjectModelOverrideService.ProjectModelOverrides row : projectModelOverrideService.listAll()) {
            out.add(ProjectModelOverrideResponse.from(row));
        }
        return out;
    }

    @Operation(summary = "按项目写入覆盖；各键 null 表示清除（系统默认）。inference 键变化会递增 revision")
    @PutMapping("/{project}")
    public ProjectModelOverrideResponse save(@PathVariable String project,
                                             @RequestBody ProjectModelOverrideWriteRequest request) {
        ProjectModelOverrideWrite write = new ProjectModelOverrideWrite(
                request.getDefaultTarget(),
                request.getVisionTarget(),
                request.getEmbeddingModel(),
                request.getRerankModel(),
                request.getOcrModel());
        return ProjectModelOverrideResponse.from(projectModelOverrideService.save(project, write));
    }
}
