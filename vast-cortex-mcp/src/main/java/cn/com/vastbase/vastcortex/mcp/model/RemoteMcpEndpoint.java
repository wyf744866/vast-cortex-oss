package cn.com.vastbase.vastcortex.mcp.model;

import cn.com.vastbase.vastcortex.common.probe.model.ConnectionProbeFields;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeCasRow;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeStatus;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeWriteDecision;
import cn.com.vastbase.vastcortex.mcp.support.McpDefaults;

import java.time.Instant;

/**
 * MCP 服务器登记。headers 与 apiKey 可空；{@code apiKey} 在内存中为明文，仅入库前加密。
 * 登记可供本进程内部 MCP 客户端引用（探活 / tools/call）；不托管 server、不代理端侧流量。
 */
public class RemoteMcpEndpoint implements ProbeCasRow {

    private String id;
    private String name;
    private String description;
    private String endpoint;
    private String protocol = McpDefaults.PROTOCOL_HTTP;
    private String status = McpDefaults.STATUS_ENABLED;
    private int timeout = McpDefaults.DEFAULT_TIMEOUT_SECONDS;
    private String headers;
    private String apiKey;
    private Instant updatedAt;
    private final ConnectionProbeFields probe = new ConnectionProbeFields();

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

    public int getTimeout() {
        return timeout;
    }

    public void setTimeout(int timeout) {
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

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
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
}
