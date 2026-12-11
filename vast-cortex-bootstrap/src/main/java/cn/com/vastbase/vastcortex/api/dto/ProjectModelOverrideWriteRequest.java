package cn.com.vastbase.vastcortex.api.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 模型按项目覆盖写入请求。五个键各自独立；null / 缺省表示清除该键（回到系统默认）。
 */
@Schema(description = "模型按项目覆盖写入；各键 null 表示清除（系统默认）")
public class ProjectModelOverrideWriteRequest {

    @JsonProperty("default")
    @Schema(description = "default 覆盖目标：场景别名；null 清除")
    private String defaultTarget;

    @JsonProperty("vision")
    @Schema(description = "vision 覆盖目标：可看图的场景别名；null 清除")
    private String visionTarget;

    @JsonProperty("embedding")
    @Schema(description = "embedding 覆盖目标：目录模型 id；null 清除")
    private String embeddingModel;

    @JsonProperty("rerank")
    @Schema(description = "rerank 覆盖目标：目录模型 id；null 清除")
    private String rerankModel;

    @JsonProperty("ocr")
    @Schema(description = "ocr 覆盖目标：目录模型 id；null 清除")
    private String ocrModel;

    public String getDefaultTarget() {
        return defaultTarget;
    }

    public void setDefaultTarget(String defaultTarget) {
        this.defaultTarget = defaultTarget;
    }

    public String getVisionTarget() {
        return visionTarget;
    }

    public void setVisionTarget(String visionTarget) {
        this.visionTarget = visionTarget;
    }

    public String getEmbeddingModel() {
        return embeddingModel;
    }

    public void setEmbeddingModel(String embeddingModel) {
        this.embeddingModel = embeddingModel;
    }

    public String getRerankModel() {
        return rerankModel;
    }

    public void setRerankModel(String rerankModel) {
        this.rerankModel = rerankModel;
    }

    public String getOcrModel() {
        return ocrModel;
    }

    public void setOcrModel(String ocrModel) {
        this.ocrModel = ocrModel;
    }
}
