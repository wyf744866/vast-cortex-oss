package cn.com.vastbase.vastcortex.rag.retrieval.impl;

import cn.com.vastbase.vastcortex.common.model.SourceDbType;
import cn.com.vastbase.vastcortex.rag.api.RetrievalHitItem;
import cn.com.vastbase.vastcortex.rag.api.RetrievalSource;
import cn.com.vastbase.vastcortex.rag.api.KnowledgeQuery;
import cn.com.vastbase.vastcortex.rag.config.RagProperties;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDefinition;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import cn.com.vastbase.vastcortex.rag.corpus.bundled.BundledCorpusKeys;
import cn.com.vastbase.vastcortex.rag.corpus.bundled.rule.RuleExactIndex;
import cn.com.vastbase.vastcortex.rag.corpus.registry.CorpusRegistry;
import cn.com.vastbase.vastcortex.rag.retrieval.CorpusRetriever;
import cn.com.vastbase.vastcortex.rag.retrieval.CorpusTopKResolver;
import cn.com.vastbase.vastcortex.rag.vector.support.VectorIndexStateHolder;
import cn.com.vastbase.vastcortex.rag.vector.model.VectorIndexStatus;
import cn.com.vastbase.vastcortex.rag.vector.search.VectorStoreSearcher;
import org.apache.commons.lang3.StringUtils;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.filter.Filter;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 规则语料检索：精确索引优先，向量就绪（READY / BUILDING）时补足 topK。
 */
@Component
public class RuleCorpusRetriever implements CorpusRetriever {

    private final RuleExactIndex exactIndex;
    private final VectorIndexStateHolder stateHolder;
    private final RagProperties properties;
    private final VectorStoreSearcher vectorSearcher;
    private final CorpusRegistry registry;

    public RuleCorpusRetriever(RuleExactIndex exactIndex,
                               VectorIndexStateHolder stateHolder,
                               RagProperties properties,
                               VectorStoreSearcher vectorSearcher,
                               CorpusRegistry registry) {
        this.exactIndex = exactIndex;
        this.stateHolder = stateHolder;
        this.properties = properties;
        this.vectorSearcher = vectorSearcher;
        this.registry = registry;
    }

    @Override
    public CorpusKey corpusKey() {
        return BundledCorpusKeys.RULE;
    }

    @Override
    public List<RetrievalHitItem> searchHits(KnowledgeQuery query) {
        if (query == null || query.text() == null || query.text().isBlank()) {
            return List.of();
        }
        String sourceDbType = resolveSourceDbType(query);
        int ruleTopK = resolveRuleTopK(query.topK());
        String text = query.text();
        List<String> exact = exactIndex.lookup(text, sourceDbType);
        List<RetrievalHitItem> hits = new ArrayList<>();
        for (String exactText : exact) {
            if (exactText == null || exactText.isBlank()) {
                continue;
            }
            hits.add(new RetrievalHitItem(exactText, null, RetrievalSource.EXACT));
        }
        if (hits.size() < ruleTopK
                && vectorReady()
                && StringUtils.isNotBlank(text)) {
            FilterExpressionBuilder b = new FilterExpressionBuilder();
            Filter.Expression filter = b.eq("source_db", SourceDbType.normalizeValue(sourceDbType)).build();
            List<Document> docs = vectorSearcher.search(
                    corpusKey(),
                    text,
                    ruleTopK - hits.size(),
                    filter,
                    properties.getSearch().getScoreThreshold());
            for (Document doc : docs) {
                String docText = doc.getText();
                if (docText == null || docText.isBlank()) {
                    continue;
                }
                boolean duplicate = false;
                for (RetrievalHitItem existing : hits) {
                    if (docText.equals(existing.content())) {
                        duplicate = true;
                        break;
                    }
                }
                if (!duplicate) {
                    hits.add(new RetrievalHitItem(docText, doc.getScore(), RetrievalSource.VECTOR));
                }
            }
        }
        return hits;
    }

    @Override
    public boolean isAvailable() {
        return vectorReady();
    }

    private boolean vectorReady() {
        VectorIndexStatus status = stateHolder.snapshot(corpusKey()).status();
        return status == VectorIndexStatus.READY || status == VectorIndexStatus.BUILDING;
    }

    private static String resolveSourceDbType(KnowledgeQuery query) {
        if (!query.filters().containsKey("source_db")) {
            return null;
        }
        String value = query.filters().get("source_db");
        if (value == null || value.isBlank()) {
            return null;
        }
        return value;
    }

    private int resolveRuleTopK(int queryTopK) {
        Optional<CorpusDefinition> definitionOpt = registry.find(corpusKey());
        if (definitionOpt.isEmpty()) {
            if (queryTopK > KnowledgeQuery.USE_CORPUS_DEFAULT) {
                return queryTopK;
            }
            return properties.getSearch().getRuleTopK();
        }
        return CorpusTopKResolver.resolve(queryTopK, definitionOpt.get(), properties);
    }
}
