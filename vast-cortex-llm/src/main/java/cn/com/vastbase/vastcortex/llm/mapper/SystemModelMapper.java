package cn.com.vastbase.vastcortex.llm.mapper;

import cn.com.vastbase.vastcortex.llm.entity.SystemModel;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * vc_system_model 表访问。upsert 由 Service 以 UPDATE-then-INSERT 编排（H2 不支持 ON CONFLICT，设计 D3）；
 * fallbacks 涉及 JSONB 绑定的清空 / 替换走 XML。
 */
public interface SystemModelMapper extends BaseMapper<SystemModel> {

    /** 清空指定别名的模型指向（model_id 置空、fallbacks 置空列表），保留别名定义。 */
    int clearModel(@Param("alias") String alias, @Param("fallbacks") List<String> fallbacks);

    /** 整体替换 fallbacks 列表。 */
    int replaceFallbacks(@Param("alias") String alias, @Param("fallbacks") List<String> fallbacks);
}
