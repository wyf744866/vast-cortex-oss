package cn.com.vastbase.vastcortex.api.dto;

import cn.com.vastbase.vastcortex.llm.service.ProjectModelOverrideService.OverrideCell;
import cn.com.vastbase.vastcortex.llm.service.ProjectModelOverrideService.ProjectModelOverrides;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.ArrayList;
import java.util.List;

/**
 * 项目 × 资源矩阵单行：一行一个项目（即一把 API Key）。
 * models 五键 null 表示未覆盖（系统默认）；usable=false 表示覆盖已失效（目标被删/禁用）。
 */
@Schema(description = "项目 × 资源矩阵单行")
public class ProjectMatrixResponse {

    @Schema(description = "项目名（API Key name）")
    private String project;

    @Schema(description = "对应 API Key id")
    private String apiKeyId;

    @Schema(description = "模型解析：五键的覆盖值，null 为系统默认")
    private ModelsView models = new ModelsView();

    @Schema(description = "对该项目可见且已启用的远程知识（含未指定项目的全场可用）")
    private List<ResourceItemView> knowledge = new ArrayList<>();

    @Schema(description = "对该项目可见且已启用的 MCP（含未指定项目的全场可用）")
    private List<ResourceItemView> mcp = new ArrayList<>();

    @Schema(description = "绑定到该项目且已启用的评测连接")
    private List<ResourceItemView> evaluation = new ArrayList<>();

    public static ProjectMatrixResponse of(String project,
                                           String apiKeyId,
                                           ProjectModelOverrides overrides,
                                           List<ResourceItemView> knowledge,
                                           List<ResourceItemView> mcp,
                                           List<ResourceItemView> evaluation) {
        ProjectMatrixResponse row = new ProjectMatrixResponse();
        row.project = project;
        row.apiKeyId = apiKeyId;
        row.models = ModelsView.of(overrides);
        row.knowledge = knowledge;
        row.mcp = mcp;
        row.evaluation = evaluation;
        return row;
    }

    public String getProject() {
        return project;
    }

    public String getApiKeyId() {
        return apiKeyId;
    }

    public ModelsView getModels() {
        return models;
    }

    public List<ResourceItemView> getKnowledge() {
        return knowledge;
    }

    public List<ResourceItemView> getMcp() {
        return mcp;
    }

    public List<ResourceItemView> getEvaluation() {
        return evaluation;
    }

    /** 五个键的覆盖视图。 */
    public static class ModelsView {

        @JsonProperty("default")
        @Schema(description = "default 的覆盖（指向场景别名）；null 为系统默认")
        private OverrideCellView defaultModel;

        @JsonProperty("vision")
        @Schema(description = "vision 的覆盖（指向场景别名）；null 为系统默认")
        private OverrideCellView visionModel;

        @JsonProperty("embedding")
        @Schema(description = "embedding 的覆盖（指向目录模型）；null 为系统默认")
        private OverrideCellView embeddingModel;

        @JsonProperty("rerank")
        @Schema(description = "rerank 的覆盖（指向目录模型）；null 为系统默认")
        private OverrideCellView rerankModel;

        @JsonProperty("ocr")
        @Schema(description = "ocr 的覆盖（指向目录模型）；null 为系统默认")
        private OverrideCellView ocrModel;

        public static ModelsView of(ProjectModelOverrides overrides) {
            ModelsView view = new ModelsView();
            if (overrides != null) {
                view.defaultModel = OverrideCellView.of(overrides.getDefaultTarget());
                view.visionModel = OverrideCellView.of(overrides.getVisionTarget());
                view.embeddingModel = OverrideCellView.of(overrides.getEmbeddingModel());
                view.rerankModel = OverrideCellView.of(overrides.getRerankModel());
                view.ocrModel = OverrideCellView.of(overrides.getOcrModel());
            }
            return view;
        }

        public OverrideCellView getDefaultModel() {
            return defaultModel;
        }

        public OverrideCellView getVisionModel() {
            return visionModel;
        }

        public OverrideCellView getEmbeddingModel() {
            return embeddingModel;
        }

        public OverrideCellView getRerankModel() {
            return rerankModel;
        }

        public OverrideCellView getOcrModel() {
            return ocrModel;
        }
    }

    /** 单键覆盖；value 为场景别名或目录模型 id。 */
    public static class OverrideCellView {

        @Schema(description = "覆盖目标：场景别名或目录模型 id")
        private String value;

        @Schema(description = "展示名；失效时可能为空")
        private String label;

        @Schema(description = "覆盖目标当前是否可用；false 需在矩阵上标红处理")
        private boolean usable;

        public static OverrideCellView of(OverrideCell cell) {
            if (cell == null) {
                return null;
            }
            OverrideCellView view = new OverrideCellView();
            view.value = cell.getValue();
            view.label = cell.getLabel();
            view.usable = cell.isUsable();
            return view;
        }

        public String getValue() {
            return value;
        }

        public String getLabel() {
            return label;
        }

        public boolean isUsable() {
            return usable;
        }
    }

    /** 矩阵单元格里的资源条目。 */
    public static class ResourceItemView {

        @Schema(description = "资源名称")
        private String name;

        @Schema(description = "是否启用")
        private boolean enabled;

        public static ResourceItemView of(String name, boolean enabled) {
            ResourceItemView view = new ResourceItemView();
            view.name = name;
            view.enabled = enabled;
            return view;
        }

        public String getName() {
            return name;
        }

        public boolean isEnabled() {
            return enabled;
        }
    }
}
