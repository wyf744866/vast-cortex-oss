package cn.com.vastbase.vastcortex.rag.corpus.mapper;

import cn.com.vastbase.vastcortex.rag.corpus.entity.CorpusDefinitionRecord;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;

/**
 * rag_corpus_definition 表行访问。领域转换与容错语义（表缺失返回空）在 CorpusDefinitionService。
 */
public interface CorpusDefinitionMapper extends BaseMapper<CorpusDefinitionRecord> {
}
