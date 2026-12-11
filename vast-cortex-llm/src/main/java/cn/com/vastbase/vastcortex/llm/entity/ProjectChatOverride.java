package cn.com.vastbase.vastcortex.llm.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

/**
 * chat 项目覆盖行（vc_project_chat_override，复合主键 project_name + alias）：
 * default / vision → 场景别名，参与网关解析。
 * {@code @TableId} 仅满足 MP 元数据；真实主键为复合键，业务访问一律 Wrapper，勿用 xxById。
 */
@TableName("vc_project_chat_override")
public class ProjectChatOverride {

    @TableId(type = IdType.INPUT)
    private String projectName;

    private String alias;

    private String targetAlias;

    public ProjectChatOverride() {
    }

    public ProjectChatOverride(String project, String alias, String targetAlias) {
        this.projectName = project;
        this.alias = alias;
        this.targetAlias = targetAlias;
    }

    /** 兼容旧 ChatOverride API。 */
    public String getProject() {
        return projectName;
    }

    public String getProjectName() {
        return projectName;
    }

    public String getAlias() {
        return alias;
    }

    public String getTargetAlias() {
        return targetAlias;
    }

    public void setProjectName(String projectName) {
        this.projectName = projectName;
    }

    public void setAlias(String alias) {
        this.alias = alias;
    }

    public void setTargetAlias(String targetAlias) {
        this.targetAlias = targetAlias;
    }
}
