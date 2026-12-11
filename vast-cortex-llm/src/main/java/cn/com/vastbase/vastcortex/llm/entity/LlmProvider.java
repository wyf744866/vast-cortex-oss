package cn.com.vastbase.vastcortex.llm.entity;

import cn.com.vastbase.vastcortex.common.typehandler.JsonbStringMapTypeHandler;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.Instant;
import java.util.Map;

/**
 * 供应商行（vc_llm_provider）。注意：{@code apiKey} 与列 {@code api_key} 同形，
 * 持久化形态为**密文**（设计 D3）；明文只在 Service 出入参短暂出现（读后解密 / 写前加密）。
 */
@TableName(value = "vc_llm_provider", autoResultMap = true)
public class LlmProvider {

    @TableId(type = IdType.INPUT)
    private String id;

    private String name;

    private String baseUrl;

    /** 密文（经 LlmCryptoService）。Service 读取时复制后再解密，避免改写 Mapper 缓存。 */
    private String apiKey;

    /**
     * 内置模板标识（如 deepseek）；自定义供应商为 null。
     * 有效 chat 方言由模板清单派生，不单独落列。
     */
    private String templateId;

    /**
     * 静态出站 HTTP 头；null/空表示不附加。update 需能写成 NULL，故 ALWAYS。
     */
    @TableField(typeHandler = JsonbStringMapTypeHandler.class, updateStrategy = FieldStrategy.ALWAYS)
    private Map<String, String> headers;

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

    public String getTemplateId() {
        return templateId;
    }

    public void setTemplateId(String templateId) {
        this.templateId = templateId;
    }

    public Map<String, String> getHeaders() {
        return headers;
    }

    public void setHeaders(Map<String, String> headers) {
        this.headers = headers;
    }

    /** 是否内置模板行（有非空 templateId）；自定义为 false。 */
    public boolean isBuiltin() {
        return templateId != null && !templateId.isBlank();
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
