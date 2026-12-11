package cn.com.vastbase.vastcortex.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

import java.util.List;

/**
 * 资源（远程知识 / MCP）项目标注写入请求。覆盖式：空列表即清空标注。
 */
@Schema(description = "项目标注写入；覆盖式，空列表即清空")
public class ResourceProjectsRequest {

    @NotNull
    @Schema(description = "项目名列表（vc_api_key.name）", requiredMode = Schema.RequiredMode.REQUIRED)
    private List<String> projects;

    public List<String> getProjects() {
        return projects;
    }

    public void setProjects(List<String> projects) {
        this.projects = projects;
    }
}
