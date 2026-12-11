package cn.com.vastbase.vastcortex.rag.remote.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

/**
 * 知识库 × 项目关联行（vc_knowledge_project，复合主键 knowledge_id + project_name）。
 * {@code @TableId} 仅满足 MP 元数据；真实主键为复合键，业务访问一律 Wrapper，勿用 xxById。
 */
@TableName("vc_knowledge_project")
public class KnowledgeProject {

    @TableId(type = IdType.INPUT)
    private String knowledgeId;

    private String projectName;

    public KnowledgeProject() {
    }

    public KnowledgeProject(String knowledgeId, String projectName) {
        this.knowledgeId = knowledgeId;
        this.projectName = projectName;
    }

    public String getKnowledgeId() {
        return knowledgeId;
    }

    public void setKnowledgeId(String knowledgeId) {
        this.knowledgeId = knowledgeId;
    }

    public String getProjectName() {
        return projectName;
    }

    public void setProjectName(String projectName) {
        this.projectName = projectName;
    }
}
