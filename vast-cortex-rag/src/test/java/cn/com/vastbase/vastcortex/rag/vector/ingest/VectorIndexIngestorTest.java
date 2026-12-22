package cn.com.vastbase.vastcortex.rag.vector.ingest;

import cn.com.vastbase.vastcortex.common.exception.VastCortexConflictException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexLLMUnavailableException;
import cn.com.vastbase.vastcortex.llm.gateway.embedding.EmbeddingGateway;
import cn.com.vastbase.vastcortex.llm.model.EmbeddingRuntime;
import cn.com.vastbase.vastcortex.rag.config.RagProperties;
import cn.com.vastbase.vastcortex.rag.corpus.ingest.CorpusIngestPipeline;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicy;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicyType;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDefinition;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import cn.com.vastbase.vastcortex.rag.corpus.bundled.BundledCorpusKeys;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusOrigin;
import cn.com.vastbase.vastcortex.rag.corpus.registry.CorpusRegistry;
import cn.com.vastbase.vastcortex.rag.corpus.bundled.rule.RuleExactIndex;
import cn.com.vastbase.vastcortex.rag.vector.service.VectorIndexMetaService;
import cn.com.vastbase.vastcortex.rag.vector.support.VectorIndexStateHolder;
import cn.com.vastbase.vastcortex.rag.vector.support.VectorStoreJdbcHelper;
import cn.com.vastbase.vastcortex.rag.vector.search.VectorStoreSearcher;
import cn.com.vastbase.vastcortex.rag.vector.store.VectorStoreFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

import javax.sql.DataSource;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * {@link VectorIndexIngestor} 协调器单测：registry 同步与已注册语料集合。
 */
class VectorIndexIngestorTest {

    private CorpusRegistry corpusRegistry;

    @BeforeEach
    void setUp() {
        corpusRegistry = mock(CorpusRegistry.class);
        when(corpusRegistry.listEnabled()).thenReturn(List.of(
                bundled(BundledCorpusKeys.RULE, "convert-rule", ChunkPolicyType.RULE_HEADING),
                bundled(BundledCorpusKeys.MANUAL, "manual", ChunkPolicyType.MANUAL_PDF_STRUCTURE)));
    }

    @Test
    void allBundledCorporaRegisteredAfterSync() {
        VectorIndexIngestor ingestor = newIngestor();
        ingestor.syncLifecyclesFromRegistry();
        assertEquals(Set.of(
                BundledCorpusKeys.RULE,
                BundledCorpusKeys.MANUAL), ingestor.registeredCorpora());
    }

    @Test
    void emptyRegistryRegistersNothing() {
        when(corpusRegistry.listEnabled()).thenReturn(List.of());
        VectorIndexIngestor ingestor = newIngestor();
        ingestor.syncLifecyclesFromRegistry();
        assertTrue(ingestor.registeredCorpora().isEmpty());
    }

    @Test
    void removeCorpusLifecycleDropsRegistration() {
        CorpusKey demo = CorpusKey.of("demo_kb");
        when(corpusRegistry.listEnabled()).thenReturn(List.of(
                bundled(demo, "demo_kb", ChunkPolicyType.GENERIC_TOKEN)));
        VectorIndexIngestor ingestor = newIngestor();
        ingestor.syncLifecyclesFromRegistry();
        assertEquals(Set.of(demo), ingestor.registeredCorpora());

        ingestor.removeCorpusLifecycle(demo);
        assertTrue(ingestor.registeredCorpora().isEmpty());
    }

    @Test
    void requestRebuildWithoutEmbeddingThrowsUnavailable() {
        when(corpusRegistry.find(BundledCorpusKeys.MANUAL)).thenReturn(Optional.of(
                bundled(BundledCorpusKeys.MANUAL, "manual", ChunkPolicyType.MANUAL_PDF_STRUCTURE)));
        VectorIndexIngestor ingestor = newIngestor(Optional.empty());
        ingestor.syncLifecyclesFromRegistry();
        assertThrows(VastCortexLLMUnavailableException.class,
                () -> ingestor.requestRebuild(BundledCorpusKeys.MANUAL, false));
    }

    @Test
    void managedRebuildThrowsConflict() {
        CorpusKey demo = CorpusKey.of("demo_kb");
        CorpusDefinition managed = new CorpusDefinition(
                demo,
                "demo",
                "",
                CorpusOrigin.MANAGED,
                "demo_kb",
                List.of(),
                ChunkPolicy.of(ChunkPolicyType.GENERIC_TOKEN),
                0,
                0,
                true,
                false);
        when(corpusRegistry.find(demo)).thenReturn(Optional.of(managed));
        VectorIndexIngestor ingestor = newIngestor();
        assertThrows(VastCortexConflictException.class,
                () -> ingestor.requestRebuild(demo, false));
    }

    @Test
    void requestRebuildWhileBuildingThrowsConflict() throws Exception {
        when(corpusRegistry.find(BundledCorpusKeys.MANUAL)).thenReturn(Optional.of(
                bundled(BundledCorpusKeys.MANUAL, "manual", ChunkPolicyType.MANUAL_PDF_STRUCTURE)));
        // 卡住后台 ingest，确保第二次请求到达时首次重建仍处于 building，消除竞态
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CorpusIngestPipeline pipeline = mock(CorpusIngestPipeline.class);
        doAnswer(invocation -> {
            started.countDown();
            release.await(5, TimeUnit.SECONDS);
            return List.of();
        }).when(pipeline).ingest(any(), any());
        VectorIndexIngestor ingestor = newIngestor(Optional.of(mock(EmbeddingRuntime.class)), pipeline);
        try {
            ingestor.syncLifecyclesFromRegistry();
            ingestor.requestRebuild(BundledCorpusKeys.MANUAL, false);
            assertTrue(started.await(5, TimeUnit.SECONDS), "background rebuild should be running");
            assertThrows(VastCortexConflictException.class,
                    () -> ingestor.requestRebuild(BundledCorpusKeys.MANUAL, false));
        } finally {
            release.countDown();
            ingestor.removeCorpusLifecycle(BundledCorpusKeys.MANUAL);
        }
    }

    private VectorIndexIngestor newIngestor() {
        return newIngestor(Optional.empty());
    }

    private VectorIndexIngestor newIngestor(Optional<EmbeddingRuntime> embeddingRuntime) {
        return newIngestor(embeddingRuntime, mock(CorpusIngestPipeline.class));
    }

    private VectorIndexIngestor newIngestor(
            Optional<EmbeddingRuntime> embeddingRuntime, CorpusIngestPipeline pipeline) {
        VectorStoreJdbcHelper jdbcHelper = mock(VectorStoreJdbcHelper.class);
        when(jdbcHelper.dataSource()).thenReturn(mock(DataSource.class));
        EmbeddingGateway embeddingGateway = mock(EmbeddingGateway.class);
        when(embeddingGateway.currentRuntime()).thenReturn(embeddingRuntime);
        RagProperties props = new RagProperties();
        return new VectorIndexIngestor(
                props,
                new RuleExactIndex(),
                corpusRegistry,
                pipeline,
                embeddingGateway,
                jdbcHelper,
                mock(VectorStoreFactory.class),
                new VectorStoreSearcher(),
                mock(VectorIndexMetaService.class),
                new VectorIndexStateHolder(),
                mock(ApplicationEventPublisher.class),
                new VectorIngestSupport(props),
                mock(ManagedCorpusIndexer.class));
    }

    private static CorpusDefinition bundled(CorpusKey key, String directory, ChunkPolicyType type) {
        return new CorpusDefinition(
                key,
                key.value(),
                "",
                CorpusOrigin.BUNDLED,
                directory,
                List.of(),
                ChunkPolicy.of(type),
                0,
                0,
                true,
                false);
    }
}
