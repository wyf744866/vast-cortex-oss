package cn.com.vastbase.vastcortex.mcp.entity;

import cn.com.vastbase.vastcortex.common.probe.model.ConnectionProbeFields;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeStatus;
import cn.com.vastbase.vastcortex.llm.service.LlmCryptoService;
import cn.com.vastbase.vastcortex.mcp.model.RemoteMcpEndpoint;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.Instant;

/**
 * 远程 MCP 表行（vc_remote_mcp）。领域对象 {@link RemoteMcpEndpoint}（probe 嵌套 + 明文 apiKey）保持不动，
 * 二者经本类静态方法互相转换（设计 D4「领域/表行分离」）；{@code apiKey} 为密文。
 * 转换静态化在实体上：Service 与 ProbeService 共用，避免两者互相注入成环。
 */
@TableName("vc_remote_mcp")
public class RemoteMcpEndpointRecord {

    @TableId(type = IdType.INPUT)
    private String id;

    private String name;

    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String description;

    private String endpoint;

    private String protocol;

    private String status;

    private Integer timeout;

    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String headers;

    /** 密文（经 LlmCryptoService）。 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String apiKey;

    private String probeStatus;

    private String probeSummary;

    private String probeMessage;

    private Integer probeFailures;

    private Instant lastProbeAt;

    private Instant lastOkAt;

    private Instant createdAt;

    private Instant updatedAt;

    /** 表行 → 领域（解密 apiKey、还原 probe 嵌套）。 */
    public RemoteMcpEndpoint toDomain(LlmCryptoService crypto) {
        RemoteMcpEndpoint domain = new RemoteMcpEndpoint();
        domain.setId(id);
        domain.setName(name);
        domain.setDescription(description);
        domain.setEndpoint(endpoint);
        domain.setProtocol(protocol);
        domain.setStatus(status);
        domain.setTimeout(timeout == null ? 0 : timeout);
        domain.setHeaders(headers);
        domain.setApiKey(decrypt(crypto, apiKey));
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
    public static RemoteMcpEndpointRecord of(RemoteMcpEndpoint domain, LlmCryptoService crypto) {
        RemoteMcpEndpointRecord row = new RemoteMcpEndpointRecord();
        row.id = domain.getId();
        row.name = domain.getName();
        row.description = domain.getDescription();
        row.endpoint = domain.getEndpoint();
        row.protocol = domain.getProtocol();
        row.status = domain.getStatus();
        row.timeout = domain.getTimeout();
        row.headers = domain.getHeaders();
        row.apiKey = encrypt(crypto, domain.getApiKey());
        return row;
    }

    private static String decrypt(LlmCryptoService crypto, String cipher) {
        if (cipher == null || cipher.isBlank()) {
            return null;
        }
        return crypto.decrypt(cipher);
    }

    private static String encrypt(LlmCryptoService crypto, String plain) {
        if (plain == null || plain.isBlank()) {
            return null;
        }
        return crypto.encrypt(plain);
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

    public Integer getTimeout() {
        return timeout;
    }

    public void setTimeout(Integer timeout) {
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
}
