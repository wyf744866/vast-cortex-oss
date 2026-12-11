package cn.com.vastbase.vastcortex.api.dto;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteKnowledgeConnection;
import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.ArrayList;
import java.util.List;

/**
 * 远程知识连接管理面响应。
 */
@Schema(description = "远程知识连接（RAGFlow）响应；列表接口对 apiKey 脱敏")
public class RemoteKnowledgeResponse {

    @Schema(description = "连接 ID")
    private String id;

    @Schema(description = "展示名称")
    private String name;

    @Schema(description = "类型，当前仅 ragflow", example = "ragflow")
    private String type;

    @Schema(description = "RAGFlow 服务 Base URL")
    private String baseUrl;

    @Schema(description = "API Key；列表接口脱敏，详情可回显明文以便编辑")
    private String apiKey;

    @Schema(description = "是否启用；禁用连接不参与 runtime 下发与定时探活")
    private boolean enabled;

    @JsonUnwrapped
    @Schema(description = "探活结果；字段平铺为顶层 JSON 键")
    private ProbeView probe = new ProbeView();

    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    @Schema(description = "项目关联（空 = 全项目下发）；仅管理面且非空时序列化，runtime 下发不带")
    private List<String> projects = new ArrayList<>();

    public static RemoteKnowledgeResponse of(String id, String name, String type, String baseUrl,
                                             String apiKey, boolean enabled) {
        RemoteKnowledgeResponse row = new RemoteKnowledgeResponse();
        row.id = id;
        row.name = name;
        row.type = type;
        row.baseUrl = baseUrl;
        row.apiKey = apiKey;
        row.enabled = enabled;
        return row;
    }

    public static RemoteKnowledgeResponse from(RemoteKnowledgeConnection connection, String apiKey) {
        RemoteKnowledgeResponse row = of(
                connection.getId(),
                connection.getName(),
                connection.getType(),
                connection.getBaseUrl(),
                apiKey,
                connection.isEnabled());
        row.probe = ProbeView.of(connection.getProbe());
        return row;
    }

    public ProbeView getProbe() {
        return probe;
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getType() {
        return type;
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    public String getApiKey() {
        return apiKey;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public List<String> getProjects() {
        return projects;
    }

    public void setProjects(List<String> projects) {
        this.projects = projects;
    }
}
