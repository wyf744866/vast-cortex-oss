package cn.com.vastbase.vastcortex.api.dto;

import cn.com.vastbase.vastcortex.llm.entity.LlmProvider;
import cn.com.vastbase.vastcortex.llm.support.ProviderHeaders;
import cn.com.vastbase.vastcortex.llm.support.SecretWriteGuard;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.Map;

/**
 * LLM 供应商管理面响应。
 */
@Schema(description = "LLM 供应商响应；列表接口可对 apiKey 脱敏")
public class LlmProviderResponse {

    @Schema(description = "供应商 ID")
    private String id;

    @Schema(description = "展示名称")
    private String name;

    @Schema(description = "OpenAI 兼容 Base URL")
    private String baseUrl;

    @Schema(description = "API Key；列表接口可脱敏为 ****")
    private String apiKey;

    @Schema(description = "内置模板标识；自定义供应商为 null")
    private String templateId;

    @Schema(description = "静态出站 HTTP 头；敏感键值为掩码")
    private Map<String, String> headers;

    public static LlmProviderResponse from(LlmProvider row, boolean maskKey) {
        LlmProviderResponse view = new LlmProviderResponse();
        view.id = row.getId();
        view.name = row.getName();
        view.baseUrl = row.getBaseUrl();
        String apiKey = row.getApiKey();
        if (maskKey && apiKey != null && !apiKey.isBlank()) {
            apiKey = SecretWriteGuard.PROVIDER_MASK;
        }
        view.apiKey = apiKey;
        view.templateId = row.getTemplateId();
        view.headers = maskKey ? ProviderHeaders.redact(row.getHeaders()) : row.getHeaders();
        return view;
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    public String getApiKey() {
        return apiKey;
    }

    public String getTemplateId() {
        return templateId;
    }

    public Map<String, String> getHeaders() {
        return headers;
    }
}
