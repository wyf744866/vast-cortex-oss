package cn.com.vastbase.vastcortex.rag.publicapi.service.impl;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexNotFoundException;
import cn.com.vastbase.vastcortex.rag.admin.model.RagSearchResultView;
import cn.com.vastbase.vastcortex.rag.api.KnowledgeQuery;
import cn.com.vastbase.vastcortex.rag.api.KnowledgeRetrieve;
import cn.com.vastbase.vastcortex.rag.config.RagProperties;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDefinition;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusOrigin;
import cn.com.vastbase.vastcortex.rag.corpus.registry.CorpusRegistry;
import cn.com.vastbase.vastcortex.rag.publicapi.constant.PublicRagSearchConstants;
import cn.com.vastbase.vastcortex.rag.publicapi.model.PublicRagCorpusSummary;
import cn.com.vastbase.vastcortex.rag.publicapi.service.PublicRagSearchService;
import cn.com.vastbase.vastcortex.rag.retrieval.CorpusTopKResolver;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 业务 Key 检索实现：MANAGED + enabled 闸门后复用 {@link KnowledgeRetrieve}。
 */
@Service
public class PublicRagSearchServiceImpl implements PublicRagSearchService {

    private final CorpusRegistry corpusRegistry;
    private final KnowledgeRetrieve knowledgeRetrieve;
    private final RagProperties properties;

    public PublicRagSearchServiceImpl(
            CorpusRegistry corpusRegistry,
            KnowledgeRetrieve knowledgeRetrieve,
            RagProperties properties) {
        this.corpusRegistry = corpusRegistry;
        this.knowledgeRetrieve = knowledgeRetrieve;
        this.properties = properties;
    }

    @Override
    public List<PublicRagCorpusSummary> listCorpora() {
        List<PublicRagCorpusSummary> out = new ArrayList<>();
        for (CorpusDefinition definition : corpusRegistry.listAll()) {
            if (!isPublicManaged(definition)) {
                continue;
            }
            out.add(toSummary(definition));
        }
        return List.copyOf(out);
    }

    @Override
    public RagSearchResultView search(
            String corpus, String query, Map<String, String> filters, int topK) {
        CorpusKey corpusKey = CorpusKey.of(corpus);
        CorpusDefinition definition = requirePublicManaged(corpusKey);
        if (query == null || query.isBlank()) {
            throw new VastCortexBadRequestException("query is required");
        }
        Map<String, String> resolvedFilters = filters == null ? Map.of() : filters;
        requireFilterKeysSubset(definition, resolvedFilters);
        int effectiveTopK = resolvePublicTopK(topK, definition);
        boolean available = knowledgeRetrieve.isAvailable(corpusKey);
        KnowledgeQuery queryObj = new KnowledgeQuery(corpusKey, query, resolvedFilters, effectiveTopK);
        return RagSearchResultView.fromHits(knowledgeRetrieve.searchHits(queryObj), available);
    }

    private CorpusDefinition requirePublicManaged(CorpusKey key) {
        CorpusDefinition definition = corpusRegistry.find(key).orElse(null);
        if (definition == null || !isPublicManaged(definition)) {
            throw new VastCortexNotFoundException(PublicRagSearchConstants.CORPUS_NOT_FOUND_MESSAGE);
        }
        return definition;
    }

    private static boolean isPublicManaged(CorpusDefinition definition) {
        return definition.origin() == CorpusOrigin.MANAGED && definition.enabled();
    }

    private PublicRagCorpusSummary toSummary(CorpusDefinition definition) {
        return new PublicRagCorpusSummary(
                definition.key().value(),
                definition.displayName(),
                definition.description(),
                definition.filterKeys(),
                definition.topK(),
                knowledgeRetrieve.isAvailable(definition.key()));
    }

    private static void requireFilterKeysSubset(
            CorpusDefinition definition, Map<String, String> filters) {
        if (filters.isEmpty()) {
            return;
        }
        Set<String> allowed = new HashSet<>(definition.filterKeys());
        for (Map.Entry<String, String> entry : filters.entrySet()) {
            String key = entry.getKey();
            if (key == null || !allowed.contains(key)) {
                throw new VastCortexBadRequestException("unknown filter key: " + key);
            }
            if (entry.getValue() == null) {
                throw new VastCortexBadRequestException("filter value is required: " + key);
            }
        }
    }

    private int resolvePublicTopK(int topK, CorpusDefinition definition) {
        if (topK < 0 || topK > PublicRagSearchConstants.PUBLIC_RAG_SEARCH_TOP_K_MAX) {
            throw new VastCortexBadRequestException(
                    "topK must be between 0 and "
                            + PublicRagSearchConstants.PUBLIC_RAG_SEARCH_TOP_K_MAX);
        }
        if (topK > KnowledgeQuery.USE_CORPUS_DEFAULT) {
            return topK;
        }
        int resolved = CorpusTopKResolver.resolve(topK, definition, properties);
        if (resolved > PublicRagSearchConstants.PUBLIC_RAG_SEARCH_TOP_K_MAX) {
            return PublicRagSearchConstants.PUBLIC_RAG_SEARCH_TOP_K_MAX;
        }
        return resolved;
    }
}
