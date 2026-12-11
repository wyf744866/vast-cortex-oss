package cn.com.vastbase.vastcortex.rag.remote.entity;

import cn.com.vastbase.vastcortex.common.probe.model.ConnectionProbeFields;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeStatus;
import cn.com.vastbase.vastcortex.common.typehandler.JsonbStringTypeHandler;
import cn.com.vastbase.vastcortex.llm.service.LlmCryptoService;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteKnowledgeConnection;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.Instant;

/**
 * 知识库连接表行（vc_remote_knowledge）。领域对象 {@link RemoteKnowledgeConnection}（probe 嵌套 + 明文
 * apiKey）保持不动，二者经本类静态方法互相转换（设计 D4「领域/表行分离」）；{@code apiKey} 为密文。
 * 转换静态化在实体上：Service 与 ProbeService 共用，避免互相注入成环。
 */
@TableName("vc_remote_knowledge")
public class RemoteKnowledgeConnectionRecord {

    @TableId(type = IdType.INPUT)
    private String id;

    private String name;

    private String type;

    private String baseUrl;

    /** 密文（经 LlmCryptoService）。 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String apiKey;

    private boolean enabled;

    private String probeStatus;

    private String probeSummary;

    private String probeMessage;

    private Integer probeFailures;

    private Instant lastProbeAt;

    private Instant lastOkAt;

    private Instant createdAt;

    private Instant updatedAt;

    private String createdBy;

    @TableField(typeHandler = JsonbStringTypeHandler.class)
    private String shareConfig;

    /** 表行 → 领域（解密 apiKey、还原 probe 嵌套）。 */
    public RemoteKnowledgeConnection toDomain(LlmCryptoService crypto) {
        RemoteKnowledgeConnection domain = new RemoteKnowledgeConnection();
        domain.setId(id);
        domain.setName(name);
        domain.setType(type);
        domain.setBaseUrl(baseUrl);
        domain.setApiKey(apiKey == null ? null : crypto.decrypt(apiKey));
        domain.setEnabled(enabled);
        domain.setUpdatedAt(updatedAt);
        ConnectionProbeFields fields = domain.getProbe();
        if (probeStatus != null) {
            fields.setProbeStatus(ProbeStatus.fromString(probeStatus));
        }
        fields.setProbeSummary(probeSummary);
        fields.setProbeMessage(probeMessage);
        fields.setProbeFailures(probeFailures == null ? 0 : probeFailures);
        fields.setLastProbeAt(lastProbeAt);
        fields.setLastOkAt(lastOkAt);
        return domain;
    }

    /** 领域 → 表行（加密 apiKey）。created_at / updated_at / probe 列由调用方按场景补。 */
    public static RemoteKnowledgeConnectionRecord of(RemoteKnowledgeConnection domain, LlmCryptoService crypto) {
        RemoteKnowledgeConnectionRecord row = new RemoteKnowledgeConnectionRecord();
        row.id = domain.getId();
        row.name = domain.getName();
        row.type = domain.getType();
        row.baseUrl = domain.getBaseUrl();
        row.apiKey = domain.getApiKey() == null || domain.getApiKey().isBlank() ? null : crypto.encrypt(domain.getApiKey());
        row.enabled = domain.isEnabled();
        return row;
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

    public String getProbeStatus() {
        return probeStatus;
    }

    public void setProbeStatus(String probeStatus) {
        this.probeStatus = probeStatus;
    }

    public String getProbeSummary() {
        return probeSummary;
    }

    public void setProbeSummary(String probeSummary) {
        this.probeSummary = probeSummary;
    }

    public String getProbeMessage() {
        return probeMessage;
    }

    public void setProbeMessage(String probeMessage) {
        this.probeMessage = probeMessage;
    }

    public Integer getProbeFailures() {
        return probeFailures;
    }

    public void setProbeFailures(Integer probeFailures) {
        this.probeFailures = probeFailures;
    }

    public Instant getLastProbeAt() {
        return lastProbeAt;
    }

    public void setLastProbeAt(Instant lastProbeAt) {
        this.lastProbeAt = lastProbeAt;
    }

    public Instant getLastOkAt() {
        return lastOkAt;
    }

    public void setLastOkAt(Instant lastOkAt) {
        this.lastOkAt = lastOkAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(String createdBy) {
        this.createdBy = createdBy;
    }

    public String getShareConfig() {
        return shareConfig;
    }

    public void setShareConfig(String shareConfig) {
        this.shareConfig = shareConfig;
    }
}
