package cn.com.vastbase.vastcortex.rag.retrieval;

import cn.com.vastbase.vastcortex.rag.api.KnowledgeQuery;
import cn.com.vastbase.vastcortex.rag.api.RetrievalHit;
import cn.com.vastbase.vastcortex.rag.api.RetrievalHitItem;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;

import java.util.List;

/**
 * 单语料检索能力。每种知识库实现一份，由编排层委托。
 * 新增 Retriever 只需实现 {@link #searchHits}；{@link #search} 默认由其聚合。
 */
public interface CorpusRetriever {

    CorpusKey corpusKey();

    List<RetrievalHitItem> searchHits(KnowledgeQuery query);

    default RetrievalHit search(KnowledgeQuery query) {
        return RetrievalHitItem.toRetrievalHit(searchHits(query));
    }

    default boolean isAvailable() {
        return false;
    }
}
