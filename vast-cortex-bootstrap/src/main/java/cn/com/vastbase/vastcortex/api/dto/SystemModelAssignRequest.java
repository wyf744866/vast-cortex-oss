package cn.com.vastbase.vastcortex.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * 指定系统模型别名。{@code kind} 与 {@code requiresVision} 只对新建的自定义对话别名有效，
 * 保留别名（default / vision / embedding / rerank / ocr）由服务端兜底，请求里带什么都不作数。
 */
@Schema(description = "系统模型别名分配请求；保留别名的 kind / requiresVision 由服务端兜底")
public class SystemModelAssignRequest {

    @Schema(description = "类别：chat / embedding / rerank / ocr；仅自定义别名新建时生效")
    private String kind;

    @Schema(description = "是否要求视觉；仅自定义对话别名新建时生效")
    private Boolean requiresVision;

    @Schema(description = "别名说明")
    private String description;

    @Schema(description = "主模型 ID")
    private String modelId;

    @Schema(description = "回退模型 ID 列表")
    private List<String> fallbacks;

    public String getKind() {
        return kind;
    }

    public void setKind(String kind) {
        this.kind = kind;
    }

    public Boolean getRequiresVision() {
        return requiresVision;
    }

    public void setRequiresVision(Boolean requiresVision) {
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
        this.fallbacks = fallbacks;
    }
}
