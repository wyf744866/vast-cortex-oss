package cn.com.vastbase.vastcortex.rag.retrieval;

import cn.com.vastbase.vastcortex.rag.api.KnowledgeQuery;
import cn.com.vastbase.vastcortex.rag.api.KnowledgeRetrieve;
import cn.com.vastbase.vastcortex.rag.api.RetrievalHitItem;
import cn.com.vastbase.vastcortex.rag.api.SearchPolicy;
import cn.com.vastbase.vastcortex.rag.corpus.bundled.BundledCorpusKeys;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDefinition;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import cn.com.vastbase.vastcortex.rag.corpus.registry.CorpusRegistry;
import cn.com.vastbase.vastcortex.rag.retrieval.impl.RuleCorpusRetriever;
import cn.com.vastbase.vastcortex.rag.retrieval.impl.VectorCorpusRetriever;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 检索编排：{@code rule} → {@link RuleCorpusRetriever}；其余已注册库 → {@link VectorCorpusRetriever}。
 */
@Service
public class HybridKnowledgeRetrieve implements KnowledgeRetrieve {

    private final Map<CorpusKey, CorpusRetriever> specializedRetrievers;
    private final VectorCorpusRetriever vectorRetriever;
    private final CorpusRegistry registry;

    public HybridKnowledgeRetrieve(RuleCorpusRetriever ruleRetriever,
                                   VectorCorpusRetriever vectorRetriever,
                                   CorpusRegistry registry) {
        this.vectorRetriever = vectorRetriever;
        this.registry = registry;
        Map<CorpusKey, CorpusRetriever> retrievers = new HashMap<>();
        retrievers.put(BundledCorpusKeys.RULE, ruleRetriever);
        this.specializedRetrievers = Map.copyOf(retrievers);
    }

    @Override
    public List<RetrievalHitItem> searchHits(KnowledgeQuery query, SearchPolicy policy) {
        if (query == null || query.corpus() == null) {
            return List.of();
        }
        SearchPolicy effective = policy == null ? SearchPolicy.DEFAULT : policy;
        if (effective.violatesRequiredFilters(query.filters())) {
            return List.of();
        }
        CorpusRetriever specialized = specializedRetrievers.get(query.corpus());
        if (specialized != null) {
            return specialized.searchHits(query);
        }
        return vectorRetriever.searchHits(query);
    }

    @Override
    public boolean isAvailable(CorpusKey corpus) {
        if (corpus == null) {
            return false;
        }
        CorpusRetriever specialized = specializedRetrievers.get(corpus);
        if (specialized != null) {
            return specialized.isAvailable();
        }
        return vectorRetriever.isAvailable(corpus);
    }

    @Override
    public List<CorpusKey> registeredCorpora() {
        List<CorpusDefinition> enabled = registry.listEnabled();
        CorpusKey[] keys = new CorpusKey[enabled.size()];
        for (int i = 0; i < enabled.size(); i++) {
            keys[i] = enabled.get(i).key();
        }
        return List.of(keys);
    }
}
