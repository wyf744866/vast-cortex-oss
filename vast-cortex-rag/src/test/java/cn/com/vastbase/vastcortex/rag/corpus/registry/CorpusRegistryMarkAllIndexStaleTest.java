package cn.com.vastbase.vastcortex.rag.corpus.registry;

import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicy;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicyType;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDefinition;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusOrigin;
import cn.com.vastbase.vastcortex.rag.corpus.service.CorpusDefinitionService;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class CorpusRegistryMarkAllIndexStaleTest {

    @Test
    void markAllIndexStaleUpdatesOnlyFreshRows() {
        CorpusDefinitionService repository = mock(CorpusDefinitionService.class);
        ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
        CorpusRegistry registry = new CorpusRegistry(repository, publisher);
        CorpusDefinition fresh = definition("fresh", false);
        CorpusDefinition stale = definition("stale", true);
        registry.upsert(fresh);
        registry.upsert(stale);

        int marked = registry.markAllIndexStale();

        assertEquals(1, marked);
        assertTrue(registry.find(CorpusKey.of("fresh")).orElseThrow().indexStale());
        assertTrue(registry.find(CorpusKey.of("stale")).orElseThrow().indexStale());
        // initial 2 upserts + 1 stale mark
        verify(repository, times(3)).upsert(org.mockito.ArgumentMatchers.any());
    }

    private static CorpusDefinition definition(String key, boolean indexStale) {
        return new CorpusDefinition(
                CorpusKey.of(key),
                key,
                null,
                CorpusOrigin.BUNDLED,
                key,
                List.of(),
                ChunkPolicy.of(ChunkPolicyType.GENERIC_TOKEN),
                0,
                0,
                true,
                indexStale);
    }
}
