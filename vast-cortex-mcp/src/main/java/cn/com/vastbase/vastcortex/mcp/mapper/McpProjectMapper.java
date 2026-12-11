package cn.com.vastbase.vastcortex.mcp.mapper;

import cn.com.vastbase.vastcortex.mcp.entity.McpProject;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Param;

/**
 * vc_mcp_project 关联表访问（复合主键，全 Wrapper）。覆盖式替换（DELETE+INSERT）由 Service 事务编排。
 */
public interface McpProjectMapper extends BaseMapper<McpProject> {

    /**
     * 项目名（vc_api_key.name）是否已登记。关联表外键指向它，此查仅为友好报错
     * （FK 即契约，跨表直查不另造服务）。
     */
    int projectExists(@Param("projectName") String projectName);
}
