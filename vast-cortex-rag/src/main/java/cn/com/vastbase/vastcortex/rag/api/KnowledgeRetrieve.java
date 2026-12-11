package cn.com.vastbase.vastcortex.rag.api;

import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;

import java.util.List;

/**
 * 知识检索对外契约（模块外仅依赖本接口与 {@link KnowledgeQuery}）。
 */
public interface KnowledgeRetrieve {

    /** 分条命中（含向量相关度）；实现类只需实现本方法，{@link #search} 默认由其聚合。 */
    List<RetrievalHitItem> searchHits(KnowledgeQuery query, SearchPolicy policy);

    default List<RetrievalHitItem> searchHits(KnowledgeQuery query) {
        return searchHits(query, SearchPolicy.DEFAULT);
    }

    default RetrievalHit search(KnowledgeQuery query, SearchPolicy policy) {
        if (query == null || query.corpus() == null) {
            return RetrievalHit.miss();
        }
        SearchPolicy effective = policy == null ? SearchPolicy.DEFAULT : policy;
        if (effective.violatesRequiredFilters(query.filters())) {
            return RetrievalHit.miss();
        }
        return RetrievalHitItem.toRetrievalHit(searchHits(query, effective));
    }

    default RetrievalHit search(KnowledgeQuery query) {
        return search(query, SearchPolicy.DEFAULT);
    }

    boolean isAvailable(CorpusKey corpus);

    List<CorpusKey> registeredCorpora();
}
