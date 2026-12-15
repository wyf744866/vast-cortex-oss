package cn.com.vastbase.vastcortex.rag.vector.ingest;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.llm.gateway.embedding.EmbeddingGateway;
import cn.com.vastbase.vastcortex.llm.model.EmbeddingRuntime;
import cn.com.vastbase.vastcortex.rag.config.RagProperties;
import cn.com.vastbase.vastcortex.rag.corpus.ingest.CorpusIngestPipeline;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicy;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicyType;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDefinition;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusOrigin;
import cn.com.vastbase.vastcortex.rag.corpus.registry.CorpusRegistry;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import cn.com.vastbase.vastcortex.rag.corpus.bundled.BundledCorpusKeys;
import cn.com.vastbase.vastcortex.rag.eval.ManualCorpusReadyEvent;
import cn.com.vastbase.vastcortex.rag.vector.service.VectorIndexMetaService;
import cn.com.vastbase.vastcortex.rag.vector.model.VectorIndexSnapshot;
import cn.com.vastbase.vastcortex.rag.vector.support.VectorIndexStateHolder;
import cn.com.vastbase.vastcortex.rag.vector.support.VectorStoreJdbcHelper;
import cn.com.vastbase.vastcortex.rag.vector.model.VectorIndexStatus;
import cn.com.vastbase.vastcortex.rag.vector.search.VectorStoreSearcher;
import cn.com.vastbase.vastcortex.rag.vector.store.VectorStoreFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.context.ApplicationEventPublisher;

import javax.sql.DataSource;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link VectorCorpusLifecycle} 单测：聚焦构造期表/索引名（经 {@link CorpusKey}）与 per-corpus 状态隔离。
 * 完整重建/换维蓝绿需真 PG（见 tasks 11.3 冒烟），不在单测覆盖。
 */
class VectorCorpusLifecycleTest {

    @Test
    void corpusIdAndSnapshotArePerCorpusIsolated() {
        VectorIndexStateHolder holder = new VectorIndexStateHolder();
        RagProperties props = new RagProperties();
        props.getIngest().setWarmUpOnStartup(false);

        VectorCorpusLifecycle rule = newLifecycle(BundledCorpusKeys.RULE, holder, props);
        VectorCorpusLifecycle manual = newLifecycle(BundledCorpusKeys.MANUAL, holder, props);

        assertEquals(BundledCorpusKeys.RULE, rule.corpusKey());
        assertEquals(BundledCorpusKeys.MANUAL, manual.corpusKey());

        // 初始均为 EMPTY
        assertEquals(VectorIndexStatus.EMPTY, rule.snapshot().status());
        assertEquals(VectorIndexStatus.EMPTY, manual.snapshot().status());

        // 只更新 RULE 槽，MANUAL 不受影响
        long now = System.currentTimeMillis();
        holder.update(BundledCorpusKeys.RULE, new VectorIndexSnapshot(
                VectorIndexStatus.READY, "h", "m", 8, "ready", now));
        assertEquals(VectorIndexStatus.READY, rule.snapshot().status());
        assertEquals(VectorIndexStatus.EMPTY, manual.snapshot().status());
    }

    @Test
    void tableNamesDerivedPerCorpusViaCorpusId() {
        // 经 CorpusKey 派生：两语料表/索引互不冲突，且非 spring_ai_vector_index
        assertEquals("rag_vector_store_rule_index",
                CorpusKey.vectorIndexName(BundledCorpusKeys.RULE.vectorTableName()));
        assertEquals("rag_vector_store_manual_index",
                CorpusKey.vectorIndexName(BundledCorpusKeys.MANUAL.vectorTableName()));
        assertEquals("vast_cortex", VectorStoreFactory.VECTOR_SCHEMA);
    }

    @Test
    void promoteSchemeACallsHelperInOrder() {
        VectorStoreJdbcHelper jdbcHelper = mock(VectorStoreJdbcHelper.class);
        VectorCorpusLifecycle lifecycle = newLifecycle(
                BundledCorpusKeys.RULE, new VectorIndexStateHolder(), new RagProperties(), jdbcHelper);

        lifecycle.executePromoteSchemeADdl();

        String schema = VectorStoreFactory.VECTOR_SCHEMA;
        String live = BundledCorpusKeys.RULE.vectorTableName();
        String next = BundledCorpusKeys.RULE.nextTableName();
        String bak = BundledCorpusKeys.RULE.bakTableName();
        InOrder order = inOrder(jdbcHelper);
        order.verify(jdbcHelper).dropTableIfExistsOrThrow(schema + "." + bak);
        order.verify(jdbcHelper).renameTable(schema, live, bak);
        order.verify(jdbcHelper).renameTable(schema, next, live);
        order.verify(jdbcHelper).dropTable(schema + "." + bak);
        order.verify(jdbcHelper).renameIndex(schema,
                CorpusKey.vectorIndexName(next),
                CorpusKey.vectorIndexName(live));
    }

    @Test
    void emptyCorpusAbortKeepsExistingVectorsAndMarksEmpty() {
        VectorStoreJdbcHelper jdbcHelper = mock(VectorStoreJdbcHelper.class);
        VectorIndexStateHolder holder = new VectorIndexStateHolder();
        VectorCorpusLifecycle lifecycle = newLifecycle(
                BundledCorpusKeys.RULE, holder, new RagProperties(), jdbcHelper);

        lifecycle.abortEmptyCorpus("hash-1", embedRuntime("embed-model", "Embedding Demo", 8), false);

        // 关键不变量：空代际不得触发清旧，否则 DELETE ... IS DISTINCT FROM 会删空整表
        verify(jdbcHelper, never()).deleteOtherGenerations(anyString(), anyString());
        verify(jdbcHelper, never()).dropTable(anyString());
        verify(jdbcHelper, never()).renameTable(anyString(), anyString(), anyString());

        VectorIndexSnapshot snapshot = lifecycle.snapshot();
        assertEquals(VectorIndexStatus.EMPTY, snapshot.status());
        assertEquals("hash-1", snapshot.corpusHash());
        assertEquals("embed-model", snapshot.embedModelId());
        assertEquals("Embedding Demo", snapshot.embedModelName());
    }

    @Test
    void emptyCorpusAbortDropsNextTableWhenDimensionChanged() {
        VectorStoreJdbcHelper jdbcHelper = mock(VectorStoreJdbcHelper.class);
        String schema = VectorStoreFactory.VECTOR_SCHEMA;
        String live = BundledCorpusKeys.RULE.vectorTableName();
        String next = BundledCorpusKeys.RULE.nextTableName();
        when(jdbcHelper.tableExists(schema, live)).thenReturn(true);

        VectorCorpusLifecycle lifecycle = newLifecycle(
                BundledCorpusKeys.RULE, new VectorIndexStateHolder(), new RagProperties(), jdbcHelper);

        lifecycle.abortEmptyCorpus("hash-1", embedRuntime("embed-model", "Embedding Demo", 8), true);

        // 换维路径只丢弃空的旁路表；live 既不被提升覆盖也不被 DROP
        verify(jdbcHelper).dropTableIfExists(schema + "." + next);
        verify(jdbcHelper, never()).dropTableIfExists(schema + "." + live);
        verify(jdbcHelper, never()).renameTable(anyString(), anyString(), anyString());
        assertEquals(VectorIndexStatus.EMPTY, lifecycle.snapshot().status());
    }

    @Test
    void failCorpusHashMarksFailedWithoutTouchingVectors() {
        VectorStoreJdbcHelper jdbcHelper = mock(VectorStoreJdbcHelper.class);
        VectorIndexMetaService metaRepository = mock(VectorIndexMetaService.class);
        VectorIndexStateHolder holder = new VectorIndexStateHolder();
        VectorCorpusLifecycle lifecycle = newLifecycle(
                BundledCorpusKeys.RULE, holder, new RagProperties(), jdbcHelper, metaRepository,
                mock(ApplicationEventPublisher.class));

        lifecycle.failCorpusHash(new IllegalStateException("failed to hash corpus"), null);

        assertEquals(VectorIndexStatus.FAILED, lifecycle.snapshot().status());
        verify(jdbcHelper, never()).deleteOtherGenerations(anyString(), anyString());
        verify(jdbcHelper, never()).dropTable(anyString());
        verify(metaRepository).persist(
                eq(BundledCorpusKeys.RULE),
                eq(VectorIndexStatus.FAILED),
                eq(""),
                eq(""),
                isNull(),
                anyString());
    }

    @Test
    void publishManualReadyOnlyForManualCorpus() {
        ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
        VectorCorpusLifecycle rule = newLifecycle(
                BundledCorpusKeys.RULE, new VectorIndexStateHolder(), new RagProperties(),
                mock(VectorStoreJdbcHelper.class), publisher);
        VectorCorpusLifecycle manual = newLifecycle(
                BundledCorpusKeys.MANUAL, new VectorIndexStateHolder(), new RagProperties(),
                mock(VectorStoreJdbcHelper.class), publisher);

        rule.publishManualReady(ManualCorpusReadyEvent.TRIGGER_REBUILD);
        verify(publisher, never()).publishEvent(any());

        manual.publishManualReady(ManualCorpusReadyEvent.TRIGGER_STARTUP_REUSE);
        ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
        verify(publisher).publishEvent(captor.capture());
        ManualCorpusReadyEvent event = (ManualCorpusReadyEvent) captor.getValue();
        assertEquals(BundledCorpusKeys.MANUAL, event.corpusKey());
        assertEquals(ManualCorpusReadyEvent.TRIGGER_STARTUP_REUSE, event.trigger());
    }

    @Test
    void validateRebuildRequestWhenUpToDateThrowsBadRequest(@TempDir Path tempDir) throws Exception {
        Path manualDir = tempDir.resolve(BundledCorpusKeys.MANUAL_DIRECTORY);
        Files.createDirectories(manualDir);
        Files.writeString(manualDir.resolve("doc.md"), "manual content");
        String hash = VectorCorpusLifecycle.corpusHash(tempDir, BundledCorpusKeys.MANUAL_DIRECTORY);

        RagProperties props = new RagProperties();
        props.setKnowledgePath(tempDir.toString());
        VectorIndexStateHolder holder = new VectorIndexStateHolder();
        holder.ensureRegistered(BundledCorpusKeys.MANUAL);
        holder.update(BundledCorpusKeys.MANUAL, new VectorIndexSnapshot(
                VectorIndexStatus.READY,
                hash,
                "emb-model",
                8,
                "ready: 1 chunks",
                System.currentTimeMillis()));

        EmbeddingRuntime emb = mock(EmbeddingRuntime.class);
        when(emb.modelId()).thenReturn("emb-model");
        when(emb.dimensions()).thenReturn(8);
        EmbeddingGateway embeddingGateway = mock(EmbeddingGateway.class);
        when(embeddingGateway.currentRuntime()).thenReturn(Optional.of(emb));

        VectorCorpusLifecycle lifecycle = newLifecycle(
                BundledCorpusKeys.MANUAL, holder, props, embeddingGateway);
        VastCortexBadRequestException ex = assertThrows(
                VastCortexBadRequestException.class,
                () -> lifecycle.validateRebuildRequest(false));
        assertTrue(ex.getMessage().contains("already up to date"));
        lifecycle.validateRebuildRequest(true);
    }

    @Test
    void startHashDriftReopensPersistedVectorsAndMarksStale(@TempDir Path tempDir) throws Exception {
        Path ruleDir = tempDir.resolve(BundledCorpusKeys.RULE_DIRECTORY);
        Files.createDirectories(ruleDir);
        Files.writeString(ruleDir.resolve("rule.md"), "v1");
        String oldHash = VectorCorpusLifecycle.corpusHash(tempDir, BundledCorpusKeys.RULE_DIRECTORY);
        Files.writeString(ruleDir.resolve("rule.md"), "v2");

        RagProperties props = new RagProperties();
        props.setKnowledgePath(tempDir.toString());
        props.getIngest().setWarmUpOnStartup(false);

        VectorIndexSnapshot persisted = new VectorIndexSnapshot(
                VectorIndexStatus.READY, oldHash, "emb-model", 8, "ready: 1 chunks", System.currentTimeMillis());
        VectorIndexMetaService metaRepository = mock(VectorIndexMetaService.class);
        when(metaRepository.load(BundledCorpusKeys.RULE)).thenReturn(persisted);

        EmbeddingRuntime emb = embedRuntime("emb-model", "Embedding Demo", 8);
        when(emb.embeddingModel()).thenReturn(mock(EmbeddingModel.class));
        EmbeddingGateway embeddingGateway = mock(EmbeddingGateway.class);
        when(embeddingGateway.currentRuntime()).thenReturn(Optional.of(emb));

        VectorStoreJdbcHelper jdbcHelper = mock(VectorStoreJdbcHelper.class);
        when(jdbcHelper.dataSource()).thenReturn(mock(DataSource.class));
        String schema = VectorStoreFactory.VECTOR_SCHEMA;
        String liveTable = BundledCorpusKeys.RULE.vectorTableName();
        when(jdbcHelper.tableExists(schema, liveTable)).thenReturn(true);
        when(jdbcHelper.readEmbeddingColumnDimensions(schema, liveTable)).thenReturn(8);

        VectorStoreFactory vectorStoreFactory = mock(VectorStoreFactory.class);
        when(vectorStoreFactory.resolveEmbeddingDimensions(emb, BundledCorpusKeys.RULE.metaKey())).thenReturn(8);
        when(vectorStoreFactory.createStore(any(EmbeddingModel.class), eq(liveTable), eq(8)))
                .thenReturn(mock(VectorStore.class));

        CorpusRegistry registry = mock(CorpusRegistry.class);
        CorpusDefinition definition = bundledDefinition(BundledCorpusKeys.RULE, false);
        when(registry.find(BundledCorpusKeys.RULE)).thenReturn(Optional.of(definition));

        VectorIndexStateHolder holder = new VectorIndexStateHolder();
        VectorCorpusLifecycle lifecycle = newLifecycle(
                BundledCorpusKeys.RULE, holder, props, jdbcHelper, metaRepository, embeddingGateway,
                vectorStoreFactory, registry);

        lifecycle.start();

        assertEquals(VectorIndexStatus.READY, lifecycle.snapshot().status());
        assertEquals(oldHash, lifecycle.snapshot().corpusHash());
        verify(registry).upsert(definition.withIndexStale(true));
    }

    @Test
    void startIndexStaleReopensWithoutDegraded(@TempDir Path tempDir) throws Exception {
        Path ruleDir = tempDir.resolve(BundledCorpusKeys.RULE_DIRECTORY);
        Files.createDirectories(ruleDir);
        Files.writeString(ruleDir.resolve("rule.md"), "stable");
        String hash = VectorCorpusLifecycle.corpusHash(tempDir, BundledCorpusKeys.RULE_DIRECTORY);

        RagProperties props = new RagProperties();
        props.setKnowledgePath(tempDir.toString());
        props.getIngest().setWarmUpOnStartup(false);

        VectorIndexSnapshot persisted = new VectorIndexSnapshot(
                VectorIndexStatus.READY, hash, "emb-model", 8, "ready", System.currentTimeMillis());
        VectorIndexMetaService metaRepository = mock(VectorIndexMetaService.class);
        when(metaRepository.load(BundledCorpusKeys.RULE)).thenReturn(persisted);

        EmbeddingRuntime emb = embedRuntime("emb-model", "Embedding Demo", 8);
        when(emb.embeddingModel()).thenReturn(mock(EmbeddingModel.class));
        EmbeddingGateway embeddingGateway = mock(EmbeddingGateway.class);
        when(embeddingGateway.currentRuntime()).thenReturn(Optional.of(emb));

        VectorStoreJdbcHelper jdbcHelper = mock(VectorStoreJdbcHelper.class);
        when(jdbcHelper.dataSource()).thenReturn(mock(DataSource.class));
        String schema = VectorStoreFactory.VECTOR_SCHEMA;
        String liveTable = BundledCorpusKeys.RULE.vectorTableName();
        when(jdbcHelper.tableExists(schema, liveTable)).thenReturn(true);
        when(jdbcHelper.readEmbeddingColumnDimensions(schema, liveTable)).thenReturn(8);

        VectorStoreFactory vectorStoreFactory = mock(VectorStoreFactory.class);
        when(vectorStoreFactory.resolveEmbeddingDimensions(emb, BundledCorpusKeys.RULE.metaKey())).thenReturn(8);
        when(vectorStoreFactory.createStore(any(EmbeddingModel.class), eq(liveTable), eq(8)))
                .thenReturn(mock(VectorStore.class));

        CorpusRegistry registry = mock(CorpusRegistry.class);
        CorpusDefinition staleDefinition = bundledDefinition(BundledCorpusKeys.RULE, true);
        when(registry.find(BundledCorpusKeys.RULE)).thenReturn(Optional.of(staleDefinition));

        VectorIndexStateHolder holder = new VectorIndexStateHolder();
        VectorCorpusLifecycle lifecycle = newLifecycle(
                BundledCorpusKeys.RULE, holder, props, jdbcHelper, metaRepository, embeddingGateway,
                vectorStoreFactory, registry);

        lifecycle.start();

        assertEquals(VectorIndexStatus.READY, lifecycle.snapshot().status());
        verify(registry, never()).upsert(any());
    }

    @Test
    void startWithoutPersistedMetaMarksDegraded(@TempDir Path tempDir) throws Exception {
        Path ruleDir = tempDir.resolve(BundledCorpusKeys.RULE_DIRECTORY);
        Files.createDirectories(ruleDir);
        Files.writeString(ruleDir.resolve("rule.md"), "content");

        RagProperties props = new RagProperties();
        props.setKnowledgePath(tempDir.toString());
        props.getIngest().setWarmUpOnStartup(false);

        VectorIndexMetaService metaRepository = mock(VectorIndexMetaService.class);
        when(metaRepository.load(BundledCorpusKeys.RULE)).thenReturn(null);

        EmbeddingRuntime emb = embedRuntime("emb-model", "Embedding Demo", 8);
        EmbeddingGateway embeddingGateway = mock(EmbeddingGateway.class);
        when(embeddingGateway.currentRuntime()).thenReturn(Optional.of(emb));

        VectorStoreJdbcHelper jdbcHelper = mock(VectorStoreJdbcHelper.class);
        when(jdbcHelper.dataSource()).thenReturn(mock(DataSource.class));
        VectorIndexStateHolder holder = new VectorIndexStateHolder();
        VectorCorpusLifecycle lifecycle = newLifecycle(
                BundledCorpusKeys.RULE, holder, props, jdbcHelper, metaRepository,
                embeddingGateway, mock(VectorStoreFactory.class), mock(CorpusRegistry.class));

        lifecycle.start();

        assertEquals(VectorIndexStatus.DEGRADED, lifecycle.snapshot().status());
    }

    private static VectorCorpusLifecycle newLifecycle(CorpusKey key, VectorIndexStateHolder holder, RagProperties props) {
        return newLifecycle(key, BundledCorpusKeys.directoryName(key), holder, props);
    }

    private static VectorCorpusLifecycle newLifecycle(CorpusKey key,
                                                      VectorIndexStateHolder holder,
                                                      RagProperties props,
                                                      EmbeddingGateway embeddingGateway) {
        return newLifecycle(
                key,
                BundledCorpusKeys.directoryName(key),
                holder,
                props,
                mock(VectorStoreJdbcHelper.class),
                mock(VectorIndexMetaService.class),
                mock(ApplicationEventPublisher.class),
                embeddingGateway);
    }

    private static VectorCorpusLifecycle newLifecycle(CorpusKey key, String directoryName,
                                                      VectorIndexStateHolder holder, RagProperties props) {
        return newLifecycle(key, directoryName, holder, props, mock(VectorStoreJdbcHelper.class),
                mock(VectorIndexMetaService.class), mock(ApplicationEventPublisher.class));
    }

    private static VectorCorpusLifecycle newLifecycle(CorpusKey key,
                                                      VectorIndexStateHolder holder,
                                                      RagProperties props,
                                                      VectorStoreJdbcHelper jdbcHelper) {
        return newLifecycle(key, BundledCorpusKeys.directoryName(key), holder, props, jdbcHelper,
                mock(VectorIndexMetaService.class), mock(ApplicationEventPublisher.class));
    }

    private static VectorCorpusLifecycle newLifecycle(CorpusKey key,
                                                      VectorIndexStateHolder holder,
                                                      RagProperties props,
                                                      VectorStoreJdbcHelper jdbcHelper,
                                                      ApplicationEventPublisher eventPublisher) {
        return newLifecycle(key, BundledCorpusKeys.directoryName(key), holder, props, jdbcHelper,
                mock(VectorIndexMetaService.class), eventPublisher);
    }

    private static VectorCorpusLifecycle newLifecycle(CorpusKey key,
                                                      VectorIndexStateHolder holder,
                                                      RagProperties props,
                                                      VectorStoreJdbcHelper jdbcHelper,
                                                      VectorIndexMetaService metaRepository,
                                                      ApplicationEventPublisher eventPublisher) {
        return newLifecycle(key, BundledCorpusKeys.directoryName(key), holder, props, jdbcHelper,
                metaRepository, eventPublisher);
    }

    private static VectorCorpusLifecycle newLifecycle(CorpusKey key,
                                                      String directoryName,
                                                      VectorIndexStateHolder holder,
                                                      RagProperties props,
                                                      VectorStoreJdbcHelper jdbcHelper,
                                                      VectorIndexMetaService metaRepository,
                                                      ApplicationEventPublisher eventPublisher) {
        return newLifecycle(
                key, directoryName, holder, props, jdbcHelper, metaRepository, eventPublisher,
                mock(EmbeddingGateway.class));
    }

    private static VectorCorpusLifecycle newLifecycle(CorpusKey key,
                                                      String directoryName,
                                                      VectorIndexStateHolder holder,
                                                      RagProperties props,
                                                      VectorStoreJdbcHelper jdbcHelper,
                                                      VectorIndexMetaService metaRepository,
                                                      ApplicationEventPublisher eventPublisher,
                                                      EmbeddingGateway embeddingGateway) {
        when(jdbcHelper.dataSource()).thenReturn(mock(DataSource.class));
        VectorStoreFactory vectorStoreFactory = new VectorStoreFactory(props, jdbcHelper);
        VectorCorpusLifecycleDeps deps = new VectorCorpusLifecycleDeps(
                embeddingGateway,
                metaRepository,
                new VectorStoreSearcher(),
                holder,
                props,
                jdbcHelper,
                vectorStoreFactory,
                eventPublisher,
                mock(CorpusIngestPipeline.class),
                mockRegistry(key),
                k -> { },
                new VectorIngestSupport(props));
        return new VectorCorpusLifecycle(key, directoryName, deps);
    }

    private static VectorCorpusLifecycle newLifecycle(CorpusKey key,
                                                      VectorIndexStateHolder holder,
                                                      RagProperties props,
                                                      VectorStoreJdbcHelper jdbcHelper,
                                                      VectorIndexMetaService metaRepository,
                                                      EmbeddingGateway embeddingGateway,
                                                      VectorStoreFactory vectorStoreFactory,
                                                      CorpusRegistry registry) {
        when(jdbcHelper.dataSource()).thenReturn(mock(DataSource.class));
        VectorCorpusLifecycleDeps deps = new VectorCorpusLifecycleDeps(
                embeddingGateway,
                metaRepository,
                new VectorStoreSearcher(),
                holder,
                props,
                jdbcHelper,
                vectorStoreFactory,
                mock(ApplicationEventPublisher.class),
                mock(CorpusIngestPipeline.class),
                registry,
                k -> { },
                new VectorIngestSupport(props));
        return new VectorCorpusLifecycle(key, BundledCorpusKeys.directoryName(key), deps);
    }

    private static CorpusDefinition bundledDefinition(CorpusKey key, boolean indexStale) {
        return new CorpusDefinition(
                key,
                key.value(),
                "",
                CorpusOrigin.BUNDLED,
                BundledCorpusKeys.directoryName(key),
                List.of(),
                ChunkPolicy.of(ChunkPolicyType.RULE_HEADING),
                0,
                1,
                true,
                indexStale);
    }

    private static CorpusRegistry mockRegistry(CorpusKey key) {
        CorpusRegistry registry = mock(CorpusRegistry.class);
        CorpusDefinition definition = new CorpusDefinition(
                key,
                key.value(),
                "",
                CorpusOrigin.BUNDLED,
                BundledCorpusKeys.directoryName(key),
                List.of(),
                ChunkPolicy.of(ChunkPolicyType.RULE_HEADING),
                0,
                0,
                true,
                false);
        when(registry.find(key)).thenReturn(Optional.of(definition));
        return registry;
    }

    private static EmbeddingRuntime embedRuntime(String modelId, String name, int dimensions) {
        EmbeddingRuntime emb = mock(EmbeddingRuntime.class);
        when(emb.modelId()).thenReturn(modelId);
        when(emb.name()).thenReturn(name);
        when(emb.dimensions()).thenReturn(dimensions);
        return emb;
    }
}
