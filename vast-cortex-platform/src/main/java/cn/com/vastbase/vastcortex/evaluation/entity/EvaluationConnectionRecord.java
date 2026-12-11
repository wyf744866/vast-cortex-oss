package cn.com.vastbase.vastcortex.evaluation.entity;

import cn.com.vastbase.vastcortex.common.exception.VastCortexCryptoException;
import cn.com.vastbase.vastcortex.common.probe.model.ConnectionProbeFields;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeStatus;
import cn.com.vastbase.vastcortex.evaluation.model.EvaluationConnection;
import cn.com.vastbase.vastcortex.llm.service.LlmCryptoService;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.Instant;

/**
 * 评测连接表行（vc_evaluation）。领域对象 {@link EvaluationConnection}（probe 嵌套 + 明文 secretKey +
 * 瞬时 projects 列表）保持不动，二者经本类静态方法互相转换（设计 D4「领域/表行分离」）。
 * public_key 明文存储；{@code secretKey} 为密文（解密失败带 evaluationId 包装）。
 */
@TableName("vc_evaluation")
public class EvaluationConnectionRecord {

    private static final String DECRYPT_WITH_EVAL_ID = "%s; evaluationId=%s";

    @TableId(type = IdType.INPUT)
    private String id;

    private String name;

    private String type;

    private String baseUrl;

    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String publicKey;

    /** 密文（经 LlmCryptoService）。 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String secretKey;

    private boolean enabled;

    private String probeStatus;

    private String probeSummary;

    private String probeMessage;

    private Integer probeFailures;

    private Instant lastProbeAt;

    private Instant lastOkAt;

    private Instant createdAt;

    private Instant updatedAt;

    /** 表行 → 领域（解密 secretKey、还原 probe 嵌套；projects 由 Service 附加）。 */
    public EvaluationConnection toDomain(LlmCryptoService crypto) {
        EvaluationConnection domain = new EvaluationConnection();
        domain.setId(id);
        domain.setName(name);
        domain.setType(type);
        domain.setBaseUrl(baseUrl);
        domain.setPublicKey(publicKey);
        domain.setSecretKey(decryptSecret(crypto, secretKey, id));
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

    /** 领域 → 表行（加密 secretKey）。created_at / updated_at / probe 列由调用方按场景补。 */
    public static EvaluationConnectionRecord of(EvaluationConnection domain, LlmCryptoService crypto) {
        EvaluationConnectionRecord row = new EvaluationConnectionRecord();
        row.id = domain.getId();
        row.name = domain.getName();
        row.type = domain.getType();
        row.baseUrl = domain.getBaseUrl();
        row.publicKey = blankToNull(domain.getPublicKey());
        row.secretKey = encrypt(crypto, domain.getSecretKey());
        row.enabled = domain.isEnabled();
        return row;
    }

    /** 解密失败时在 message 追加 evaluationId；不吞异常。 */
    private static String decryptSecret(LlmCryptoService crypto, String cipher, String evaluationId) {
        if (cipher == null || cipher.isBlank()) {
            return null;
        }
        try {
            return crypto.decrypt(cipher);
        } catch (VastCortexCryptoException ex) {
            throw new VastCortexCryptoException(
                    String.format(DECRYPT_WITH_EVAL_ID, ex.getMessage(), evaluationId), ex);
        }
    }

    private static String encrypt(LlmCryptoService crypto, String plain) {
        if (plain == null || plain.isBlank()) {
            return null;
        }
        return crypto.encrypt(plain);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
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
