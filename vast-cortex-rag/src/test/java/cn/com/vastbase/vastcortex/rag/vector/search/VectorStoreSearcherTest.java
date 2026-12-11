package cn.com.vastbase.vastcortex.rag.vector.search;

import cn.com.vastbase.vastcortex.common.exception.VastCortexRagException;
import cn.com.vastbase.vastcortex.rag.corpus.bundled.BundledCorpusKeys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class VectorStoreSearcherTest {

    private VectorStoreSearcher searcher;
    private VectorStore ruleStore;
    private VectorStore manualStore;

    @BeforeEach
    void setUp() {
        searcher = new VectorStoreSearcher();
        ruleStore = mock(VectorStore.class);
        manualStore = mock(VectorStore.class);
        searcher.setVectorStore(BundledCorpusKeys.RULE, ruleStore);
        searcher.setVectorStore(BundledCorpusKeys.MANUAL, manualStore);
    }

    @Test
    void scoreThresholdZeroUsesAcceptAll() {
        when(ruleStore.similaritySearch(any(SearchRequest.class)))
                .thenReturn(List.of(Document.builder().text("a").build()));
        searcher.search(BundledCorpusKeys.RULE, "q", 5, null, 0.0);

        ArgumentCaptor<SearchRequest> captor = ArgumentCaptor.forClass(SearchRequest.class);
        verify(ruleStore).similaritySearch(captor.capture());
        assertEquals(0.0, captor.getValue().getSimilarityThreshold());
    }

    @Test
    void scoreThresholdPassedToSearchRequest() {
        when(ruleStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of());
        searcher.search(BundledCorpusKeys.RULE, "q", 5, null, 0.5);

        ArgumentCaptor<SearchRequest> captor = ArgumentCaptor.forClass(SearchRequest.class);
        verify(ruleStore).similaritySearch(captor.capture());
        assertEquals(0.5, captor.getValue().getSimilarityThreshold());
    }

    @Test
    void routesToCorpusSpecificStore() {
        when(ruleStore.similaritySearch(any(SearchRequest.class)))
                .thenReturn(List.of(Document.builder().text("rule-doc").build()));

        assertTrue(searcher.search(BundledCorpusKeys.RULE, "q", 5, null, 0.0).stream()
                .anyMatch(d -> "rule-doc".equals(d.getText())));
        // 取自独立槽位：搜 RULE 只碰 ruleStore，不碰 manualStore
        verify(ruleStore).similaritySearch(any(SearchRequest.class));
        verify(manualStore, never()).similaritySearch(any(SearchRequest.class));
    }

    @Test
    void nullStoreSlotReturnsEmpty() {
        searcher.setVectorStore(BundledCorpusKeys.MANUAL, null);
        assertTrue(searcher.search(BundledCorpusKeys.MANUAL, "q", 5, null, 0.0).isEmpty());
    }

    @Test
    void nullCorpusKeyThrows() {
        assertThrows(VastCortexRagException.class,
                () -> searcher.setVectorStore(null, ruleStore));
    }

    @Test
    void removeCorpusDropsSlot() {
        searcher.removeCorpus(BundledCorpusKeys.RULE);
        assertTrue(searcher.search(BundledCorpusKeys.RULE, "q", 5, null, 0.0).isEmpty());
        verify(ruleStore, never()).similaritySearch(any(SearchRequest.class));
    }
}
