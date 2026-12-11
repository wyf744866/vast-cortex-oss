package cn.com.vastbase.vastcortex.llm.model;

import cn.com.vastbase.vastcortex.common.probe.model.ConnectionProbeFields;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeStatus;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeWriteDecision;
import cn.com.vastbase.vastcortex.llm.support.OcrUpstreamSupport;
import cn.com.vastbase.vastcortex.llm.support.ProviderHeaders;

import java.time.Instant;
import java.util.Map;

/**
 * 模型配置（领域对象）。API/内存用扁平字段；落库时类型专属字段序列化为 JSONB {@code config}。
 * {@code apiKey} 在内存中始终为明文，仅在入库前加密。
 */
public class ModelConfig {

    private String id;
    private String name;
    private ModelType modelType = ModelType.CHAT;
    private String baseUrl;
    private String apiKey;
    private String model;
    private Double temperature;
    private Integer dimensions;
    /**
     * chat 可选：总上下文窗口（input+output，token）。{@code null} 表示未配置，
     * 建 AgentScope Model 时回落方言表或 0。
     */
    private Integer contextWindowTokens;
    private PathStyle pathStyle = PathStyle.AUTO;
    /** OCR 专用；非 OCR 忽略。null 表示未写入（读路径按存量默认 openai）。 */
    private OcrStyle ocrStyle;
    /** multipart 表单文件字段名；空则回落 {@link OcrStyle#DEFAULT_MULTIPART_FIELD}。 */
    private String multipartField;
    private String providerId;
    /**
     * 有效 chat 方言（运行时快照字段，由 {@code ModelConnectionResolver.attach} 写入）。
     * 不落库、不进 config JSONB；目录行持久化不得以此为业务覆盖源。
     */
    private String chatDialect;
    /**
     * 供应商静态出站头（运行时快照，由 attach 写入）。不落库、不进模型 config JSONB。
     */
    private Map<String, String> headers;
    private boolean vision;
    private boolean enabled = true;
    private final ConnectionProbeFields probe = new ConnectionProbeFields();

    public ModelConfig() {
    }

    public ModelConfig(String id, String name, ModelType modelType, String baseUrl, String apiKey,
                       String model, Double temperature, Integer dimensions) {
        this.id = id;
        this.name = name;
        this.modelType = modelType == null ? ModelType.CHAT : modelType;
        this.baseUrl = baseUrl;
        this.apiKey = apiKey;
        this.model = model;
        this.temperature = temperature;
        this.dimensions = dimensions;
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

    public ModelType getModelType() {
        return modelType;
    }

    public void setModelType(ModelType modelType) {
        this.modelType = modelType == null ? ModelType.CHAT : modelType;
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

    public PathStyle getPathStyle() {
        return pathStyle == null ? PathStyle.AUTO : pathStyle;
    }

    public void setPathStyle(PathStyle pathStyle) {
        this.pathStyle = pathStyle == null ? PathStyle.AUTO : pathStyle;
    }

    public OcrStyle getOcrStyle() {
        return ocrStyle;
    }

    public void setOcrStyle(OcrStyle ocrStyle) {
        this.ocrStyle = ocrStyle;
    }

    /**
     * 解析有效 OCR 风格：已设置用设置值；未设置按存量默认 {@link OcrStyle#OPENAI}。
     */
    public OcrStyle resolveOcrStyle() {
        if (ocrStyle != null) {
            return ocrStyle;
        }
        return OcrStyle.OPENAI;
    }

    public String getMultipartField() {
        return multipartField;
    }

    public void setMultipartField(String multipartField) {
        this.multipartField = multipartField;
    }

    /**
     * multipart 表单字段名；空白回落默认 {@code file}。
     */
    public String resolveMultipartField() {
        return OcrUpstreamSupport.resolveMultipartFieldName(multipartField);
    }

    public String getProviderId() {
        return providerId;
    }

    public void setProviderId(String providerId) {
        this.providerId = providerId;
    }

    public String getChatDialect() {
        return chatDialect;
    }

    public void setChatDialect(String chatDialect) {
        this.chatDialect = chatDialect;
    }

    public Map<String, String> getHeaders() {
        return headers;
    }

    public void setHeaders(Map<String, String> headers) {
        this.headers = headers;
    }

    public boolean isVision() {
        return vision;
    }

    public void setVision(boolean vision) {
        this.vision = vision;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public ConnectionProbeFields getProbe() {
        return probe;
    }

    public ProbeStatus getProbeStatus() {
        return probe.getProbeStatus();
    }

    public void setProbeStatus(ProbeStatus probeStatus) {
        probe.setProbeStatus(probeStatus);
    }

    public String getProbeSummary() {
        return probe.getProbeSummary();
    }

    public void setProbeSummary(String probeSummary) {
        probe.setProbeSummary(probeSummary);
    }

    public String getProbeMessage() {
        return probe.getProbeMessage();
    }

    public void setProbeMessage(String probeMessage) {
        probe.setProbeMessage(probeMessage);
    }

    public int getProbeFailures() {
        return probe.getProbeFailures();
    }

    public void setProbeFailures(int probeFailures) {
        probe.setProbeFailures(probeFailures);
    }

    public Instant getLastProbeAt() {
        return probe.getLastProbeAt();
    }

    public void setLastProbeAt(Instant lastProbeAt) {
        probe.setLastProbeAt(lastProbeAt);
    }

    public Instant getLastOkAt() {
        return probe.getLastOkAt();
    }

    public void setLastOkAt(Instant lastOkAt) {
        probe.setLastOkAt(lastOkAt);
    }

    public void applyProbe(ProbeWriteDecision decision) {
        probe.apply(decision);
    }

    /**
     * 防御性拷贝，避免 runtime snapshot 与管理面领域对象共享可变别名。
     */
    public ModelConfig copy() {
        ModelConfig c = new ModelConfig(
                id, name, modelType, baseUrl, apiKey, model, temperature, dimensions);
        c.pathStyle = getPathStyle();
        c.ocrStyle = ocrStyle;
        c.multipartField = multipartField;
        c.contextWindowTokens = contextWindowTokens;
        c.providerId = providerId;
        c.chatDialect = chatDialect;
        // 不用 Map.copyOf：脏数据若含 null 值会 NPE；与 attach 同口径滤掉
        c.headers = ProviderHeaders.copyOrEmpty(headers);
        c.vision = vision;
        c.enabled = enabled;
        c.probe.setProbeStatus(probe.getProbeStatus());
        c.probe.setProbeSummary(probe.getProbeSummary());
        c.probe.setProbeMessage(probe.getProbeMessage());
        c.probe.setProbeFailures(probe.getProbeFailures());
        c.probe.setLastProbeAt(probe.getLastProbeAt());
        c.probe.setLastOkAt(probe.getLastOkAt());
        return c;
    }

}
