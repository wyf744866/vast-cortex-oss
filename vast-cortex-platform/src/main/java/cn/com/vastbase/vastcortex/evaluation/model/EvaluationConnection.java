package cn.com.vastbase.vastcortex.evaluation.model;

import cn.com.vastbase.vastcortex.common.probe.model.ConnectionProbeFields;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeCasRow;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeStatus;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeWriteDecision;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * 评测系统连接。只登记地址和密钥，不转发 trace。
 * {@code secretKey} 在内存中为明文，仅入库前加密。
 * {@code projects} 为绑定的 API Key 项目名（{@code vc_api_key.name}）。
 */
public class EvaluationConnection implements ProbeCasRow {

    public static final String TYPE_LANGFUSE = "langfuse";

    private String id;
    private String name;
    private String type = TYPE_LANGFUSE;
    private String baseUrl;
    private String publicKey;
    private String secretKey;
    private boolean enabled;
    private Instant updatedAt;
    private List<String> projects = new ArrayList<>();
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

    public String getPublicKey() {
        return publicKey;
    }

    public void setPublicKey(String publicKey) {
        this.publicKey = publicKey;
    }

    public String getSecretKey() {
        return secretKey;
    }

    public void setSecretKey(String secretKey) {
        this.secretKey = secretKey;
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

    public List<String> getProjects() {
        return projects;
    }

    public void setProjects(List<String> projects) {
        if (projects == null) {
            this.projects = new ArrayList<>();
            return;
        }
        this.projects = projects;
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
