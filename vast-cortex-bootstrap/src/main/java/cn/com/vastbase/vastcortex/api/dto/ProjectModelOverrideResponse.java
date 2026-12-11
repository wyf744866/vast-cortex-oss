package cn.com.vastbase.vastcortex.api.dto;

import cn.com.vastbase.vastcortex.api.dto.ProjectMatrixResponse.ModelsView;
import cn.com.vastbase.vastcortex.llm.service.ProjectModelOverrideService.ProjectModelOverrides;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 模型按项目覆盖响应：项目 + 五键覆盖视图。
 *
 * <p>五键映射只存在于 {@link ModelsView#of}（与矩阵行同源），本类只做组合，
 * 形状与矩阵行的 models 段一致：{@code {"project":..., "models":{"default":...,"embedding":...}}}。
 */
@Schema(description = "模型按项目覆盖；各键 null 表示系统默认，usable=false 表示覆盖已失效")
public class ProjectModelOverrideResponse {

    @Schema(description = "项目名（API Key name）")
    private String project;

    @Schema(description = "五键覆盖视图，与矩阵行 models 段同构")
    private ModelsView models = new ModelsView();

    public static ProjectModelOverrideResponse from(ProjectModelOverrides row) {
        ProjectModelOverrideResponse out = new ProjectModelOverrideResponse();
        out.project = row.getProject();
        out.models = ModelsView.of(row);
        return out;
    }

    public String getProject() {
        return project;
    }

    public ModelsView getModels() {
        return models;
    }
}
