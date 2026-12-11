package cn.com.vastbase.vastcortex.llm.mapper;

import cn.com.vastbase.vastcortex.llm.entity.LlmProvider;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;

/**
 * vc_llm_provider 表访问。apiKey 列为密文，加解密在 Service。
 */
public interface LlmProviderMapper extends BaseMapper<LlmProvider> {
}
