package cn.com.vastbase.vastcortex.rag.remote.mapper;

import cn.com.vastbase.vastcortex.rag.remote.entity.KnowledgeProject;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Param;

/**
 * vc_knowledge_project 关联表访问（复合主键，全 Wrapper）。覆盖式替换由 Service 事务编排。
 */
public interface KnowledgeProjectMapper extends BaseMapper<KnowledgeProject> {

    /** 项目名（vc_api_key.name）是否已登记；外键即契约，跨表直查仅为友好报错。 */
    int projectExists(@Param("projectName") String projectName);
}
