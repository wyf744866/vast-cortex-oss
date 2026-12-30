package cn.com.vastbase.vastcortex.platform.usage.dto;

/**
 * 网关用量写入请求。只含元数据，调用方不得填入 Key 原文、prompt 或响应正文。
 */
public class GatewayUsageWriteRequest {

    private String requestId;
    private String apiKeyId;
    private String apiKeyName;
    private String endpoint;
    private String requestedAlias;
    private String resolvedProvider;
    private String resolvedModel;
    private Boolean stream;
    private String status;
    private Integer httpStatus;
    private String errorCode;
    private Integer promptTokens;
    private Integer completionTokens;
    private Integer totalTokens;
    private Integer latencyMs;

    public String getRequestId() {
        return requestId;
    }

    public void setRequestId(String requestId) {
        this.requestId = requestId;
    }

    public String getApiKeyId() {
        return apiKeyId;
    }

    public void setApiKeyId(String apiKeyId) {
        this.apiKeyId = apiKeyId;
    }

    public String getApiKeyName() {
        return apiKeyName;
    }

    public void setApiKeyName(String apiKeyName) {
        this.apiKeyName = apiKeyName;
    }

    public String getEndpoint() {
        return endpoint;
    }

    public void setEndpoint(String endpoint) {
        this.endpoint = endpoint;
    }

    public String getRequestedAlias() {
        return requestedAlias;
    }

    public void setRequestedAlias(String requestedAlias) {
        this.requestedAlias = requestedAlias;
    }

    public String getResolvedProvider() {
        return resolvedProvider;
    }

    public void setResolvedProvider(String resolvedProvider) {
        this.resolvedProvider = resolvedProvider;
    }

    public String getResolvedModel() {
        return resolvedModel;
    }

    public void setResolvedModel(String resolvedModel) {
        this.resolvedModel = resolvedModel;
    }

    public Boolean getStream() {
        return stream;
    }

    public void setStream(Boolean stream) {
        this.stream = stream;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Integer getHttpStatus() {
        return httpStatus;
    }

    public void setHttpStatus(Integer httpStatus) {
        this.httpStatus = httpStatus;
    }

    public String getErrorCode() {
        return errorCode;
    }

    public void setErrorCode(String errorCode) {
        this.errorCode = errorCode;
    }

    public Integer getPromptTokens() {
        return promptTokens;
    }

    public void setPromptTokens(Integer promptTokens) {
        this.promptTokens = promptTokens;
    }

    public Integer getCompletionTokens() {
        return completionTokens;
    }

    public void setCompletionTokens(Integer completionTokens) {
        this.completionTokens = completionTokens;
    }

    public Integer getTotalTokens() {
        return totalTokens;
    }

    public void setTotalTokens(Integer totalTokens) {
        this.totalTokens = totalTokens;
    }

    public Integer getLatencyMs() {
        return latencyMs;
    }

    public void setLatencyMs(Integer latencyMs) {
        this.latencyMs = latencyMs;
    }
}
