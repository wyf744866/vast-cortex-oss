package cn.com.vastbase.vastcortex.rag.corpus;

import cn.com.vastbase.vastcortex.rag.api.KnowledgeQuery;
import cn.com.vastbase.vastcortex.rag.api.RetrievalHit;
import cn.com.vastbase.vastcortex.rag.config.RagProperties;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicy;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicyType;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDefinition;
import cn.com.vastbase.vastcortex.rag.corpus.bundled.BundledCorpusKeys;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusOrigin;
import cn.com.vastbase.vastcortex.rag.corpus.registry.CorpusRegistry;
import cn.com.vastbase.vastcortex.rag.retrieval.impl.RuleCorpusRetriever;
import cn.com.vastbase.vastcortex.rag.retrieval.impl.VectorCorpusRetriever;
import cn.com.vastbase.vastcortex.rag.corpus.bundled.rule.RuleExactIndex;
import cn.com.vastbase.vastcortex.rag.vector.model.VectorIndexSnapshot;
import cn.com.vastbase.vastcortex.rag.vector.support.VectorIndexStateHolder;
import cn.com.vastbase.vastcortex.rag.vector.model.VectorIndexStatus;
import cn.com.vastbase.vastcortex.rag.vector.search.VectorStoreSearcher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.Filter;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CorpusRetrieverSearchTest {

    @TempDir
    Path temp;

    private RuleExactIndex exactIndex;
    private VectorIndexStateHolder state;
    private RagProperties properties;
    private VectorStoreSearcher vectorSearcher;
    private VectorStore vectorStore;
    private CorpusRegistry registry;

    @BeforeEach
    void setUp() throws Exception {
        Path rules = temp.resolve("convert-rule");
        Files.createDirectories(rules);
        Files.writeString(rules.resolve("Oracle到TargetDB_数据类型.md"), """
                ### [t] SAME → T1
                - **通道**: Oracle to Vastbase
                - **源语法**: `SAME_KEY`
                - **说明**: block-1

                ### [t] SAME → T2
                - **通道**: Oracle to Vastbase
                - **源语法**: `SAME_KEY`
                - **说明**: block-2

                ### [t] SAME → T3
                - **通道**: Oracle to Vastbase
                - **源语法**: `SAME_KEY`
                - **说明**: block-3

                ### [t] SAME → T4
                - **通道**: Oracle to Vastbase
                - **源语法**: `SAME_KEY`
                - **说明**: block-4

                ### [t] SAME → T5
                - **通道**: Oracle to Vastbase
                - **源语法**: `SAME_KEY`
                - **说明**: block-5

                ### [t] SAME → T6
                - **通道**: Oracle to Vastbase
                - **源语法**: `SAME_KEY`
                - **说明**: block-6

                ### [t] SAME → T7
                - **通道**: Oracle to Vastbase
                - **源语法**: `SAME_KEY`
                - **说明**: block-7

                ### [t] SAME → T8
                - **通道**: Oracle to Vastbase
                - **源语法**: `SAME_KEY`
                - **说明**: block-8

                ### [t] SAME → T9
                - **通道**: Oracle to Vastbase
                - **源语法**: `SAME_KEY`
                - **说明**: block-9
                """, StandardCharsets.UTF_8);

        exactIndex = new RuleExactIndex();
        exactIndex.loadFrom(rules);
        state = new VectorIndexStateHolder();
        properties = new RagProperties();
        vectorSearcher = new VectorStoreSearcher();
        vectorStore = mock(VectorStore.class);
        vectorSearcher.setVectorStore(BundledCorpusKeys.RULE, vectorStore);
        vectorSearcher.setVectorStore(BundledCorpusKeys.MANUAL, vectorStore);
        registry = mock(CorpusRegistry.class);
        when(registry.find(BundledCorpusKeys.MANUAL)).thenReturn(Optional.of(manualDefinition()));
        when(registry.find(BundledCorpusKeys.RULE)).thenReturn(Optional.empty());
    }

    private static CorpusDefinition manualDefinition() {
        return new CorpusDefinition(
                BundledCorpusKeys.MANUAL,
                "manual",
                "",
                CorpusOrigin.BUNDLED,
                "manual",
                List.of("target_version"),
                ChunkPolicy.of(ChunkPolicyType.MANUAL_PDF_STRUCTURE),
                0,
                0,
                true,
                false);
    }

    private VectorCorpusRetriever manualRetriever() {
        return new VectorCorpusRetriever(registry, state, properties, vectorSearcher);
    }

    @Test
    void ruleHitCountMatchesJoinedBlocksWhenOverMax() {
        state.update(BundledCorpusKeys.RULE, degraded());
        RuleCorpusRetriever rule = new RuleCorpusRetriever(exactIndex, state, properties, vectorSearcher, registry);
        RetrievalHit hit = rule.search(new KnowledgeQuery(BundledCorpusKeys.RULE, "SAME_KEY", Map.of("source_db", "oracle")));
        assertTrue(hit.isHit());
        assertEquals(RetrievalHit.DEFAULT_CONTENT_JOIN_MAX, hit.hitCount());
        assertFalse(hit.content().contains("block-9"));
    }

    @Test
    void manualMissOnEmptyVersion() {
        state.update(BundledCorpusKeys.MANUAL, readySnap());
        VectorCorpusRetriever manual = manualRetriever();
        assertFalse(manual.search(BundledCorpusKeys.MANUAL, "q", Map.of("target_version", "  ")).isHit());
        assertFalse(manual.search(BundledCorpusKeys.MANUAL, "q", Map.of()).isHit());
    }

    @Test
    void manualMissWhenNotReadyOrBuilding() {
        VectorCorpusRetriever manual = manualRetriever();
        for (VectorIndexStatus s : List.of(
                VectorIndexStatus.EMPTY, VectorIndexStatus.DEGRADED, VectorIndexStatus.FAILED)) {
            state.update(BundledCorpusKeys.MANUAL, new VectorIndexSnapshot(s, "h", "", null, "x", System.currentTimeMillis()));
            assertFalse(manual.search(BundledCorpusKeys.MANUAL, "q", Map.of("target_version", "3.0.9")).isHit(),
                    "expected miss for " + s);
        }
    }

    @Test
    void buildingAllowsManualHitWhenStorePresent() {
        state.update(BundledCorpusKeys.MANUAL, new VectorIndexSnapshot(
                VectorIndexStatus.BUILDING, "h", "m", 8, "building", System.currentTimeMillis()));
        when(vectorStore.similaritySearch(any(SearchRequest.class)))
                .thenReturn(List.of(new Document("manual-body")));
        VectorCorpusRetriever manual = manualRetriever();
        RetrievalHit hit = manual.search(BundledCorpusKeys.MANUAL, "CREATE", Map.of("target_version", "3.0.9"));
        assertTrue(hit.isHit());
        assertTrue(hit.content().contains("manual-body"));
    }

    @Test
    void manualSearchPassesScoreThresholdToVectorStore() {
        state.update(BundledCorpusKeys.MANUAL, readySnap());
        properties.getSearch().setScoreThreshold(0.8);
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of());
        VectorCorpusRetriever manual = manualRetriever();
        manual.search(BundledCorpusKeys.MANUAL, "q", Map.of("target_version", "3.0.9"));

        ArgumentCaptor<SearchRequest> captor = ArgumentCaptor.forClass(SearchRequest.class);
        verify(vectorStore).similaritySearch(captor.capture());
        assertEquals(0.8, captor.getValue().getSimilarityThreshold());
    }

    @Test
    void ruleFilterOmitsCorpusClauseAndUsesSourceDb() {
        state.update(BundledCorpusKeys.RULE, readySnap());
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of());
        RuleCorpusRetriever rule = new RuleCorpusRetriever(exactIndex, state, properties, vectorSearcher, registry);
        rule.search(new KnowledgeQuery(BundledCorpusKeys.RULE, "NO_EXACT_MATCH_XYZ", Map.of("source_db", "oracle")));

        ArgumentCaptor<SearchRequest> captor = ArgumentCaptor.forClass(SearchRequest.class);
        verify(vectorStore).similaritySearch(captor.capture());
        Filter.Expression expr = captor.getValue().getFilterExpression();
        assertNull(extractEqValue(expr, "corpus"));
        assertEquals("oracle", extractEqValue(expr, "source_db"));
    }

    @Test
    void manualFilterOmitsCorpusClauseAndUsesTargetVersion() {
        state.update(BundledCorpusKeys.MANUAL, readySnap());
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of());
        VectorCorpusRetriever manual = manualRetriever();
        manual.search(BundledCorpusKeys.MANUAL, "q", Map.of("target_version", "3.0.9"));

        ArgumentCaptor<SearchRequest> captor = ArgumentCaptor.forClass(SearchRequest.class);
        verify(vectorStore).similaritySearch(captor.capture());
        Filter.Expression expr = captor.getValue().getFilterExpression();
        assertNull(extractEqValue(expr, "corpus"));
        assertEquals("3.0.9", extractEqValue(expr, "target_version"));
    }

    @Test
    void customTopKOverridesDefault() {
        state.update(BundledCorpusKeys.MANUAL, readySnap());
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of());
        VectorCorpusRetriever manual = manualRetriever();
        manual.search(BundledCorpusKeys.MANUAL, "q", Map.of("target_version", "3.0.9"), 12);

        ArgumentCaptor<SearchRequest> captor = ArgumentCaptor.forClass(SearchRequest.class);
        verify(vectorStore).similaritySearch(captor.capture());
        assertEquals(12, captor.getValue().getTopK());
    }

    private static VectorIndexSnapshot readySnap() {
        return new VectorIndexSnapshot(
                VectorIndexStatus.READY, "h", "m", 8, "ready", System.currentTimeMillis());
    }

    private static VectorIndexSnapshot degraded() {
        return new VectorIndexSnapshot(
                VectorIndexStatus.DEGRADED, "h", "", null, "exact", System.currentTimeMillis());
    }

    /**
     * Walk AND/EQ expression tree for the value of {@code key == value}；未命中返回 null。
     */
    private static String extractEqValue(Filter.Expression expr, String key) {
        if (expr == null) {
            return null;
        }
        List<Filter.Expression> queue = new ArrayList<>();
        queue.add(expr);
        while (!queue.isEmpty()) {
            Filter.Expression cur = queue.remove(0);
            if (cur.type() == Filter.ExpressionType.EQ
                    && cur.left() instanceof Filter.Key k
                    && key.equals(k.key())
                    && cur.right() instanceof Filter.Value v) {
                Object raw = v.value();
                return raw == null ? null : raw.toString();
            }
            if (cur.left() instanceof Filter.Expression leftExpr) {
                queue.add(leftExpr);
            }
            if (cur.right() instanceof Filter.Expression rightExpr) {
                queue.add(rightExpr);
            }
        }
        return null;
    }
}
