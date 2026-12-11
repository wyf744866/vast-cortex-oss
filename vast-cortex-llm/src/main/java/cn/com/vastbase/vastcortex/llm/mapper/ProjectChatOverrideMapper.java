package cn.com.vastbase.vastcortex.llm.mapper;

import cn.com.vastbase.vastcortex.llm.entity.ProjectChatOverride;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Param;

/**
 * vc_project_chat_override 表访问（复合主键，无 @TableId：selectById/updateById 不可用，
 * 全部走 Wrapper / XML）。upsert 由 Service 编排 UPDATE-then-INSERT（设计 D3）。
 */
public interface ProjectChatOverrideMapper extends BaseMapper<ProjectChatOverride> {

    /**
     * 项目名（vc_api_key.name）是否已登记。覆盖表外键指向它，此查仅为友好报错
     * （FK 即契约，跨表直查不另造服务）。
     */
    int projectExists(@Param("projectName") String projectName);
}
