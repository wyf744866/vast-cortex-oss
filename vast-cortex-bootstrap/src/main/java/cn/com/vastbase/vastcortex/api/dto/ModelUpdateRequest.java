package cn.com.vastbase.vastcortex.api.dto;

import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import cn.com.vastbase.vastcortex.llm.model.OcrStyle;
import cn.com.vastbase.vastcortex.llm.model.PathStyle;
import cn.com.vastbase.vastcortex.llm.support.SecretWriteGuard;
import io.swagger.v3.oas.annotations.media.Schema;
import org.apache.commons.lang3.StringUtils;

/**
 * 统一模型更新请求（胖 DTO，部分更新）。
 * <p>
 * 字段为 {@code null/空白} 表示不修改；{@code apiKey} 为空或掩码时保留原密钥。
 * 清除模型独立密钥请传 {@code clearApiKeyOverride=true}，不要靠空串歧义。
 * 若携带 {@code modelType} 且与已有记录不一致，服务端拒绝（不可改类型）。
 */
@Schema(description = "修改模型请求，部分更新；不可通过本接口变更 modelType")
public class ModelUpdateRequest {

    @Schema(description = "展示名称，null 表示不修改", example = "主对话模型")
    private String name;

    @Schema(description = "模型类型，可选；若提供则必须与已有记录一致", example = "chat")
    private String modelType;

    @Schema(description = "OpenAI 兼容的服务地址，空白表示不修改", example = "https://api.openai.com/v1")
    private String baseUrl;

    @Schema(description = "路径风格：auto 或 plain，null 表示不修改", example = "plain")
    private String pathStyle;

    @Schema(description = "OCR 调用方式：openai 或 multipart，null 表示不修改", example = "multipart")
    private String ocrStyle;

    @Schema(description = "multipart 表单字段名，null 表示不修改", example = "file")
    private String multipartField;

    @Schema(description = "API Key，空白或掩码表示保留；清除覆盖请传 clearApiKeyOverride=true", example = "sk-xxxx")
    private String apiKey;

    @Schema(description = "模型标识，空白表示不修改", example = "gpt-4o")
    private String model;

    @Schema(description = "采样温度，通常 0~2，null 表示不修改（仅 chat）", example = "0.2")
    private Double temperature;

    @Schema(description = "向量维度，null 表示不修改（仅 embedding）", example = "1536")
    private Integer dimensions;

    @Schema(description = "上下文窗口 token 数，null 表示不修改；传 0 清除（仅 chat）", example = "128000")
    private Integer contextWindowTokens;

    private String providerId;
    private Boolean vision;
    private Boolean enabled;

    @Schema(description = "true 时清除模型独立 API Key，改用供应商密钥")
    private Boolean clearApiKeyOverride;

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getModelType() {
        return modelType;
    }

    public void setModelType(String modelType) {
        this.modelType = modelType;
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    public String getPathStyle() {
        return pathStyle;
    }

    public void setPathStyle(String pathStyle) {
        this.pathStyle = pathStyle;
    }

    public String getOcrStyle() {
        return ocrStyle;
    }

    public void setOcrStyle(String ocrStyle) {
        this.ocrStyle = ocrStyle;
    }

    public String getMultipartField() {
        return multipartField;
    }

    public void setMultipartField(String multipartField) {
        this.multipartField = multipartField;
    }

    public String getApiKey() {
        return apiKey;
    }

    public void setApiKey(String apiKey) {
        this.apiKey = apiKey;
    }

    public String getModel() {
        return model;
    }

    public void setModel(String model) {
        this.model = model;
    }

    public Double getTemperature() {
        return temperature;
    }

    public void setTemperature(Double temperature) {
        this.temperature = temperature;
    }

    public Integer getDimensions() {
        return dimensions;
    }

    public void setDimensions(Integer dimensions) {
        this.dimensions = dimensions;
    }

    public Integer getContextWindowTokens() {
        return contextWindowTokens;
    }

    public void setContextWindowTokens(Integer contextWindowTokens) {
        this.contextWindowTokens = contextWindowTokens;
    }

    public void applyCommonUpdate(ModelConfig cfg) {
        if (this.name != null) {
            cfg.setName(this.name);
        }
        if (StringUtils.isNotBlank(this.baseUrl)) {
            cfg.setBaseUrl(this.baseUrl);
        }
        if (this.pathStyle != null) {
            cfg.setPathStyle(PathStyle.parseStrict(this.pathStyle));
        }
        if (this.ocrStyle != null) {
            OcrStyle parsed = OcrStyle.parseStrict(this.ocrStyle);
            if (parsed != null) {
                cfg.setOcrStyle(parsed);
            }
        }
        if (this.multipartField != null) {
            cfg.setMultipartField(this.multipartField);
        }
        if (Boolean.TRUE.equals(this.clearApiKeyOverride)) {
            cfg.setApiKey(null);
        } else if (!SecretWriteGuard.shouldKeepExisting(this.apiKey)) {
            cfg.setApiKey(this.apiKey.trim());
        }
        if (StringUtils.isNotBlank(this.model)) {
            cfg.setModel(this.model);
        }
        if (this.providerId != null) {
            cfg.setProviderId(this.providerId);
        }
        if (this.vision != null) {
            cfg.setVision(this.vision);
        }
        if (this.enabled != null) {
            cfg.setEnabled(this.enabled);
        }
    }

    public String getProviderId() {
        return providerId;
    }

    public void setProviderId(String providerId) {
        this.providerId = providerId;
    }

    public Boolean getVision() {
        return vision;
    }

    public void setVision(Boolean vision) {
        this.vision = vision;
    }

    public Boolean getEnabled() {
        return enabled;
    }

    public void setEnabled(Boolean enabled) {
        this.enabled = enabled;
    }

    public Boolean getClearApiKeyOverride() {
        return clearApiKeyOverride;
    }

    public void setClearApiKeyOverride(Boolean clearApiKeyOverride) {
        this.clearApiKeyOverride = clearApiKeyOverride;
    }
}
