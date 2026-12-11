package cn.com.vastbase.vastcortex.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

import java.util.Map;

/**
 * LLM 供应商创建 / 更新请求。
 */
@Schema(description = "LLM 供应商写入请求；更新时 apiKey 为空则保留原密钥")
public class LlmProviderWriteRequest {

    @NotBlank
    @Schema(description = "展示名称", requiredMode = Schema.RequiredMode.REQUIRED)
    private String name;

    @NotBlank
    @Schema(description = "OpenAI 兼容 Base URL", example = "https://api.openai.com/v1",
            requiredMode = Schema.RequiredMode.REQUIRED)
    private String baseUrl;

    @Schema(description = "API Key；更新时为空则保留原密钥")
    private String apiKey;

    @Schema(description = "静态出站 HTTP 头；更新时省略字段保留原值，空对象清空；敏感键值为 **** 时保留库内原值")
    private Map<String, String> headers;

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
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

    public Map<String, String> getHeaders() {
        return headers;
    }

    public void setHeaders(Map<String, String> headers) {
        this.headers = headers;
    }
}
