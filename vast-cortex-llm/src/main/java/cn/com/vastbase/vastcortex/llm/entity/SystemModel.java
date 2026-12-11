package cn.com.vastbase.vastcortex.llm.entity;

import cn.com.vastbase.vastcortex.common.typehandler.JsonbListTypeHandler;
import cn.com.vastbase.vastcortex.llm.typehandler.SystemModelKindTypeHandler;
import cn.com.vastbase.vastcortex.llm.model.SystemModelKind;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.Instant;
import java.util.List;

/**
 * 系统模型别名行（vc_system_model），原 {@code SystemModelRepository.SystemModel} 提升为实体（设计 D4）。
 * {@code fallbacks} 走 JSONB TypeHandler，读回空白容错为空列表。
 */
@TableName(value = "vc_system_model", autoResultMap = true)
public class SystemModel {

    @TableId(type = IdType.INPUT)
    private String alias;

    @TableField(typeHandler = SystemModelKindTypeHandler.class)
    private SystemModelKind kind;

    private boolean requiresVision;

    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String description;

    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String modelId;

    @TableField(typeHandler = JsonbListTypeHandler.class, updateStrategy = FieldStrategy.ALWAYS)
    private List<String> fallbacks;

    /** 由 SQL / DB default 维护（save 时 Service 置 now；insert 留空走列默认）。 */
    private Instant updatedAt;

    public SystemModel() {
    }

    public SystemModel(String alias,
                       SystemModelKind kind,
                       boolean requiresVision,
                       String description,
                       String modelId,
                       List<String> fallbacks) {
        this.alias = alias;
        this.kind = kind;
        this.requiresVision = requiresVision;
        this.description = description;
        this.modelId = modelId;
        this.fallbacks = fallbacks == null ? List.of() : fallbacks;
    }

    public String getAlias() {
        return alias;
    }

    public void setAlias(String alias) {
        this.alias = alias;
    }

    public SystemModelKind getKind() {
        return kind;
    }

    public void setKind(SystemModelKind kind) {
        this.kind = kind;
    }

    public boolean isRequiresVision() {
        return requiresVision;
    }

    public void setRequiresVision(boolean requiresVision) {
        this.requiresVision = requiresVision;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getModelId() {
        return modelId;
    }

    public void setModelId(String modelId) {
        this.modelId = modelId;
    }

    public List<String> getFallbacks() {
        return fallbacks;
    }

    public void setFallbacks(List<String> fallbacks) {
        this.fallbacks = fallbacks == null ? List.of() : fallbacks;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }

    public boolean hasModel() {
        return modelId != null && !modelId.isBlank();
    }
}
