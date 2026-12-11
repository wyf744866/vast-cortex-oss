package cn.com.vastbase.vastcortex.rag.corpus.registry;

import cn.com.vastbase.vastcortex.llm.event.SystemEmbeddingAssignmentChangedEvent;
import org.junit.jupiter.api.Test;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SystemEmbeddingChangeMarksCorpusStaleListenerTest {

    @Test
    void marksAllCorporaIndexStale() {
        CorpusRegistry registry = mock(CorpusRegistry.class);
        when(registry.markAllIndexStale()).thenReturn(2);
        SystemEmbeddingChangeMarksCorpusStaleListener listener =
                new SystemEmbeddingChangeMarksCorpusStaleListener(registry);

        listener.onSystemEmbeddingChanged(new SystemEmbeddingAssignmentChangedEvent("old", "new"));

        verify(registry).markAllIndexStale();
    }
}
