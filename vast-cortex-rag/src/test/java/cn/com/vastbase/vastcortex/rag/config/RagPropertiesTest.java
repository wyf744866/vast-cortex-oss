package cn.com.vastbase.vastcortex.rag.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RagPropertiesTest {

    @Test
    void vectorBackendParseRequired() {
        assertEquals(RagProperties.VectorBackend.PGVECTOR, RagProperties.VectorBackend.parseRequired("pgvector"));
        assertEquals(RagProperties.VectorBackend.VASTBASE, RagProperties.VectorBackend.parseRequired(" vastbase "));
        assertThrows(IllegalArgumentException.class, () -> RagProperties.VectorBackend.parseRequired(null));
        assertThrows(IllegalArgumentException.class, () -> RagProperties.VectorBackend.parseRequired(""));
        assertThrows(IllegalArgumentException.class, () -> RagProperties.VectorBackend.parseRequired("oracle"));
    }

    @Test
    void vectorBackendRequireConfiguredFailsWhenMissing() {
        RagProperties.Vector vector = new RagProperties.Vector();
        assertThrows(IllegalStateException.class, vector::requireConfigured);
        vector.setBackend(RagProperties.VectorBackend.PGVECTOR);
        assertDoesNotThrow(vector::requireConfigured);
    }

    @Test
    void searchDefaultsAlignWithYml() {
        RagProperties.Search search = new RagProperties().getSearch();
        assertEquals(RagProperties.DEFAULT_RULE_TOP_K, search.getRuleTopK());
        assertEquals(5, search.getRuleTopK());
        assertEquals(RagProperties.DEFAULT_MANUAL_TOP_K, search.getManualTopK());
        assertEquals(3, search.getManualTopK());
        assertEquals(RagProperties.DEFAULT_SCORE_THRESHOLD, search.getScoreThreshold());
        assertEquals(0.3, search.getScoreThreshold());
    }

    @Test
    void scoreThresholdAcceptsZeroToOne() {
        RagProperties.Search search = new RagProperties.Search();
        assertDoesNotThrow(() -> search.setScoreThreshold(0.0));
        assertDoesNotThrow(() -> search.setScoreThreshold(1.0));
        assertDoesNotThrow(() -> search.setScoreThreshold(0.5));
        assertEquals(0.5, search.getScoreThreshold());
    }

    @Test
    void scoreThresholdRejectsOutOfRange() {
        RagProperties.Search search = new RagProperties.Search();
        assertThrows(IllegalArgumentException.class, () -> search.setScoreThreshold(-0.1));
        assertThrows(IllegalArgumentException.class, () -> search.setScoreThreshold(1.1));
    }

    @Test
    void manualIngestDefaults() {
        RagProperties.Ingest.Manual manual = new RagProperties().getIngest().getManual();
        assertEquals(RagProperties.DEFAULT_MANUAL_CHUNK_TOKEN_SIZE, manual.getChunkTokenSize());
        assertEquals(RagProperties.DEFAULT_MANUAL_MIN_CHUNK_SIZE_CHARS, manual.getMinChunkSizeChars());
        assertEquals(RagProperties.DEFAULT_MANUAL_HEADER_FOOTER_MIN_RATIO, manual.getHeaderFooterMinRatio());
        assertEquals(RagProperties.DEFAULT_MANUAL_TOC_LINE_RATIO_THRESHOLD, manual.getTocLineRatioThreshold());
    }

    @Test
    void manualIngestSettersIndependent() {
        RagProperties.Ingest.Manual manual = new RagProperties.Ingest.Manual();
        manual.setChunkTokenSize(512);
        manual.setMinChunkSizeChars(350);
        manual.setHeaderFooterMinRatio(0.6);
        manual.setTocLineRatioThreshold(0.4);
        assertEquals(512, manual.getChunkTokenSize());
        assertEquals(350, manual.getMinChunkSizeChars());
        assertEquals(0.6, manual.getHeaderFooterMinRatio());
        assertEquals(0.4, manual.getTocLineRatioThreshold());

        // 手册参数与规则侧 ingest.rule.* 解耦：互不影响。
        RagProperties.Ingest ingest = new RagProperties.Ingest();
        ingest.getManual().setChunkTokenSize(512);
        assertEquals(RagProperties.DEFAULT_RULE_CHUNK_TOKEN_SIZE, ingest.getRule().getChunkTokenSize());
    }

    @Test
    void ruleIngestDefaultsAndSetters() {
        RagProperties.Ingest.Rule rule = new RagProperties.Ingest.Rule();
        assertEquals(RagProperties.DEFAULT_RULE_CHUNK_TOKEN_SIZE, rule.getChunkTokenSize());
        assertEquals(RagProperties.DEFAULT_RULE_MIN_CHUNK_SIZE_CHARS, rule.getMinChunkSizeChars());
        rule.setChunkTokenSize(512);
        rule.setMinChunkSizeChars(350);
        assertEquals(512, rule.getChunkTokenSize());
        assertEquals(350, rule.getMinChunkSizeChars());
    }

    @Test
    void embedBatchSizeDefaultAndValidation() {
        RagProperties.Ingest ingest = new RagProperties().getIngest();
        assertEquals(RagProperties.DEFAULT_EMBED_BATCH_SIZE, ingest.getEmbedBatchSize());
        ingest.setEmbedBatchSize(16);
        assertEquals(16, ingest.getEmbedBatchSize());
        assertThrows(IllegalArgumentException.class, () -> ingest.setEmbedBatchSize(0));
    }

    @Test
    void embedRetryDefaults() {
        RagProperties.Ingest ingest = new RagProperties().getIngest();
        assertEquals(RagProperties.DEFAULT_EMBED_RETRY_MAX_ATTEMPTS, ingest.getEmbedRetryMaxAttempts());
        assertEquals(RagProperties.DEFAULT_EMBED_RETRY_INITIAL_EXPONENT, ingest.getEmbedRetryInitialExponent());
    }

    @Test
    void embedRetryMaxAttemptsAcceptsBounds() {
        RagProperties.Ingest ingest = new RagProperties.Ingest();
        ingest.setEmbedRetryMaxAttempts(RagProperties.EMBED_RETRY_MAX_ATTEMPTS_MIN);
        assertEquals(RagProperties.EMBED_RETRY_MAX_ATTEMPTS_MIN, ingest.getEmbedRetryMaxAttempts());
        ingest.setEmbedRetryMaxAttempts(RagProperties.EMBED_RETRY_MAX_ATTEMPTS_MAX);
        assertEquals(RagProperties.EMBED_RETRY_MAX_ATTEMPTS_MAX, ingest.getEmbedRetryMaxAttempts());
    }

    @Test
    void embedRetryMaxAttemptsRejectsOutOfRange() {
        RagProperties.Ingest ingest = new RagProperties.Ingest();
        assertThrows(IllegalArgumentException.class, () -> ingest.setEmbedRetryMaxAttempts(0));
        assertThrows(IllegalArgumentException.class,
                () -> ingest.setEmbedRetryMaxAttempts(RagProperties.EMBED_RETRY_MAX_ATTEMPTS_MAX + 1));
    }

    @Test
    void embedRetryInitialExponentAcceptsBounds() {
        RagProperties.Ingest ingest = new RagProperties.Ingest();
        ingest.setEmbedRetryInitialExponent(RagProperties.EMBED_RETRY_INITIAL_EXPONENT_MIN);
        assertEquals(RagProperties.EMBED_RETRY_INITIAL_EXPONENT_MIN, ingest.getEmbedRetryInitialExponent());
        ingest.setEmbedRetryInitialExponent(RagProperties.EMBED_RETRY_INITIAL_EXPONENT_MAX);
        assertEquals(RagProperties.EMBED_RETRY_INITIAL_EXPONENT_MAX, ingest.getEmbedRetryInitialExponent());
    }

    @Test
    void embedRetryInitialExponentRejectsOutOfRange() {
        RagProperties.Ingest ingest = new RagProperties.Ingest();
        assertThrows(IllegalArgumentException.class, () -> ingest.setEmbedRetryInitialExponent(-1));
        assertThrows(IllegalArgumentException.class,
                () -> ingest.setEmbedRetryInitialExponent(RagProperties.EMBED_RETRY_INITIAL_EXPONENT_MAX + 1));
    }
}
