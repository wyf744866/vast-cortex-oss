package cn.com.vastbase.vastcortex.controller;

import cn.com.vastbase.vastcortex.api.dto.ProjectMatrixResponse;
import cn.com.vastbase.vastcortex.service.ProjectResourceMatrixService;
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
 * 项目 × 资源矩阵：一行一个项目（API Key），列为模型解析 / 知识 / MCP / 评测。
 * 只读聚合，不分页（项目数 = Key 数，现场为个位数）。
 */
@Tag(name = "Project Matrix", description = "项目资源矩阵。需用户 JWT 鉴权。")
@SecurityRequirement(name = "bearerAuth")
@RequireRoles({UserRole.ADMIN, UserRole.SUPERADMIN})
@RestController
@RequestMapping("/api/v1/admin/projects")
public class ProjectMatrixController {

    private final ProjectResourceMatrixService projectResourceMatrixService;

    public ProjectMatrixController(ProjectResourceMatrixService projectResourceMatrixService) {
        this.projectResourceMatrixService = projectResourceMatrixService;
    }

    @Operation(summary = "项目 × 资源矩阵（一次全量返回）")
    @GetMapping("/matrix")
    public List<ProjectMatrixResponse> matrix() {
        return projectResourceMatrixService.rows();
    }
}
