package cn.com.vastbase.vastcortex.api.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

/**
 * API Key 管理面响应。
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "API Key 响应；列表不含明文，创建 / 详情可含 plainKey 与 apiBaseUrl")
public class ApiKeyResponse {

    @Schema(description = "API Key ID")
    private String id;

    @Schema(description = "项目 / Key 名称")
    private String name;

    @Schema(description = "密钥前缀（用于列表识别）")
    private String keyPrefix;

    @Schema(description = "创建时间")
    private Instant createdAt;

    /** 创建 / 详情接口返回。 */
    @Schema(description = "明文密钥；仅创建 / 详情返回")
    private String plainKey;

    /** 创建 / 详情接口返回：供外部平台配置的业务面 Base。 */
    @Schema(description = "业务面 Base URL；仅创建 / 详情返回")
    private String apiBaseUrl;

    @Schema(description = "该项目关联资源摘要（矩阵单行）；仅详情返回")
    private ProjectMatrixResponse resources;

    public static ApiKeyResponse ofListItem(String id, String name, String keyPrefix, Instant createdAt) {
        ApiKeyResponse r = new ApiKeyResponse();
        r.id = id;
        r.name = name;
        r.keyPrefix = keyPrefix;
        r.createdAt = createdAt;
        return r;
    }

    public static ApiKeyResponse ofDetail(
            String id, String name, String keyPrefix, String plainKey, String apiBaseUrl) {
        ApiKeyResponse r = new ApiKeyResponse();
        r.id = id;
        r.name = name;
        r.keyPrefix = keyPrefix;
        r.plainKey = plainKey;
        r.apiBaseUrl = apiBaseUrl;
        return r;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getKeyPrefix() {
        return keyPrefix;
    }

    public void setKeyPrefix(String keyPrefix) {
        this.keyPrefix = keyPrefix;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public String getPlainKey() {
        return plainKey;
    }

    public void setPlainKey(String plainKey) {
        this.plainKey = plainKey;
    }

    public String getApiBaseUrl() {
        return apiBaseUrl;
    }

    public void setApiBaseUrl(String apiBaseUrl) {
        this.apiBaseUrl = apiBaseUrl;
    }

    public ProjectMatrixResponse getResources() {
        return resources;
    }

    public void setResources(ProjectMatrixResponse resources) {
        this.resources = resources;
    }
}
