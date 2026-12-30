package cn.com.vastbase.vastcortex.platform.usage.dto;

import java.time.Instant;

/**
 * 用量查询公共条件。USER 查询时 {@code scopedUserId} 由服务端强制写入。
 */
public class UsageQuery {

    private Instant from;
    private Instant to;
    private Integer page;
    private Integer pageSize;
    private String apiKeyName;
    private String requestedAlias;
    private String endpoint;
    private String status;
    private String source;
    private String agentId;
    private String userId;
    private String scopedUserId;
    private boolean adminView;

    public Instant getFrom() {
        return from;
    }

    public void setFrom(Instant from) {
        this.from = from;
    }

    public Instant getTo() {
        return to;
    }

    public void setTo(Instant to) {
        this.to = to;
    }

    public Integer getPage() {
        return page;
    }

    public void setPage(Integer page) {
        this.page = page;
    }

    public Integer getPageSize() {
        return pageSize;
    }

    public void setPageSize(Integer pageSize) {
        this.pageSize = pageSize;
    }

    public String getApiKeyName() {
        return apiKeyName;
    }

    public void setApiKeyName(String apiKeyName) {
        this.apiKeyName = apiKeyName;
    }

    public String getRequestedAlias() {
        return requestedAlias;
    }

    public void setRequestedAlias(String requestedAlias) {
        this.requestedAlias = requestedAlias;
    }

    public String getEndpoint() {
        return endpoint;
    }

    public void setEndpoint(String endpoint) {
        this.endpoint = endpoint;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getSource() {
        return source;
    }

    public void setSource(String source) {
        this.source = source;
    }

    public String getAgentId() {
        return agentId;
    }

    public void setAgentId(String agentId) {
        this.agentId = agentId;
    }

    public String getUserId() {
        return userId;
    }

    public void setUserId(String userId) {
        this.userId = userId;
    }

    public String getScopedUserId() {
        return scopedUserId;
    }

    public void setScopedUserId(String scopedUserId) {
        this.scopedUserId = scopedUserId;
    }

    public boolean isAdminView() {
        return adminView;
    }

    public void setAdminView(boolean adminView) {
        this.adminView = adminView;
    }
}
