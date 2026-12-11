package cn.com.vastbase.vastcortex.api.dto;

import cn.com.vastbase.vastcortex.llm.entity.SystemModel;
import cn.com.vastbase.vastcortex.llm.model.SystemModelAliases;
import cn.com.vastbase.vastcortex.llm.model.SystemModelSpec;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.ArrayList;
import java.util.List;

/**
 * 系统模型别名分配响应。
 */
@Schema(description = "系统模型别名（default / vision / embedding 等）当前分配")
public class SystemModelResponse {

    @Schema(description = "别名", example = "default")
    private String alias;

    @Schema(description = "类别：chat / embedding / rerank / ocr 等")
    private String kind;

    @Schema(description = "是否要求绑定视觉模型")
    private boolean requiresVision;

    @Schema(description = "别名说明")
    private String description;

    /** 保留别名不能改类别、不能改看图要求，控制台据此禁用相应表单项。 */
    @Schema(description = "是否为保留别名（不可改 kind / requiresVision）")
    private boolean reserved;

    @Schema(description = "当前绑定的模型 ID")
    private String modelId;

    @Schema(description = "回退模型 ID 列表")
    private List<String> fallbacks = new ArrayList<>();

    public static SystemModelResponse from(SystemModel row) {
        SystemModelResponse view = new SystemModelResponse();
        view.alias = row.getAlias();
        view.kind = row.getKind().value();
        view.requiresVision = row.isRequiresVision();
        view.description = row.getDescription();
        view.reserved = SystemModelAliases.isReserved(row.getAlias());
        view.modelId = row.getModelId();
        view.fallbacks = row.getFallbacks();
        return view;
    }

    public static SystemModelResponse from(SystemModelSpec spec) {
        SystemModelResponse view = new SystemModelResponse();
        view.alias = spec.getAlias();
        view.kind = spec.getKind().value();
        view.requiresVision = spec.isRequiresVision();
        view.description = spec.getDescription();
        view.reserved = SystemModelAliases.isReserved(spec.getAlias());
        view.modelId = spec.getModelId();
        view.fallbacks = spec.getFallbacks();
        return view;
    }

    public String getAlias() {
        return alias;
    }

    public String getKind() {
        return kind;
    }

    public boolean isRequiresVision() {
        return requiresVision;
    }

    public String getDescription() {
        return description;
    }

    public boolean isReserved() {
        return reserved;
    }

    public String getModelId() {
        return modelId;
    }

    public List<String> getFallbacks() {
        return fallbacks;
    }
}
