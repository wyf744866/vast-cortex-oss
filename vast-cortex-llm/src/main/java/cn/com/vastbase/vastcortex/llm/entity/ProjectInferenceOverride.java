package cn.com.vastbase.vastcortex.llm.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

/**
 * inference 项目覆盖行（vc_project_inference_override，复合主键 project_name + kind）：
 * embedding / rerank / ocr → 目录模型，参与拉取包下发。
 * {@code @TableId} 仅满足 MP 元数据；真实主键为复合键，业务访问一律 Wrapper，勿用 xxById。
 */
@TableName("vc_project_inference_override")
public class ProjectInferenceOverride {

    @TableId(type = IdType.INPUT)
    private String projectName;

    private String kind;

    private String modelId;

    public ProjectInferenceOverride() {
    }

    public ProjectInferenceOverride(String project, String kind, String modelId) {
        this.projectName = project;
        this.kind = kind;
        this.modelId = modelId;
    }

    /** 兼容旧 InferenceOverride API。 */
    public String getProject() {
        return projectName;
    }

    public String getProjectName() {
        return projectName;
    }

    public String getKind() {
        return kind;
    }

    public String getModelId() {
        return modelId;
    }

    public void setProjectName(String projectName) {
        this.projectName = projectName;
    }

    public void setKind(String kind) {
        this.kind = kind;
    }

    public void setModelId(String modelId) {
        this.modelId = modelId;
    }
}
