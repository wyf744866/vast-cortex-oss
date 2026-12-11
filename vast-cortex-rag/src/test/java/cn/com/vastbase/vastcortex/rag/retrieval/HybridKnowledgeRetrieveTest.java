package cn.com.vastbase.vastcortex.rag.retrieval;

import cn.com.vastbase.vastcortex.rag.api.KnowledgeQuery;
import cn.com.vastbase.vastcortex.rag.api.RetrievalHit;
import cn.com.vastbase.vastcortex.rag.api.RetrievalHitItem;
import cn.com.vastbase.vastcortex.rag.api.RetrievalSource;
import cn.com.vastbase.vastcortex.rag.api.SearchPolicy;
import cn.com.vastbase.vastcortex.rag.corpus.bundled.BundledCorpusKeys;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicy;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicyType;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDefinition;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusOrigin;
import cn.com.vastbase.vastcortex.rag.corpus.registry.CorpusRegistry;
import cn.com.vastbase.vastcortex.rag.retrieval.impl.RuleCorpusRetriever;
import cn.com.vastbase.vastcortex.rag.retrieval.impl.VectorCorpusRetriever;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class HybridKnowledgeRetrieveTest {

    @Test
    void dispatchesRuleAndManual() {
        RuleCorpusRetriever ruleRetriever = mock(RuleCorpusRetriever.class);
        VectorCorpusRetriever vectorRetriever = mock(VectorCorpusRetriever.class);
        CorpusRegistry registry = mock(CorpusRegistry.class);
        when(ruleRetriever.searchHits(any(KnowledgeQuery.class)))
                .thenReturn(List.of(new RetrievalHitItem("rule-hit", null, RetrievalSource.EXACT)));
        when(vectorRetriever.searchHits(any(KnowledgeQuery.class)))
                .thenReturn(List.of(new RetrievalHitItem("manual-hit", null, RetrievalSource.VECTOR)));

        HybridKnowledgeRetrieve hybrid = new HybridKnowledgeRetrieve(ruleRetriever, vectorRetriever, registry);

        RetrievalHit ruleHit = hybrid.search(
                new KnowledgeQuery(BundledCorpusKeys.RULE, "k", Map.of("source_db", "oracle")),
                SearchPolicy.DEFAULT);
        assertEquals("rule-hit", ruleHit.content());

        RetrievalHit manualHit = hybrid.search(
                new KnowledgeQuery(
                        BundledCorpusKeys.MANUAL, "k", Map.of("target_version", "3.0.9")),
                SearchPolicy.CONVERT_MANUAL);
        assertEquals("manual-hit", manualHit.content());
    }

    @Test
    void searchUsesKnowledgeQueryFilters() {
        RuleCorpusRetriever ruleRetriever = mock(RuleCorpusRetriever.class);
        VectorCorpusRetriever vectorRetriever = mock(VectorCorpusRetriever.class);
        CorpusRegistry registry = mock(CorpusRegistry.class);
        when(vectorRetriever.searchHits(any(KnowledgeQuery.class)))
                .thenReturn(List.of(new RetrievalHitItem("generic-hit", null, RetrievalSource.VECTOR)));

        HybridKnowledgeRetrieve hybrid = new HybridKnowledgeRetrieve(ruleRetriever, vectorRetriever, registry);
        RetrievalHit hit = hybrid.search(new KnowledgeQuery(
                BundledCorpusKeys.MANUAL, "q", Map.of("target_version", "3.0.9")));
        assertEquals("generic-hit", hit.content());
    }

    @Test
    void registeredCorporaFromRegistry() {
        RuleCorpusRetriever ruleRetriever = mock(RuleCorpusRetriever.class);
        VectorCorpusRetriever vectorRetriever = mock(VectorCorpusRetriever.class);
        CorpusRegistry registry = mock(CorpusRegistry.class);
        CorpusDefinition rule = bundled(BundledCorpusKeys.RULE);
        CorpusDefinition manual = bundled(BundledCorpusKeys.MANUAL);
        when(registry.listEnabled()).thenReturn(List.of(rule, manual));

        HybridKnowledgeRetrieve hybrid = new HybridKnowledgeRetrieve(ruleRetriever, vectorRetriever, registry);
        List<CorpusKey> keys = hybrid.registeredCorpora();
        assertEquals(2, keys.size());
        assertTrue(keys.contains(BundledCorpusKeys.RULE));
        assertTrue(keys.contains(BundledCorpusKeys.MANUAL));
    }

    @Test
    void convertManualMissesOnBlankVersion() {
        HybridKnowledgeRetrieve hybrid = new HybridKnowledgeRetrieve(
                mock(RuleCorpusRetriever.class),
                mock(VectorCorpusRetriever.class),
                mock(CorpusRegistry.class));
        RetrievalHit hit = hybrid.search(
                new KnowledgeQuery(BundledCorpusKeys.MANUAL, "q", Map.of()),
                SearchPolicy.CONVERT_MANUAL);
        assertFalse(hit.isHit());
    }

    private static CorpusDefinition bundled(CorpusKey key) {
        ChunkPolicyType policy = BundledCorpusKeys.RULE.equals(key)
                ? ChunkPolicyType.RULE_HEADING
                : ChunkPolicyType.MANUAL_PDF_STRUCTURE;
        return new CorpusDefinition(
                key,
                key.value(),
                "",
                CorpusOrigin.BUNDLED,
                key.value(),
                List.of(),
                ChunkPolicy.of(policy),
                0,
                0,
                true,
                false);
    }
}
