package cn.com.vastbase.vastcortex.api.dto;

import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import cn.com.vastbase.vastcortex.llm.model.ModelType;
import cn.com.vastbase.vastcortex.llm.support.SecretWriteGuard;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

/**
 * 模型响应。独立 API Key 脱敏；无覆盖时为空串。扁平字段对应 DB JSON config。
 */
@Schema(description = "模型配置响应；独立 API Key 脱敏为 ********，未覆盖则为空")
public class LlmModelResponse {

    private static final String MASKED_API_KEY = SecretWriteGuard.MODEL_MASK;

    /**
     * 旧上游 {@code m.role === 'main'} 严格全等。必须是这个小写字面量。
     * 与 {@code active} 同为临时兼容，上游改造完成后一起删除。
     */
    public static final String ROLE_MAIN = "main";

    @Schema(description = "模型 ID", example = "openai-main")
    private String id;

    @Schema(description = "展示名称", example = "主对话模型")
    private String name;

    @Schema(description = "模型类型：chat 或 embedding", example = "chat")
    private String modelType;

    @Schema(description = "OpenAI 兼容的服务地址（来自关联供应商，目录本身不存连接）",
            example = "https://api.openai.com/v1")
    private String baseUrl;

    @Schema(description = "路径风格：auto（拼 /v1）或 plain（不拼版本段）", example = "auto")
    private String pathStyle;

    @Schema(description = "OCR 调用方式：openai / multipart（仅 ocr）", example = "openai")
    private String ocrStyle;

    @Schema(description = "multipart 表单字段名（仅 ocr multipart）", example = "file")
    private String multipartField;

    @Schema(description = "API Key，有独立密钥时脱敏为 ********，否则为空", example = "********")
    private String apiKey = "";

    @Schema(description = "模型标识", example = "gpt-4o")
    private String model;

    @Schema(description = "采样温度（仅 chat 模型有意义）", example = "0.2")
    private Double temperature;

    @Schema(description = "向量维度（仅 embedding 模型有意义）", example = "1536")
    private Integer dimensions;

    @Schema(description = "上下文窗口 token 数（仅 chat；未配置为 null）", example = "128000")
    private Integer contextWindowTokens;

    @Schema(description = "所属供应商 ID")
    private String providerId;

    @Schema(description = "是否支持视觉（看图）")
    private boolean vision;

    @Schema(description = "是否启用")
    private boolean enabled = true;

    /**
     * 临时兼容旧上游，上游改造完成后与 {@link #role} 一起删除。
     * JSON 布尔，不能是字符串 {@code "true"}。由调用方按系统主别名传入。
     */
    @Schema(description = "临时兼容：是否为该类型当前主别名（JSON 布尔）。上游改造后删除")
    private boolean active;

    /**
     * 临时兼容旧上游，上游改造完成后与 {@link #active} 一起删除。
     * 仅 chat 且 {@code active} 时为小写 {@link #ROLE_MAIN}，其余为 null，
     * 避免 embedding / rerank / ocr 主别名也被认成主模型。
     */
    @Schema(description = "临时兼容：当前 chat 主模型为小写 main，其余为空。上游改造后删除")
    private String role;

    @Schema(description = "最近一次点测连通状态：UNPROBED / OK / AUTH_FAILED / UNREACHABLE / BAD_RESPONSE 等")
    private String probeStatus;

    @Schema(description = "最近一次点测失败原因（成功时为 null；已脱敏）")
    private String probeMessage;

    @Schema(description = "最近一次点测时间（成功或失败均更新）")
    private Instant lastProbeAt;

    @Schema(description = "最近一次点测成功时间")
    private Instant lastOkAt;

    public static LlmModelResponse from(ModelConfig config) {
        return from(config, false);
    }

    public static LlmModelResponse from(ModelConfig config, boolean active) {
        LlmModelResponse r = new LlmModelResponse();
        r.id = config.getId();
        r.name = config.getName();
        ModelType type = config.getModelType() == null ? ModelType.CHAT : config.getModelType();
        r.modelType = type.configValue();
        r.baseUrl = config.getBaseUrl();
        r.pathStyle = config.getPathStyle().configValue();
        if (type == ModelType.OCR) {
            // 存量未显式选风格保持 null，避免控制台误以为已落盘风格
            if (config.getOcrStyle() != null) {
                r.ocrStyle = config.getOcrStyle().configValue();
            }
            // 与风格解耦回显，openai↔multipart 往返不丢自定义字段名
            r.multipartField = config.resolveMultipartField();
        }
        String apiKey = config.getApiKey();
        if (apiKey != null && !apiKey.isBlank()) {
            r.apiKey = MASKED_API_KEY;
        } else {
            r.apiKey = "";
        }
        r.model = config.getModel();
        r.temperature = config.getTemperature();
        r.dimensions = config.getDimensions();
        if (type.isChat()) {
            r.contextWindowTokens = config.getContextWindowTokens();
        }
        r.providerId = config.getProviderId();
        r.vision = config.isVision();
        r.enabled = config.isEnabled();
        r.active = active;
        if (active && type.isChat()) {
            r.role = ROLE_MAIN;
        } else {
            r.role = null;
        }
        r.probeStatus = ProbeResponseSupport.statusName(config.getProbeStatus());
        r.probeMessage = config.getProbeMessage();
        r.lastProbeAt = config.getLastProbeAt();
        r.lastOkAt = config.getLastOkAt();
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

    public boolean isVision() {
        return vision;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public String getRole() {
        return role;
    }

    public String getProbeStatus() {
        return probeStatus;
    }

    public String getProbeMessage() {
        return probeMessage;
    }

    public Instant getLastProbeAt() {
        return lastProbeAt;
    }

    public Instant getLastOkAt() {
        return lastOkAt;
    }
}
