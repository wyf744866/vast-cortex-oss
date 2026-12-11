package cn.com.vastbase.vastcortex.api.dto;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import cn.com.vastbase.vastcortex.evaluation.model.EvaluationConnection;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.ArrayList;
import java.util.List;

/**
 * 评测连接管理面响应。
 */
@Schema(description = "评测连接（Langfuse）响应；列表接口对 secretKey 脱敏")
public class EvaluationResponse {

    @Schema(description = "连接 ID")
    private String id;

    @Schema(description = "展示名称")
    private String name;

    @Schema(description = "类型，当前仅 langfuse", example = "langfuse")
    private String type;

    @Schema(description = "Langfuse 服务 Base URL", example = "https://cloud.langfuse.com")
    private String baseUrl;

    @Schema(description = "Public Key（pk）")
    private String publicKey;

    @Schema(description = "Secret Key（sk）；列表接口脱敏为 ****，详情可回显明文以便编辑")
    private String secretKey;

    @Schema(description = "是否启用；禁用连接不参与 runtime 下发与定时探活")
    private boolean enabled;

    @Schema(description = "绑定的 API Key 项目名列表；未绑定则不对任何 runtime 可见")
    private List<String> projects = new ArrayList<>();

    @JsonUnwrapped
    @Schema(description = "探活结果；字段平铺为顶层 JSON 键")
    private ProbeView probe = new ProbeView();

    public static EvaluationResponse of(String id, String name, String type, String baseUrl,
                                        String publicKey, String secretKey, boolean enabled,
                                        List<String> projects) {
        EvaluationResponse row = new EvaluationResponse();
        row.id = id;
        row.name = name;
        row.type = type;
        row.baseUrl = baseUrl;
        row.publicKey = publicKey;
        row.secretKey = secretKey;
        row.enabled = enabled;
        if (projects == null) {
            row.projects = new ArrayList<>();
        } else {
            row.projects = projects;
        }
        return row;
    }

    public static EvaluationResponse from(EvaluationConnection connection, String secretKey) {
        EvaluationResponse row = of(
                connection.getId(),
                connection.getName(),
                connection.getType(),
                connection.getBaseUrl(),
                connection.getPublicKey(),
                secretKey,
                connection.isEnabled(),
                connection.getProjects());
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

    public String getPublicKey() {
        return publicKey;
    }

    public String getSecretKey() {
        return secretKey;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public List<String> getProjects() {
        return projects;
    }

}
