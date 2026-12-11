package cn.com.vastbase.vastcortex.llm.mapper;

import cn.com.vastbase.vastcortex.llm.entity.ModelConfigRecord;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;

/**
 * llm_model_config 表行访问。领域转换（config JSON / api_key 加解密 / probe 字段拷贝）在
 * {@code ModelConfigService}；upsert 由 Service 以 UPDATE-then-INSERT 编排（设计 D3/D4）。
 */
public interface ModelConfigMapper extends BaseMapper<ModelConfigRecord> {
}
