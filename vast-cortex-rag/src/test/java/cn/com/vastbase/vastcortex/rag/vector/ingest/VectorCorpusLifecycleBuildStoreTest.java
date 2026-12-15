package cn.com.vastbase.vastcortex.rag.vector.ingest;

import cn.com.vastbase.vastcortex.llm.gateway.embedding.EmbeddingGateway;
import cn.com.vastbase.vastcortex.rag.config.RagProperties;
import cn.com.vastbase.vastcortex.rag.config.RagProperties.VectorBackend;
import cn.com.vastbase.vastcortex.rag.corpus.ingest.CorpusIngestPipeline;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicy;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicyType;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDefinition;
import cn.com.vastbase.vastcortex.rag.corpus.bundled.BundledCorpusKeys;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusOrigin;
import cn.com.vastbase.vastcortex.rag.corpus.registry.CorpusRegistry;
import cn.com.vastbase.vastcortex.rag.vector.service.VectorIndexMetaService;
import cn.com.vastbase.vastcortex.rag.vector.support.VectorIndexStateHolder;
import cn.com.vastbase.vastcortex.rag.vector.support.VectorStoreJdbcHelper;
import cn.com.vastbase.vastcortex.rag.vector.search.VectorStoreSearcher;
import cn.com.vastbase.vastcortex.rag.vector.store.VectorStoreFactory;
import org.junit.jupiter.api.Test;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class VectorCorpusLifecycleBuildStoreTest {

    @Test
    void wrapForIngestReturnsRetryWrapper() {
        RagProperties props = new RagProperties();
        props.getVector().setBackend(VectorBackend.VASTBASE);
        VectorCorpusLifecycle lifecycle = newLifecycle(props);
        EmbeddingModel raw = mock(EmbeddingModel.class);
        assertInstanceOf(IngestRetryEmbeddingModel.class, lifecycle.wrapForIngest(raw));
    }

    private static VectorCorpusLifecycle newLifecycle(RagProperties props) {
        DataSource dataSource = mock(DataSource.class);
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        doNothing().when(jdbc).execute(anyString());
        VectorStoreJdbcHelper jdbcHelper = mock(VectorStoreJdbcHelper.class);
        when(jdbcHelper.dataSource()).thenReturn(dataSource);
        when(jdbcHelper.jdbcTemplate()).thenReturn(jdbc);
        VectorStoreFactory vectorStoreFactory = new VectorStoreFactory(props, jdbcHelper);
        VectorCorpusLifecycleDeps deps = new VectorCorpusLifecycleDeps(
                mock(EmbeddingGateway.class),
                mock(VectorIndexMetaService.class),
                new VectorStoreSearcher(),
                new VectorIndexStateHolder(),
                props,
                jdbcHelper,
                vectorStoreFactory,
                null,
                mock(CorpusIngestPipeline.class),
                mockRegistry(),
                k -> { },
                new VectorIngestSupport(props));
        return new VectorCorpusLifecycle(BundledCorpusKeys.RULE, BundledCorpusKeys.RULE_DIRECTORY, deps);
    }

    private static CorpusRegistry mockRegistry() {
        CorpusRegistry registry = mock(CorpusRegistry.class);
        CorpusDefinition definition = new CorpusDefinition(
                BundledCorpusKeys.RULE,
                "rule",
                "",
                CorpusOrigin.BUNDLED,
                BundledCorpusKeys.RULE_DIRECTORY,
                List.of(),
                ChunkPolicy.of(ChunkPolicyType.RULE_HEADING),
                0,
                0,
                true,
                false);
        when(registry.find(BundledCorpusKeys.RULE)).thenReturn(Optional.of(definition));
        return registry;
    }
}
