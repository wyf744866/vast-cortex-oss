package cn.com.vastbase.vastcortex.rag.corpus.model;

import cn.com.vastbase.vastcortex.rag.corpus.bundled.BundledCorpusKeys;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CorpusKeyTest {

    @Test
    void ruleAndManualMetaKeysCompatibleWithLegacy() {
        assertEquals("rule", BundledCorpusKeys.RULE.metaKey());
        assertEquals("manual", BundledCorpusKeys.MANUAL.metaKey());
        assertEquals("rag_vector_store_rule", BundledCorpusKeys.RULE.vectorTableName());
        assertEquals("rag_vector_store_manual", BundledCorpusKeys.MANUAL.vectorTableName());
        assertEquals("convert-rule", BundledCorpusKeys.directoryName(BundledCorpusKeys.RULE));
        assertEquals("manual", BundledCorpusKeys.directoryName(BundledCorpusKeys.MANUAL));
    }

    @Test
    void rejectsInvalidKey() {
        assertThrows(Exception.class, () -> CorpusKey.of("Ops-Runbook"));
        assertThrows(Exception.class, () -> CorpusKey.of(""));
    }

    @Test
    void indexNamesDerivedPerTableAndDoNotCollide() {
        String ruleIndex = CorpusKey.vectorIndexName(BundledCorpusKeys.RULE.vectorTableName());
        String manualIndex = CorpusKey.vectorIndexName(BundledCorpusKeys.MANUAL.vectorTableName());
        String ruleNextIndex = CorpusKey.vectorIndexName(BundledCorpusKeys.RULE.nextTableName());
        assertEquals("rag_vector_store_rule_index", ruleIndex);
        assertEquals("rag_vector_store_manual_index", manualIndex);
        assertNotEquals(ruleIndex, manualIndex);
        assertNotEquals(ruleIndex, ruleNextIndex);
        assertNotEquals("spring_ai_vector_index", ruleIndex);
    }

    @Test
    void acceptsSnakeCaseManagedKey() {
        CorpusKey key = CorpusKey.of("ops_runbook");
        assertEquals("ops_runbook", key.value());
        assertEquals("rag_vector_store_ops_runbook", key.vectorTableName());
    }
}
