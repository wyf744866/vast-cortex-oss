package cn.com.vastbase.vastcortex.rag.retrieval.impl;

import cn.com.vastbase.vastcortex.rag.api.KnowledgeQuery;
import cn.com.vastbase.vastcortex.rag.api.RetrievalHit;
import cn.com.vastbase.vastcortex.rag.api.RetrievalHitItem;
import cn.com.vastbase.vastcortex.rag.api.RetrievalSource;
import cn.com.vastbase.vastcortex.rag.config.RagProperties;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDefinition;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import cn.com.vastbase.vastcortex.rag.corpus.registry.CorpusRegistry;
import cn.com.vastbase.vastcortex.rag.retrieval.CorpusTopKResolver;
import cn.com.vastbase.vastcortex.rag.vector.support.VectorIndexStateHolder;
import cn.com.vastbase.vastcortex.rag.vector.model.VectorIndexStatus;
import cn.com.vastbase.vastcortex.rag.vector.search.VectorStoreSearcher;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.filter.Filter;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 向量语料检索：除 {@code rule} 外全部已注册库（含 {@code manual} 与 MANAGED 场景库）走本类。
 */
@Component
public class VectorCorpusRetriever {

    private final CorpusRegistry registry;
    private final VectorIndexStateHolder stateHolder;
    private final RagProperties properties;
    private final VectorStoreSearcher vectorSearcher;

    public VectorCorpusRetriever(CorpusRegistry registry,
                                        VectorIndexStateHolder stateHolder,
                                        RagProperties properties,
                                        VectorStoreSearcher vectorSearcher) {
        this.registry = registry;
        this.stateHolder = stateHolder;
        this.properties = properties;
        this.vectorSearcher = vectorSearcher;
    }

    public RetrievalHit search(KnowledgeQuery query) {
        return RetrievalHitItem.toRetrievalHit(searchHits(query));
    }

    public RetrievalHit search(CorpusKey corpus, String query, Map<String, String> filters) {
        return search(corpus, query, filters, KnowledgeQuery.USE_CORPUS_DEFAULT);
    }

    public RetrievalHit search(CorpusKey corpus, String query, Map<String, String> filters, int topK) {
        if (corpus == null || query == null || query.isBlank()) {
            return RetrievalHit.miss();
        }
        KnowledgeQuery knowledgeQuery = new KnowledgeQuery(corpus, query, filters, topK);
        return search(knowledgeQuery);
    }

    public List<RetrievalHitItem> searchHits(KnowledgeQuery query) {
        if (query == null) {
            return List.of();
        }
        return searchHits(query.corpus(), query.text(), query.filters(), query.topK());
    }

    public List<RetrievalHitItem> searchHits(CorpusKey corpus, String query, Map<String, String> filters, int topK) {
        if (corpus == null || query == null || query.isBlank()) {
            return List.of();
        }
        Optional<CorpusDefinition> definitionOpt = registry.find(corpus);
        if (definitionOpt.isEmpty() || !definitionOpt.get().enabled()) {
            return List.of();
        }
        CorpusDefinition definition = definitionOpt.get();
        if (!vectorReady(corpus)) {
            return List.of();
        }
        int effectiveTopK = CorpusTopKResolver.resolve(topK, definition, properties);
        if (effectiveTopK <= 0) {
            return List.of();
        }
        Filter.Expression filter = buildFilter(definition, filters);
        List<Document> docs = vectorSearcher.search(
                corpus,
                query,
                effectiveTopK,
                filter,
                properties.getSearch().getScoreThreshold());
        List<RetrievalHitItem> hits = new ArrayList<>();
        for (Document doc : docs) {
            String text = doc.getText();
            if (text == null || text.isBlank()) {
                continue;
            }
            hits.add(new RetrievalHitItem(text, doc.getScore(), RetrievalSource.VECTOR));
        }
        return hits;
    }

    public boolean isAvailable(CorpusKey corpus) {
        if (corpus == null) {
            return false;
        }
        Optional<CorpusDefinition> definitionOpt = registry.find(corpus);
        if (definitionOpt.isEmpty() || !definitionOpt.get().enabled()) {
            return false;
        }
        return vectorReady(corpus);
    }

    private Filter.Expression buildFilter(CorpusDefinition definition, Map<String, String> filters) {
        if (definition.filterKeys().isEmpty() || filters == null || filters.isEmpty()) {
            return null;
        }
        FilterExpressionBuilder builder = new FilterExpressionBuilder();
        FilterExpressionBuilder.Op combined = null;
        for (String key : definition.filterKeys()) {
            String value = filters.get(key);
            if (value == null || value.isBlank()) {
                continue;
            }
            FilterExpressionBuilder.Op clause = builder.eq(key, value.trim());
            if (combined == null) {
                combined = clause;
            } else {
                combined = builder.and(combined, clause);
            }
        }
        if (combined == null) {
            return null;
        }
        return combined.build();
    }

    private boolean vectorReady(CorpusKey corpusKey) {
        VectorIndexStatus status = stateHolder.snapshot(corpusKey).status();
        return status == VectorIndexStatus.READY || status == VectorIndexStatus.BUILDING;
    }
}
