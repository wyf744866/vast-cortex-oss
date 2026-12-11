package cn.com.vastbase.vastcortex.rag.vector.search;

import cn.com.vastbase.vastcortex.common.exception.VastCortexRagException;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.Filter;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 向量检索门面：按 {@link CorpusKey} 持有各自当前可用的 {@link VectorStore}。
 */
@Component
public class VectorStoreSearcher {

    private static final Logger log = LoggerFactory.getLogger(VectorStoreSearcher.class);
    private static final int QUERY_LOG_MAX_CHARS = 80;
    private static final double SCORE_THRESHOLD_DISABLED = 0.0;

    private final ConcurrentHashMap<CorpusKey, AtomicReference<VectorStore>> stores =
            new ConcurrentHashMap<>();

    public void setVectorStore(CorpusKey corpusKey, VectorStore vectorStore) {
        slot(corpusKey).set(vectorStore);
    }

    /**
     * 摘除语料检索槽（删除/禁用场景库时调用，避免持有已 DROP 表的 VectorStore）。
     */
    public void removeCorpus(CorpusKey corpusKey) {
        if (corpusKey == null) {
            throw new VastCortexRagException("corpus key is required");
        }
        stores.remove(corpusKey);
    }

    public List<Document> search(CorpusKey corpusKey, String query, int topK,
                                 Filter.Expression filter, double scoreThreshold) {
        VectorStore store = slot(corpusKey).get();
        if (store == null || topK <= 0) {
            return List.of();
        }
        try {
            SearchRequest.Builder requestBuilder = SearchRequest.builder()
                    .query(query)
                    .topK(topK)
                    .filterExpression(filter);
            if (scoreThreshold > SCORE_THRESHOLD_DISABLED) {
                requestBuilder.similarityThreshold(scoreThreshold);
            } else {
                requestBuilder.similarityThresholdAll();
            }
            List<Document> hits = store.similaritySearch(requestBuilder.build());
            if (log.isDebugEnabled()) {
                log.debug("[{}] vector search: topK={}, hits={}, query={}",
                        corpusKey, topK, hits.size(), summarizeQuery(query));
            }
            return hits;
        } catch (RuntimeException e) {
            log.warn("[{}] vector search failed (query={}): {}",
                    corpusKey, summarizeQuery(query), e.toString());
            return List.of();
        }
    }

    private AtomicReference<VectorStore> slot(CorpusKey corpusKey) {
        if (corpusKey == null) {
            throw new VastCortexRagException("corpus key is required");
        }
        return stores.computeIfAbsent(corpusKey, k -> new AtomicReference<>());
    }

    private static String summarizeQuery(String query) {
        if (query == null) {
            return "";
        }
        if (query.length() <= QUERY_LOG_MAX_CHARS) {
            return query;
        }
        return query.substring(0, QUERY_LOG_MAX_CHARS) + "...";
    }
}
