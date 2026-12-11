package cn.com.vastbase.vastcortex.mcp.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

/**
 * MCP × 项目关联行（vc_mcp_project，复合主键 mcp_id + project_name）。
 * {@code @TableId} 仅满足 MP 元数据；真实主键为复合键，业务访问一律 Wrapper，勿用 xxById。
 */
@TableName("vc_mcp_project")
public class McpProject {

    @TableId(type = IdType.INPUT)
    private String mcpId;

    private String projectName;

    public McpProject() {
    }

    public McpProject(String mcpId, String projectName) {
        this.mcpId = mcpId;
        this.projectName = projectName;
    }

    public String getMcpId() {
        return mcpId;
    }

    public void setMcpId(String mcpId) {
        this.mcpId = mcpId;
    }

    public String getProjectName() {
        return projectName;
    }

    public void setProjectName(String projectName) {
        this.projectName = projectName;
    }
}
