package cn.com.vastbase.vastcortex.rag.retrieval;

import cn.com.vastbase.vastcortex.rag.api.KnowledgeQuery;
import cn.com.vastbase.vastcortex.rag.config.RagProperties;
import cn.com.vastbase.vastcortex.rag.corpus.bundled.BundledCorpusKeys;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDefinition;
import cn.com.vastbase.vastcortex.rag.corpus.store.CorpusFileStoreConstants;

/**
 * 解析检索 effective topK：请求覆盖 &gt; 库定义 &gt; 内置库全局缺省。
 */
public final class CorpusTopKResolver {

    private CorpusTopKResolver() {
    }

    public static int resolve(int queryTopK, CorpusDefinition definition, RagProperties properties) {
        if (queryTopK > KnowledgeQuery.USE_CORPUS_DEFAULT) {
            return queryTopK;
        }
        if (definition.topK() > 0) {
            return definition.topK();
        }
        if (BundledCorpusKeys.MANUAL.equals(definition.key())) {
            return properties.getSearch().getManualTopK();
        }
        if (BundledCorpusKeys.RULE.equals(definition.key())) {
            return properties.getSearch().getRuleTopK();
        }
        return CorpusFileStoreConstants.DEFAULT_TOP_K;
    }
}
