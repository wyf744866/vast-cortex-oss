package cn.com.vastbase.vastcortex.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

/**
 * 统一模型注册请求（胖 DTO）。{@code modelType} 必填，仅从 body 读取。
 * <p>
 * {@code name/baseUrl/model} 必填；{@code apiKey} 可空（本地模型等可不填）；{@code id} 可空。
 * chat 专属：{@code temperature}；embedding 专属：{@code dimensions}。
 * 由对应 {@code ModelTypeHandler} 校验有效字段。
 */
@Schema(description = "注册模型请求（chat/embedding/rerank/ocr）；modelType 仅认 body")
public class ModelCreateRequest {

    @Schema(description = "模型 ID，留空则由后端生成", example = "openai-main")
    private String id;

    @Schema(description = "展示名称", requiredMode = Schema.RequiredMode.REQUIRED, example = "主对话模型")
    @NotBlank
    private String name;

    @Schema(description = "模型类型：chat 或 embedding", requiredMode = Schema.RequiredMode.REQUIRED,
            example = "chat")
    @NotBlank
    private String modelType;

    @Schema(description = "供应商 ID。地址跟供应商；密钥默认同供应商，可在模型上覆盖",
            requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank
    private String providerId;

    @Schema(description = "已废弃。连接以供应商为准，传入也不落库",
            example = "https://api.openai.com/v1")
    private String baseUrl;

    @Schema(description = "路径风格：auto（默认，baseUrl 后拼 /v1）或 plain（不拼版本段，自部署模型无 /v1 前缀时用）",
            example = "auto", defaultValue = "auto")
    private String pathStyle;

    @Schema(description = "OCR 调用方式：openai（OpenAI 兼容模式）或 multipart（multipart文件模式）；仅 ocr 有意义；新建默认 openai",
            example = "openai")
    private String ocrStyle;

    @Schema(description = "multipart 表单文件字段名，仅 ocrStyle=multipart 有意义；默认 file",
            example = "file")
    private String multipartField;

    @Schema(description = "可选的模型独立 API Key；不填则用供应商密钥。掩码不得当新密钥写入", example = "sk-xxxx")
    private String apiKey;

    @Schema(description = "模型标识", requiredMode = Schema.RequiredMode.REQUIRED, example = "gpt-4o")
    @NotBlank
    private String model;

    @Schema(description = "采样温度，通常 0~2，仅 chat 有意义", example = "0.2")
    private Double temperature;

    @Schema(description = "向量维度，仅 embedding 有意义，可空", example = "1536")
    private Integer dimensions;

    @Schema(description = "上下文窗口 token 数，仅 chat 有意义；省略表示未配置", example = "128000")
    private Integer contextWindowTokens;

    private Boolean vision;
    private Boolean enabled;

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
}
