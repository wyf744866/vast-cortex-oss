package cn.com.vastbase.vastcortex.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.ArrayList;
import java.util.List;

/**
 * 评测连接创建 / 更新请求。
 */
@Schema(description = "评测连接（Langfuse）写入请求；更新时 null 字段表示不修改")
public class EvaluationWriteRequest {

    @Schema(description = "展示名称")
    private String name;

    @Schema(description = "类型，当前仅 langfuse", example = "langfuse")
    private String type;

    @Schema(description = "Langfuse 服务 Base URL", example = "https://cloud.langfuse.com")
    private String baseUrl;

    @Schema(description = "Public Key（pk）")
    private String publicKey;

    @Schema(description = "Secret Key（sk）；更新时为空则保留原密钥")
    private String secretKey;

    @Schema(description = "是否启用；禁用连接不参与 runtime 下发与定时探活")
    private Boolean enabled;

    @Schema(description = "绑定的 API Key 项目名列表；未绑定则不对任何 runtime 可见")
    private List<String> projects;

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

    public String getPublicKey() {
        return publicKey;
    }

    public void setPublicKey(String publicKey) {
        this.publicKey = publicKey;
    }

    public String getSecretKey() {
        return secretKey;
    }

    public void setSecretKey(String secretKey) {
        this.secretKey = secretKey;
    }

    public Boolean getEnabled() {
        return enabled;
    }

    public void setEnabled(Boolean enabled) {
        this.enabled = enabled;
    }

    public List<String> getProjects() {
        return projects;
    }

    public void setProjects(List<String> projects) {
        this.projects = projects;
    }

    public List<String> projectsOrEmpty() {
        if (projects == null) {
            return new ArrayList<>();
        }
        return projects;
    }
}
