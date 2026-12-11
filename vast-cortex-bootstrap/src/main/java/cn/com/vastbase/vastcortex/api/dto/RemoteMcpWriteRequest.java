package cn.com.vastbase.vastcortex.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

/**
 * 远程 MCP 端点创建 / 更新请求。
 */
@Schema(description = "远程 MCP 端点写入请求；更新时 apiKey 为空则保留原密钥")
public class RemoteMcpWriteRequest {

    @NotBlank
    @Schema(description = "展示名称", requiredMode = Schema.RequiredMode.REQUIRED)
    private String name;

    @Schema(description = "描述")
    private String description;

    @NotBlank
    @Schema(description = "MCP 服务 URL", requiredMode = Schema.RequiredMode.REQUIRED)
    private String endpoint;

    @Schema(description = "传输协议：streamable_http 或 sse", example = "streamable_http")
    private String protocol;

    @Schema(description = "状态：enabled / disabled 等")
    private String status;

    @Schema(description = "调用超时（秒）")
    private Integer timeout;

    @Schema(description = "额外请求头 JSON（可选）")
    private String headers;

    @Schema(description = "API Key（可选）；更新时为空则保留原密钥")
    private String apiKey;

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getEndpoint() {
        return endpoint;
    }

    public void setEndpoint(String endpoint) {
        this.endpoint = endpoint;
    }

    public String getProtocol() {
        return protocol;
    }

    public void setProtocol(String protocol) {
        this.protocol = protocol;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Integer getTimeout() {
        return timeout;
    }

    public void setTimeout(Integer timeout) {
        this.timeout = timeout;
    }

    public String getHeaders() {
        return headers;
    }

    public void setHeaders(String headers) {
        this.headers = headers;
    }

    public String getApiKey() {
        return apiKey;
    }

    public void setApiKey(String apiKey) {
        this.apiKey = apiKey;
    }
}
