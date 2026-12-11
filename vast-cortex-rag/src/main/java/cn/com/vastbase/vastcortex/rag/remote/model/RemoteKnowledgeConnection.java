package cn.com.vastbase.vastcortex.rag.remote.model;

import cn.com.vastbase.vastcortex.common.probe.model.ConnectionProbeFields;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeCasRow;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeStatus;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeWriteDecision;

import java.time.Instant;

/**
 * 远程知识库来源。只登记地址和密钥，不存数据集 UUID。
 * {@code apiKey} 在内存中为明文，仅入库前加密。
 * 业务面不代理检索；管理面试搜与进程内检索的参数由调用方传入，不落本连接。
 */
public class RemoteKnowledgeConnection implements ProbeCasRow {

    private String id;
    private String name;
    private String type = RemoteKnowledgeType.RAGFLOW.getValue();
    private String baseUrl;
    private String apiKey;
    private boolean enabled;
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

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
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

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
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
