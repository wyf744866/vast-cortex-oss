package cn.com.vastbase.vastcortex.rag.corpus.bundled.rule;

import cn.com.vastbase.vastcortex.rag.retrieval.HybridKnowledgeRetrieve;
import cn.com.vastbase.vastcortex.rag.api.KnowledgeQuery;
import cn.com.vastbase.vastcortex.rag.api.KnowledgeRetrieve;
import cn.com.vastbase.vastcortex.rag.api.RetrievalHit;
import cn.com.vastbase.vastcortex.rag.api.SearchPolicy;
import cn.com.vastbase.vastcortex.rag.config.RagProperties;
import cn.com.vastbase.vastcortex.rag.corpus.bundled.BundledCorpusKeys;
import cn.com.vastbase.vastcortex.rag.retrieval.impl.RuleCorpusRetriever;
import cn.com.vastbase.vastcortex.rag.retrieval.impl.VectorCorpusRetriever;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicy;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicyType;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDefinition;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusOrigin;
import cn.com.vastbase.vastcortex.rag.corpus.registry.CorpusRegistry;
import cn.com.vastbase.vastcortex.rag.vector.model.VectorIndexSnapshot;
import cn.com.vastbase.vastcortex.rag.vector.support.VectorIndexStateHolder;
import cn.com.vastbase.vastcortex.rag.vector.model.VectorIndexStatus;
import cn.com.vastbase.vastcortex.rag.vector.search.VectorStoreSearcher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RuleExactIndexTest {

    @TempDir
    Path temp;

    private KnowledgeRetrieve retrieve;

    @BeforeEach
    void setUp() throws Exception {
        Path rules = temp.resolve("convert-rule");
        Files.createDirectories(rules);
        Files.writeString(rules.resolve("Oracle到TargetDB_数据类型.md"), """
                ### [数值类型] NUMBER(p,s) 精度在0-38 → NUMBER(p,s)
                - **通道**: Oracle to Vastbase
                - **源语法**: `NUMBER(p,s)` 其中 p 和 s 均在 0~38 范围内
                - **目标语法**: `NUMBER(p,s)`
                - **说明**: oracle-number-rule
                """, StandardCharsets.UTF_8);
        Files.writeString(rules.resolve("MySQL到TargetDB_数据类型.md"), """
                ### [数值类型] DECIMAL(p,s) → DECIMAL(p,s)
                - **通道**: MySQL to Vastbase
                - **源语法**: `DECIMAL(p,s)`
                - **目标语法**: `DECIMAL(p,s)`
                - **说明**: mysql-decimal-rule
                """, StandardCharsets.UTF_8);

        RuleExactIndex index = new RuleExactIndex();
        index.loadFrom(rules);
        VectorIndexStateHolder state = new VectorIndexStateHolder();
        state.update(BundledCorpusKeys.RULE, new VectorIndexSnapshot(
                VectorIndexStatus.DEGRADED, "h", "", null, "exact only", System.currentTimeMillis()));
        RagProperties properties = new RagProperties();
        VectorStoreSearcher vectorSearcher = new VectorStoreSearcher();
        CorpusRegistry registry = mock(CorpusRegistry.class);
        CorpusDefinition manual = new CorpusDefinition(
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
        when(registry.find(BundledCorpusKeys.MANUAL)).thenReturn(Optional.of(manual));
        when(registry.listEnabled()).thenReturn(List.of(manual));
        RuleCorpusRetriever ruleRetriever = new RuleCorpusRetriever(index, state, properties, vectorSearcher, registry);
        VectorCorpusRetriever vectorRetriever =
                new VectorCorpusRetriever(registry, state, properties, vectorSearcher);
        retrieve = new HybridKnowledgeRetrieve(ruleRetriever, vectorRetriever, registry);
    }

    @Test
    void numberPrecisionHitsOracleRule() {
        RetrievalHit hit = retrieve.search(
                new KnowledgeQuery(BundledCorpusKeys.RULE, "NUMBER(10,2)", Map.of("source_db", "oracle")),
                SearchPolicy.DEFAULT);
        assertTrue(hit.isHit());
        assertTrue(hit.content().contains("oracle-number-rule"));
    }

    @Test
    void doesNotLeakAcrossSourceDb() {
        RetrievalHit mysql = retrieve.search(
                new KnowledgeQuery(BundledCorpusKeys.RULE, "NUMBER(10,2)", Map.of("source_db", "mysql")),
                SearchPolicy.DEFAULT);
        assertFalse(mysql.isHit());

        RetrievalHit oracle = retrieve.search(
                new KnowledgeQuery(BundledCorpusKeys.RULE, "DECIMAL(10,2)", Map.of("source_db", "oracle")),
                SearchPolicy.DEFAULT);
        assertFalse(oracle.isHit());

        RetrievalHit mysqlDecimal = retrieve.search(
                new KnowledgeQuery(BundledCorpusKeys.RULE, "DECIMAL(10,2)", Map.of("source_db", "mysql")),
                SearchPolicy.DEFAULT);
        assertTrue(mysqlDecimal.isHit());
        assertTrue(mysqlDecimal.content().contains("mysql-decimal-rule"));
        assertFalse(mysqlDecimal.content().contains("oracle-number-rule"));
    }

    @Test
    void manualMissWithoutVector() {
        RetrievalHit hit = retrieve.search(
                new KnowledgeQuery(
                        BundledCorpusKeys.MANUAL, "CREATE TABLE", Map.of("target_version", "3.0.9")),
                SearchPolicy.CONVERT_MANUAL);
        assertFalse(hit.isHit());
    }
}
