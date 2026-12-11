package cn.com.vastbase.vastcortex.llm.entity;

import cn.com.vastbase.vastcortex.common.typehandler.JsonbStringTypeHandler;
import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.Instant;

/**
 * 目录模型表行（llm_model_config）。领域对象 {@link ModelConfig} 保持扁平字段不动，
 * 二者经 {@code ModelConfigService} 互相转换（设计 D4「领域/表行分离」）：
 * {@code config} 为类型专属字段的 JSONB 文本（baseUrl/model/pathStyle/temperature/dimensions），
 * {@code apiKey} 为**密文**。
 */
@TableName(value = "llm_model_config", autoResultMap = true)
public class ModelConfigRecord {

    @TableId(type = IdType.INPUT)
    private String id;

    private String name;

    private String modelType;

    @TableField(typeHandler = JsonbStringTypeHandler.class)
    private String config;

    /** 密文（经 LlmCryptoService）。 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String apiKey;

    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String providerId;

    private boolean vision;

    private boolean enabled;

    private String probeStatus;

    private String probeSummary;

    private String probeMessage;

    private Integer probeFailures;

    private Instant lastProbeAt;

    private Instant lastOkAt;

    private Instant createdAt;

    private Instant updatedAt;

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

    public String getConfig() {
        return config;
    }

    public void setConfig(String config) {
        this.config = config;
    }

    public String getApiKey() {
        return apiKey;
    }

    public void setApiKey(String apiKey) {
        this.apiKey = apiKey;
    }

    public String getProviderId() {
        return providerId;
    }

    public void setProviderId(String providerId) {
        this.providerId = providerId;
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
