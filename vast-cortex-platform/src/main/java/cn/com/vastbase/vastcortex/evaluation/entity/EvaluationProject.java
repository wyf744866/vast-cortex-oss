package cn.com.vastbase.vastcortex.evaluation.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

/**
 * 评测 × 项目关联行（vc_evaluation_project，复合主键 evaluation_id + project_name）。
 * {@code @TableId} 仅满足 MP 元数据；真实主键为复合键，业务访问一律 Wrapper，勿用 xxById。
 */
@TableName("vc_evaluation_project")
public class EvaluationProject {

    @TableId(type = IdType.INPUT)
    private String evaluationId;

    private String projectName;

    public EvaluationProject() {
    }

    public EvaluationProject(String evaluationId, String projectName) {
        this.evaluationId = evaluationId;
        this.projectName = projectName;
    }

    public String getEvaluationId() {
        return evaluationId;
    }

    public void setEvaluationId(String evaluationId) {
        this.evaluationId = evaluationId;
    }

    public String getProjectName() {
        return projectName;
    }

    public void setProjectName(String projectName) {
        this.projectName = projectName;
    }
}
