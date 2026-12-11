package cn.com.vastbase.vastcortex.api.dto;

import cn.com.vastbase.vastcortex.rag.remote.model.RemoteKnowledgeType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

/**
 * 远程知识连接创建 / 更新请求。
 */
@Schema(description = "远程知识连接（RAGFlow）写入请求；更新时 apiKey 为空则保留原密钥")
public class RemoteKnowledgeWriteRequest {

    @NotBlank
    @Schema(description = "展示名称", requiredMode = Schema.RequiredMode.REQUIRED)
    private String name;

    @Schema(description = "类型，当前仅 ragflow", example = "ragflow")
    private String type = RemoteKnowledgeType.RAGFLOW.getValue();

    @NotBlank
    @Schema(description = "RAGFlow 服务 Base URL", requiredMode = Schema.RequiredMode.REQUIRED)
    private String baseUrl;

    @Schema(description = "API Key；更新时为空则保留原密钥")
    private String apiKey;

    @Schema(description = "是否启用；禁用连接不参与 runtime 下发与定时探活")
    private Boolean enabled;

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    public String getApiKey() {
        return apiKey;
    }

    public void setApiKey(String apiKey) {
        this.apiKey = apiKey;
    }

    public Boolean getEnabled() {
        return enabled;
    }

    public void setEnabled(Boolean enabled) {
        this.enabled = enabled;
    }
}
