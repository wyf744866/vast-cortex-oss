package cn.com.vastbase.vastcortex.rag.vector.ingest;

import cn.com.vastbase.vastcortex.llm.gateway.embedding.EmbeddingGateway;
import cn.com.vastbase.vastcortex.llm.model.EmbeddingRuntime;
import cn.com.vastbase.vastcortex.rag.config.RagProperties;
import cn.com.vastbase.vastcortex.rag.corpus.CorpusDocumentH2Support;
import cn.com.vastbase.vastcortex.rag.corpus.constant.CorpusDocumentConstants;
import cn.com.vastbase.vastcortex.rag.corpus.entity.CorpusDocumentRecord;
import cn.com.vastbase.vastcortex.rag.corpus.ingest.TokenTextChunker;
import cn.com.vastbase.vastcortex.rag.corpus.ingest.preset.ChunkPresetDispatcher;
import cn.com.vastbase.vastcortex.rag.corpus.service.CorpusDefinitionService;
import cn.com.vastbase.vastcortex.rag.corpus.mapper.CorpusDocumentMapper;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDefinition;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDocumentStatus;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import cn.com.vastbase.vastcortex.rag.corpus.service.CorpusDocumentLedgerService;
import cn.com.vastbase.vastcortex.rag.corpus.service.CorpusDocumentParseService;
import cn.com.vastbase.vastcortex.rag.corpus.service.ManagedCorpusProvisioner;
import cn.com.vastbase.vastcortex.rag.corpus.store.CorpusFileStore;
import cn.com.vastbase.vastcortex.rag.vector.model.VectorIndexSnapshot;
import cn.com.vastbase.vastcortex.rag.vector.model.VectorIndexStatus;
import cn.com.vastbase.vastcortex.rag.vector.search.VectorStoreSearcher;
import cn.com.vastbase.vastcortex.rag.vector.service.VectorIndexMetaService;
import cn.com.vastbase.vastcortex.rag.vector.store.VectorStoreFactory;
import cn.com.vastbase.vastcortex.rag.vector.support.VectorIndexStateHolder;
import cn.com.vastbase.vastcortex.rag.vector.support.VectorStoreJdbcHelper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * MANAGED 入库：代次切换、失败保留旧代次、reindex-all、DEGRADED。
 */
class ManagedCorpusIndexerTest {

    @TempDir
    Path tempDir;

    private CorpusKey corpusKey;
    private Path corpusDir;
    private CorpusDefinition definition;
    private CorpusDocumentMapper mapper;
    private CorpusDocumentLedgerService ledger;
    private VectorStoreJdbcHelper jdbcHelper;
    private EmbeddingGateway embeddingGateway;
    private VectorStoreFactory vectorStoreFactory;
    private VectorStoreSearcher searcher;
    private VectorIndexMetaService metaService;
    private VectorIndexStateHolder stateHolder;
    private ManagedCorpusProvisioner provisioner;
    private ManagedCorpusIndexer indexer;
    private VectorStore vectorStore;
    private EmbeddingModel embeddingModel;
    private RagProperties properties;

    @BeforeEach
    void setUp() throws Exception {
        corpusKey = CorpusKey.of("demo_kb");
        corpusDir = tempDir.resolve("demo_kb");
        Files.createDirectories(corpusDir);
        definition = CorpusDocumentH2Support.managedDefinition(corpusKey, "demo_kb");

        DataSource ds = CorpusDocumentH2Support.dataSource("indexer");
        mapper = CorpusDocumentH2Support.mapper(ds);
        jdbcHelper = mock(VectorStoreJdbcHelper.class);
        when(jdbcHelper.deleteByFile(anyString(), anyString())).thenReturn(0);
        when(jdbcHelper.deleteFileOtherGenerations(anyString(), anyString(), anyString())).thenReturn(1);
        when(jdbcHelper.deleteFileGeneration(anyString(), anyString(), anyString())).thenReturn(1);
        when(jdbcHelper.tableExists(anyString(), anyString())).thenReturn(true);
        when(jdbcHelper.readEmbeddingColumnDimensions(anyString(), anyString())).thenReturn(8);
        when(jdbcHelper.jdbcTemplate()).thenReturn(mock(JdbcTemplate.class));

        ledger = new CorpusDocumentLedgerService(mapper, new CorpusFileStore(), jdbcHelper);

        properties = new RagProperties();
        properties.getIngest().setEmbedRetryMaxAttempts(1);
        properties.getIngest().setEmbedBatchSize(16);

        embeddingModel = mock(EmbeddingModel.class);
        when(embeddingModel.embed(anyString())).thenReturn(new float[8]);
        EmbeddingRuntime runtime = new EmbeddingRuntime("emb-1", "emb", embeddingModel, null, 8);
        embeddingGateway = mock(EmbeddingGateway.class);
        when(embeddingGateway.currentRuntime()).thenReturn(Optional.of(runtime));

        vectorStore = mock(VectorStore.class);
        vectorStoreFactory = mock(VectorStoreFactory.class);
        when(vectorStoreFactory.resolveEmbeddingDimensions(any(), anyString())).thenReturn(8);
        when(vectorStoreFactory.resolveEmbeddingDimensions(any())).thenReturn(8);
        when(vectorStoreFactory.createStore(any(), anyString(), anyInt())).thenReturn(vectorStore);

        searcher = new VectorStoreSearcher();
        metaService = mock(VectorIndexMetaService.class);
        when(metaService.load(any())).thenReturn(null);
        stateHolder = new VectorIndexStateHolder();
        provisioner = mock(ManagedCorpusProvisioner.class);
        CorpusDefinitionService definitionService = mock(CorpusDefinitionService.class);
        when(definitionService.findByKey(corpusKey)).thenReturn(Optional.of(definition));

        indexer = new ManagedCorpusIndexer(
                properties,
                embeddingGateway,
                jdbcHelper,
                vectorStoreFactory,
                searcher,
                metaService,
                stateHolder,
                new VectorIngestSupport(properties),
                new ChunkPresetDispatcher(new TokenTextChunker(properties), embeddingGateway),
                definitionService,
                ledger,
                mock(CorpusDocumentParseService.class),
                provisioner);
    }

    @Test
    void indexSuccessSwitchesGenerationAndClearsOld() throws Exception {
        indexer.open(definition, corpusDir);
        CorpusDocumentRecord row = prepareIndexingDoc("ok.md", "gen-old");
        indexer.submitIndex(corpusKey, corpusDir, row.getId());
        waitForStatus(row.getId(), CorpusDocumentStatus.INDEXED, 5);

        CorpusDocumentRecord after = ledger.findById(row.getId()).orElseThrow();
        assertEquals(CorpusDocumentStatus.INDEXED.name(), after.getStatus());
        assertNotNull(after.getActiveGeneration());
        assertFalse("gen-old".equals(after.getActiveGeneration()));
        assertNull(after.getBuildingGeneration());
        assertTrue(after.getChunkCount() != null && after.getChunkCount() > 0);
        verify(jdbcHelper).deleteFileOtherGenerations(
                anyString(), eq(String.valueOf(row.getId())), eq(after.getActiveGeneration()));
        verify(vectorStore, atLeastOnce()).add(anyList());
    }

    @Test
    void indexFailureKeepsOldGenerationAndMarksError() throws Exception {
        indexer.open(definition, corpusDir);
        CorpusDocumentRecord row = prepareIndexingDoc("bad.md", "gen-live");
        doThrow(new RuntimeException("embed-down")).when(vectorStore).add(anyList());

        indexer.submitIndex(corpusKey, corpusDir, row.getId());
        waitForStatus(row.getId(), CorpusDocumentStatus.ERROR_INDEXING, 5);

        CorpusDocumentRecord after = ledger.findById(row.getId()).orElseThrow();
        assertEquals(CorpusDocumentStatus.ERROR_INDEXING.name(), after.getStatus());
        assertEquals("gen-live", after.getActiveGeneration());
        assertNull(after.getBuildingGeneration());
        verify(jdbcHelper).deleteFileGeneration(anyString(), eq(String.valueOf(row.getId())), anyString());
        verify(jdbcHelper, never()).deleteFileOtherGenerations(anyString(), anyString(), anyString());
    }

    @Test
    void refreshLibraryStatusDegradedWhenEmbeddingIncompatible() throws Exception {
        prepareIndexedOnDisk("x.md");
        when(jdbcHelper.readEmbeddingColumnDimensions(anyString(), anyString())).thenReturn(32);
        when(vectorStoreFactory.resolveEmbeddingDimensions(any(), anyString())).thenReturn(8);
        indexer.open(definition, corpusDir);

        assertFalse(indexer.isEmbeddingCompatible(corpusKey));
        assertEquals(VectorIndexStatus.DEGRADED, stateHolder.snapshot(corpusKey).status());
    }

    @Test
    void reindexAllIncompatibleRebuildsEmptyTableAndReindexes() throws Exception {
        AtomicReference<Integer> tableDims = new AtomicReference<>(32);
        when(jdbcHelper.readEmbeddingColumnDimensions(anyString(), anyString()))
                .thenAnswer(inv -> tableDims.get());
        when(vectorStoreFactory.resolveEmbeddingDimensions(any(), anyString())).thenReturn(8);
        doAnswer(inv -> {
            tableDims.set(8);
            return null;
        }).when(provisioner).dropVectorTables(any());

        CorpusDocumentRecord row = prepareParsedDoc("re.md");
        indexer.open(definition, corpusDir);
        assertFalse(indexer.isEmbeddingCompatible(corpusKey));

        indexer.submitReindexAll(definition, corpusDir);
        waitForStatus(row.getId(), CorpusDocumentStatus.INDEXED, 8);

        verify(provisioner).dropVectorTables(corpusKey);
        verify(provisioner, atLeastOnce()).provisionVectorTable(corpusKey);
        CorpusDocumentRecord after = ledger.findById(row.getId()).orElseThrow();
        assertEquals(CorpusDocumentStatus.INDEXED.name(), after.getStatus());
    }

    @Test
    void reindexAllCompatibleReindexesWithoutDroppingTable() throws Exception {
        CorpusDocumentRecord row = prepareParsedDoc("c.md");
        row.setStatus(CorpusDocumentStatus.INDEXED.name());
        row.setActiveGeneration("old");
        row.setChunkCount(1);
        mapper.updateById(row);
        indexer.open(definition, corpusDir);
        assertTrue(indexer.isEmbeddingCompatible(corpusKey));
        // open 对账不得把 INDEXED 打回 UPLOADED
        assertEquals(CorpusDocumentStatus.INDEXED.name(),
                ledger.findById(row.getId()).orElseThrow().getStatus());

        indexer.submitReindexAll(definition, corpusDir);
        waitFor(() -> {
            CorpusDocumentRecord r = ledger.findById(row.getId()).orElseThrow();
            return CorpusDocumentStatus.INDEXED.name().equals(r.getStatus())
                    && r.getActiveGeneration() != null
                    && !"old".equals(r.getActiveGeneration());
        }, 8);

        verify(provisioner, never()).dropVectorTables(any());
        verify(jdbcHelper, atLeastOnce()).deleteFileOtherGenerations(anyString(), anyString(), anyString());
    }

    @Test
    void refreshLibraryStatusWhenDegradedKeepsPersistedModelId() throws Exception {
        AtomicReference<String> persistedModel = new AtomicReference<>("emb-old");
        when(metaService.load(any())).thenAnswer(inv -> new VectorIndexSnapshot(
                VectorIndexStatus.READY, "", persistedModel.get(), 8, "", System.currentTimeMillis()));
        doAnswer(inv -> {
            persistedModel.set(inv.getArgument(3));
            return null;
        }).when(metaService).persist(any(), any(), anyString(), anyString(), any(), anyString());

        prepareIndexedOnDisk("keep.md");
        EmbeddingRuntime newRuntime = new EmbeddingRuntime("emb-new", "new", embeddingModel, null, 8);
        when(embeddingGateway.currentRuntime()).thenReturn(Optional.of(newRuntime));

        indexer.open(definition, corpusDir);

        assertFalse(indexer.isEmbeddingCompatible(corpusKey));
        assertEquals(VectorIndexStatus.DEGRADED, stateHolder.snapshot(corpusKey).status());
        assertEquals("emb-old", persistedModel.get());
        assertEquals("emb-old", stateHolder.snapshot(corpusKey).embedModelId());
        verify(metaService, atLeastOnce()).persist(
                eq(corpusKey),
                eq(VectorIndexStatus.DEGRADED),
                anyString(),
                eq("emb-old"),
                eq(8),
                anyString());
    }

    @Test
    void onSystemEmbeddingChangedReattachesAndMarksDegraded() throws Exception {
        AtomicReference<String> persistedModel = new AtomicReference<>("emb-1");
        when(metaService.load(any())).thenAnswer(inv -> new VectorIndexSnapshot(
                VectorIndexStatus.READY, "", persistedModel.get(), 8, "", System.currentTimeMillis()));
        doAnswer(inv -> {
            persistedModel.set(inv.getArgument(3));
            return null;
        }).when(metaService).persist(any(), any(), anyString(), anyString(), any(), anyString());

        prepareIndexedOnDisk("live.md");
        indexer.open(definition, corpusDir);
        assertTrue(indexer.isEmbeddingCompatible(corpusKey));

        EmbeddingRuntime newRuntime = new EmbeddingRuntime("emb-2", "emb2", embeddingModel, null, 8);
        when(embeddingGateway.currentRuntime()).thenReturn(Optional.of(newRuntime));
        // 换模型事件前缓存仍为 true（模拟仅 markAllIndexStale、未重绑的旧行为）
        assertTrue(indexer.isEmbeddingCompatible(corpusKey));

        indexer.onSystemEmbeddingChanged();

        assertFalse(indexer.isEmbeddingCompatible(corpusKey));
        assertEquals(VectorIndexStatus.DEGRADED, stateHolder.snapshot(corpusKey).status());
        assertEquals("emb-1", persistedModel.get());
    }

    @Test
    void reindexAllRebuildsWhenModelIdMismatchDespiteStaleCompatibleCache() throws Exception {
        AtomicReference<String> persistedModel = new AtomicReference<>("emb-1");
        when(metaService.load(any())).thenAnswer(inv -> new VectorIndexSnapshot(
                VectorIndexStatus.READY, "", persistedModel.get(), 8, "", System.currentTimeMillis()));
        doAnswer(inv -> {
            String modelId = inv.getArgument(3);
            persistedModel.set(modelId == null ? "" : modelId);
            return null;
        }).when(metaService).persist(any(), any(), anyString(), anyString(), any(), anyString());

        CorpusDocumentRecord row = prepareParsedDoc("mismatch.md");
        indexer.open(definition, corpusDir);
        assertTrue(indexer.isEmbeddingCompatible(corpusKey));

        EmbeddingRuntime newRuntime = new EmbeddingRuntime("emb-2", "emb2", embeddingModel, null, 8);
        when(embeddingGateway.currentRuntime()).thenReturn(Optional.of(newRuntime));
        assertTrue(indexer.isEmbeddingCompatible(corpusKey));

        indexer.submitReindexAll(definition, corpusDir);
        waitForStatus(row.getId(), CorpusDocumentStatus.INDEXED, 8);

        verify(provisioner).dropVectorTables(corpusKey);
        verify(provisioner, atLeastOnce()).provisionVectorTable(corpusKey);
        assertEquals("emb-2", persistedModel.get());
        assertTrue(indexer.isEmbeddingCompatible(corpusKey));
    }

    @Test
    void refreshLibraryStatusDoesNotUseBuildingForFileIndexing() throws Exception {
        CorpusDocumentRecord row = prepareIndexedOnDisk("ready.md");
        indexer.open(definition, corpusDir);
        assertEquals(VectorIndexStatus.READY, stateHolder.snapshot(corpusKey).status());

        row.setStatus(CorpusDocumentStatus.INDEXING.name());
        mapper.updateById(row);
        indexer.refreshLibraryStatus(corpusKey);

        assertEquals(VectorIndexStatus.READY, stateHolder.snapshot(corpusKey).status());
    }

    private CorpusDocumentRecord prepareIndexingDoc(String path, String activeGen) throws Exception {
        CorpusDocumentRecord row = prepareParsedDoc(path);
        row.setStatus(CorpusDocumentStatus.INDEXING.name());
        row.setActiveGeneration(activeGen);
        mapper.updateById(row);
        return mapper.selectById(row.getId());
    }

    private CorpusDocumentRecord prepareParsedDoc(String path) throws Exception {
        Path source = corpusDir.resolve(path);
        String body = "# Title\n\ncontent body for chunking with enough tokens";
        Files.writeString(source, body);
        Instant now = Instant.now();
        CorpusDocumentRecord row = new CorpusDocumentRecord();
        row.setCorpusKey(corpusKey.value());
        row.setRelativePath(path);
        row.setFileSize(Files.size(source));
        row.setContentHash(CorpusDocumentLedgerService.sha256(source));
        row.setStatus(CorpusDocumentStatus.PARSED.name());
        String parsedRel = CorpusDocumentConstants.parsedRelativePath(path);
        row.setParsedPath(parsedRel);
        row.setUploadedAt(now);
        row.setParsedAt(now);
        row.setCreatedAt(now);
        row.setUpdatedAt(now);
        mapper.insert(row);
        Path parsed = corpusDir.resolve(parsedRel);
        Files.createDirectories(parsed.getParent());
        Files.writeString(parsed, body);
        return mapper.selectById(row.getId());
    }

    private CorpusDocumentRecord prepareIndexedOnDisk(String path) throws Exception {
        CorpusDocumentRecord row = prepareParsedDoc(path);
        row.setStatus(CorpusDocumentStatus.INDEXED.name());
        row.setChunkCount(1);
        row.setActiveGeneration("g");
        mapper.updateById(row);
        return mapper.selectById(row.getId());
    }

    private void waitForStatus(Long id, CorpusDocumentStatus expected, int seconds) throws Exception {
        waitFor(() -> expected.name().equals(
                ledger.findById(id).map(CorpusDocumentRecord::getStatus).orElse("")), seconds);
    }

    private void waitFor(java.util.concurrent.Callable<Boolean> condition, int seconds) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
        while (System.nanoTime() < deadline) {
            if (Boolean.TRUE.equals(condition.call())) {
                return;
            }
            Thread.sleep(50);
        }
        List<CorpusDocumentRecord> rows = ledger.listByCorpus(corpusKey);
        StringBuilder detail = new StringBuilder("condition not met within " + seconds + "s; rows=");
        for (CorpusDocumentRecord r : rows) {
            detail.append('[').append(r.getId()).append(':').append(r.getStatus())
                    .append('/').append(r.getErrorMessage()).append(']');
        }
        throw new AssertionError(detail.toString());
    }
}
