package cn.com.vastbase.vastcortex.rag.publicapi.service;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexNotFoundException;
import cn.com.vastbase.vastcortex.rag.admin.model.RagSearchResultView;
import cn.com.vastbase.vastcortex.rag.api.KnowledgeQuery;
import cn.com.vastbase.vastcortex.rag.api.KnowledgeRetrieve;
import cn.com.vastbase.vastcortex.rag.api.RetrievalHitItem;
import cn.com.vastbase.vastcortex.rag.api.RetrievalSource;
import cn.com.vastbase.vastcortex.rag.config.RagProperties;
import cn.com.vastbase.vastcortex.rag.corpus.bundled.BundledCorpusKeys;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicy;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicyType;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDefinition;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusOrigin;
import cn.com.vastbase.vastcortex.rag.corpus.registry.CorpusRegistry;
import cn.com.vastbase.vastcortex.rag.corpus.store.CorpusFileStoreConstants;
import cn.com.vastbase.vastcortex.rag.publicapi.constant.PublicRagSearchConstants;
import cn.com.vastbase.vastcortex.rag.publicapi.model.PublicRagCorpusSummary;
import cn.com.vastbase.vastcortex.rag.publicapi.service.impl.PublicRagSearchServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 业务 Key 检索：范围闸门、参数边界与 topK 解析。
 */
class PublicRagSearchServiceTest {

    private static final String DEMO_KEY = "demo_kb";
    private static final String DISABLED_KEY = "disabled_kb";
    private static final String CORPUS_NOT_FOUND = "corpus not found";

    private CorpusRegistry corpusRegistry;
    private KnowledgeRetrieve knowledgeRetrieve;
    private PublicRagSearchService service;

    @BeforeEach
    void setUp() {
        corpusRegistry = mock(CorpusRegistry.class);
        knowledgeRetrieve = mock(KnowledgeRetrieve.class);
        service = new PublicRagSearchServiceImpl(corpusRegistry, knowledgeRetrieve, new RagProperties());
        when(corpusRegistry.listAll()).thenReturn(List.of(
                managed(DEMO_KEY, true, 8, List.of("source_db")),
                managed(DISABLED_KEY, false, 5, List.of()),
                bundled(BundledCorpusKeys.RULE, ChunkPolicyType.RULE_HEADING),
                bundled(BundledCorpusKeys.MANUAL, ChunkPolicyType.MANUAL_PDF_STRUCTURE)));
        when(corpusRegistry.find(CorpusKey.of(DEMO_KEY)))
                .thenReturn(Optional.of(managed(DEMO_KEY, true, 8, List.of("source_db"))));
        when(corpusRegistry.find(CorpusKey.of(DISABLED_KEY)))
                .thenReturn(Optional.of(managed(DISABLED_KEY, false, 5, List.of())));
        when(corpusRegistry.find(BundledCorpusKeys.RULE))
                .thenReturn(Optional.of(bundled(BundledCorpusKeys.RULE, ChunkPolicyType.RULE_HEADING)));
        when(corpusRegistry.find(BundledCorpusKeys.MANUAL))
                .thenReturn(Optional.of(bundled(BundledCorpusKeys.MANUAL, ChunkPolicyType.MANUAL_PDF_STRUCTURE)));
        when(corpusRegistry.find(CorpusKey.of("missing_kb"))).thenReturn(Optional.empty());
        when(knowledgeRetrieve.isAvailable(CorpusKey.of(DEMO_KEY))).thenReturn(true);
        when(knowledgeRetrieve.searchHits(any(KnowledgeQuery.class))).thenReturn(List.of(
                new RetrievalHitItem("hello corpus", 0.91, RetrievalSource.VECTOR)));
    }

    @Test
    void listReturnsOnlyEnabledManaged() {
        List<PublicRagCorpusSummary> listed = service.listCorpora();
        assertEquals(1, listed.size());
        PublicRagCorpusSummary item = listed.get(0);
        assertEquals(DEMO_KEY, item.key());
        assertEquals("demo_kb", item.displayName());
        assertEquals("desc", item.description());
        assertEquals(List.of("source_db"), item.filterKeys());
        assertEquals(8, item.topK());
        assertTrue(item.available());
    }

    @Test
    void listTreatsNullDescriptionAsEmpty() {
        when(corpusRegistry.listAll()).thenReturn(List.of(
                new CorpusDefinition(
                        CorpusKey.of(DEMO_KEY),
                        "demo_kb",
                        null,
                        CorpusOrigin.MANAGED,
                        DEMO_KEY,
                        List.of("source_db"),
                        ChunkPolicy.of(ChunkPolicyType.GENERIC_TOKEN),
                        8,
                        1,
                        true,
                        false)));
        List<PublicRagCorpusSummary> listed = service.listCorpora();
        assertEquals("", listed.get(0).description());
    }

    @Test
    void searchEnabledManagedReturnsHits() {
        RagSearchResultView result = service.search(DEMO_KEY, "hello", Map.of("source_db", "pg"), 3);
        assertEquals(1, result.hitCount());
        assertEquals(RetrievalSource.VECTOR, result.source());
        assertTrue(result.corpusAvailable());
        assertFalse(result.content().isBlank());
        ArgumentCaptor<KnowledgeQuery> captor = ArgumentCaptor.forClass(KnowledgeQuery.class);
        verify(knowledgeRetrieve).searchHits(captor.capture());
        assertEquals(3, captor.getValue().topK());
        assertEquals("pg", captor.getValue().filters().get("source_db"));
    }

    @Test
    void searchUnavailableIndexStillReturnsEmptyHits() {
        when(knowledgeRetrieve.isAvailable(CorpusKey.of(DEMO_KEY))).thenReturn(false);
        when(knowledgeRetrieve.searchHits(any(KnowledgeQuery.class))).thenReturn(List.of());
        RagSearchResultView result = service.search(DEMO_KEY, "hello", null, 3);
        assertEquals(0, result.hitCount());
        assertFalse(result.corpusAvailable());
    }

    @Test
    void searchMissingDisabledAndBundledShareNotFoundMessage() {
        VastCortexNotFoundException missing = assertThrows(
                VastCortexNotFoundException.class,
                () -> service.search("missing_kb", "hello", Map.of(), 3));
        VastCortexNotFoundException disabled = assertThrows(
                VastCortexNotFoundException.class,
                () -> service.search(DISABLED_KEY, "hello", Map.of(), 3));
        VastCortexNotFoundException rule = assertThrows(
                VastCortexNotFoundException.class,
                () -> service.search("rule", "hello", Map.of(), 3));
        VastCortexNotFoundException manual = assertThrows(
                VastCortexNotFoundException.class,
                () -> service.search("manual", "hello", Map.of(), 3));
        assertEquals(CORPUS_NOT_FOUND, missing.getMessage());
        assertEquals(CORPUS_NOT_FOUND, disabled.getMessage());
        assertEquals(CORPUS_NOT_FOUND, rule.getMessage());
        assertEquals(CORPUS_NOT_FOUND, manual.getMessage());
        verify(knowledgeRetrieve, never()).searchHits(any(KnowledgeQuery.class));
    }

    @Test
    void searchRejectsIllegalCorpusKey() {
        assertThrows(VastCortexBadRequestException.class,
                () -> service.search(" ", "hello", Map.of(), 3));
        assertThrows(VastCortexBadRequestException.class,
                () -> service.search("Demo-KB", "hello", Map.of(), 3));
    }

    @Test
    void searchRejectsBlankQuery() {
        VastCortexBadRequestException ex = assertThrows(
                VastCortexBadRequestException.class,
                () -> service.search(DEMO_KEY, "  ", Map.of(), 3));
        assertEquals("query is required", ex.getMessage());
        verify(knowledgeRetrieve, never()).searchHits(any(KnowledgeQuery.class));
    }

    @Test
    void searchRejectsUnknownFilterKey() {
        VastCortexBadRequestException ex = assertThrows(
                VastCortexBadRequestException.class,
                () -> service.search(DEMO_KEY, "hello", Map.of("other_key", "x"), 3));
        assertTrue(ex.getMessage().contains("other_key"));
        verify(knowledgeRetrieve, never()).searchHits(any(KnowledgeQuery.class));
    }

    @Test
    void searchRejectsNullFilterValue() {
        Map<String, String> filters = new HashMap<>();
        filters.put("source_db", null);
        VastCortexBadRequestException ex = assertThrows(
                VastCortexBadRequestException.class,
                () -> service.search(DEMO_KEY, "hello", filters, 3));
        assertTrue(ex.getMessage().contains("source_db"));
        verify(knowledgeRetrieve, never()).searchHits(any(KnowledgeQuery.class));
    }

    @Test
    void searchTreatsNullFiltersAsEmpty() {
        service.search(DEMO_KEY, "hello", null, 3);
        ArgumentCaptor<KnowledgeQuery> captor = ArgumentCaptor.forClass(KnowledgeQuery.class);
        verify(knowledgeRetrieve).searchHits(captor.capture());
        assertTrue(captor.getValue().filters().isEmpty());
    }

    @Test
    void searchIgnoresBlankFilterValue() {
        service.search(DEMO_KEY, "hello", Map.of("source_db", "  "), 3);
        ArgumentCaptor<KnowledgeQuery> captor = ArgumentCaptor.forClass(KnowledgeQuery.class);
        verify(knowledgeRetrieve).searchHits(captor.capture());
        assertEquals("  ", captor.getValue().filters().get("source_db"));
    }

    @Test
    void searchRejectsNegativeTopK() {
        assertThrows(VastCortexBadRequestException.class,
                () -> service.search(DEMO_KEY, "hello", Map.of(), -1));
        verify(knowledgeRetrieve, never()).searchHits(any(KnowledgeQuery.class));
    }

    @Test
    void searchRejectsTopKAboveMax() {
        assertThrows(VastCortexBadRequestException.class,
                () -> service.search(DEMO_KEY, "hello", Map.of(), 51));
        verify(knowledgeRetrieve, never()).searchHits(any(KnowledgeQuery.class));
    }

    @Test
    void searchTopKZeroUsesCorpusDefault() {
        service.search(DEMO_KEY, "hello", Map.of(), 0);
        ArgumentCaptor<KnowledgeQuery> captor = ArgumentCaptor.forClass(KnowledgeQuery.class);
        verify(knowledgeRetrieve).searchHits(captor.capture());
        assertEquals(8, captor.getValue().topK());
    }

    @Test
    void searchTopKZeroUsesGlobalDefaultWhenCorpusTopKIsZero() {
        when(corpusRegistry.find(CorpusKey.of(DEMO_KEY)))
                .thenReturn(Optional.of(managed(DEMO_KEY, true, 0, List.of("source_db"))));
        service.search(DEMO_KEY, "hello", Map.of(), 0);
        ArgumentCaptor<KnowledgeQuery> captor = ArgumentCaptor.forClass(KnowledgeQuery.class);
        verify(knowledgeRetrieve).searchHits(captor.capture());
        assertEquals(CorpusFileStoreConstants.DEFAULT_TOP_K, captor.getValue().topK());
    }

    @Test
    void searchTopKZeroClampsCorpusDefaultAboveMax() {
        when(corpusRegistry.find(CorpusKey.of(DEMO_KEY)))
                .thenReturn(Optional.of(managed(DEMO_KEY, true, 80, List.of("source_db"))));
        service.search(DEMO_KEY, "hello", Map.of(), 0);
        ArgumentCaptor<KnowledgeQuery> captor = ArgumentCaptor.forClass(KnowledgeQuery.class);
        verify(knowledgeRetrieve).searchHits(captor.capture());
        assertEquals(PublicRagSearchConstants.PUBLIC_RAG_SEARCH_TOP_K_MAX, captor.getValue().topK());
    }

    private static CorpusDefinition managed(
            String key, boolean enabled, int topK, List<String> filterKeys) {
        return new CorpusDefinition(
                CorpusKey.of(key),
                key,
                "desc",
                CorpusOrigin.MANAGED,
                key,
                filterKeys,
                ChunkPolicy.of(ChunkPolicyType.GENERIC_TOKEN),
                topK,
                1,
                enabled,
                false);
    }

    private static CorpusDefinition bundled(CorpusKey key, ChunkPolicyType type) {
        return new CorpusDefinition(
                key,
                key.value(),
                "",
                CorpusOrigin.BUNDLED,
                key.value(),
                List.of(),
                ChunkPolicy.of(type),
                0,
                1,
                true,
                false);
    }
}
