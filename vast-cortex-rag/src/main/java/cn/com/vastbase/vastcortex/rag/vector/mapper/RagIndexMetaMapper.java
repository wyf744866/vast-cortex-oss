package cn.com.vastbase.vastcortex.rag.vector.mapper;

import cn.com.vastbase.vastcortex.rag.vector.entity.RagIndexMeta;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;

/**
 * rag_index_meta 表行访问。快照转换与容错语义（表缺失静默跳过）在 VectorIndexMetaService。
 */
public interface RagIndexMetaMapper extends BaseMapper<RagIndexMeta> {
}
