package cn.com.vastbase.vastcortex.rag.corpus.registry;

import cn.com.vastbase.vastcortex.llm.event.SystemEmbeddingAssignmentChangedEvent;
import cn.com.vastbase.vastcortex.rag.vector.ingest.ManagedCorpusIndexer;
import org.junit.jupiter.api.Test;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SystemEmbeddingChangeMarksCorpusStaleListenerTest {

    @Test
    void marksAllCorporaIndexStaleAndRefreshesManagedAttach() {
        CorpusRegistry registry = mock(CorpusRegistry.class);
        ManagedCorpusIndexer managedIndexer = mock(ManagedCorpusIndexer.class);
        when(registry.markAllIndexStale()).thenReturn(2);
        SystemEmbeddingChangeMarksCorpusStaleListener listener =
                new SystemEmbeddingChangeMarksCorpusStaleListener(registry, managedIndexer);

        listener.onSystemEmbeddingChanged(new SystemEmbeddingAssignmentChangedEvent("old", "new"));

        verify(registry).markAllIndexStale();
        verify(managedIndexer).onSystemEmbeddingChanged();
    }
}
