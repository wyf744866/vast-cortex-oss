package cn.com.vastbase.vastcortex.rag.vector.ingest;

import cn.com.vastbase.vastcortex.common.exception.VastCortexConflictException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexLLMUnavailableException;
import cn.com.vastbase.vastcortex.llm.gateway.embedding.EmbeddingGateway;
import cn.com.vastbase.vastcortex.llm.model.EmbeddingRuntime;
import cn.com.vastbase.vastcortex.rag.config.RagProperties;
import cn.com.vastbase.vastcortex.rag.corpus.constant.CorpusDocumentConstants;
import cn.com.vastbase.vastcortex.rag.corpus.entity.CorpusDocumentRecord;
import cn.com.vastbase.vastcortex.rag.corpus.ingest.preset.ChunkPresetDispatcher;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDefinition;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDocumentStatus;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import cn.com.vastbase.vastcortex.rag.corpus.service.CorpusDefinitionService;
import cn.com.vastbase.vastcortex.rag.corpus.service.CorpusDocumentLedgerService;
import cn.com.vastbase.vastcortex.rag.corpus.service.CorpusDocumentParseService;
import cn.com.vastbase.vastcortex.rag.corpus.service.ManagedCorpusProvisioner;
import cn.com.vastbase.vastcortex.rag.vector.model.VectorIndexSnapshot;
import cn.com.vastbase.vastcortex.rag.vector.model.VectorIndexStatus;
import cn.com.vastbase.vastcortex.rag.vector.search.VectorStoreSearcher;
import cn.com.vastbase.vastcortex.rag.vector.service.VectorIndexMetaService;
import cn.com.vastbase.vastcortex.rag.vector.store.VectorStoreFactory;
import cn.com.vastbase.vastcortex.rag.vector.support.VectorIndexStateHolder;
import cn.com.vastbase.vastcortex.rag.vector.support.VectorStoreJdbcHelper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * MANAGED 语料按文件解析 / 入库协调器：每库单线程队列、库级状态推导、单文件代次切换。
 */
@Component
public class ManagedCorpusIndexer {

    private static final Logger log = LoggerFactory.getLogger(ManagedCorpusIndexer.class);

    private final RagProperties properties;
    private final EmbeddingGateway embeddingGateway;
    private final VectorStoreJdbcHelper jdbcHelper;
    private final VectorStoreFactory vectorStoreFactory;
    private final VectorStoreSearcher searcher;
    private final VectorIndexMetaService metaService;
    private final VectorIndexStateHolder stateHolder;
    private final VectorIngestSupport ingestSupport;
    private final ChunkPresetDispatcher chunkPresetDispatcher;
    private final CorpusDefinitionService definitionService;
    private final CorpusDocumentLedgerService ledgerService;
    private final CorpusDocumentParseService parseService;
    private final ManagedCorpusProvisioner provisioner;

    private final ConcurrentHashMap<CorpusKey, ExecutorService> executors = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<CorpusKey, Boolean> embeddingCompatible = new ConcurrentHashMap<>();

    public ManagedCorpusIndexer(
            RagProperties properties,
            EmbeddingGateway embeddingGateway,
            VectorStoreJdbcHelper jdbcHelper,
            VectorStoreFactory vectorStoreFactory,
            VectorStoreSearcher searcher,
            VectorIndexMetaService metaService,
            VectorIndexStateHolder stateHolder,
            VectorIngestSupport ingestSupport,
            ChunkPresetDispatcher chunkPresetDispatcher,
            CorpusDefinitionService definitionService,
            CorpusDocumentLedgerService ledgerService,
            CorpusDocumentParseService parseService,
            ManagedCorpusProvisioner provisioner) {
        this.properties = properties;
        this.embeddingGateway = embeddingGateway;
        this.jdbcHelper = jdbcHelper;
        this.vectorStoreFactory = vectorStoreFactory;
        this.searcher = searcher;
        this.metaService = metaService;
        this.stateHolder = stateHolder;
        this.ingestSupport = ingestSupport;
        this.chunkPresetDispatcher = chunkPresetDispatcher;
        this.definitionService = definitionService;
        this.ledgerService = ledgerService;
        this.parseService = parseService;
        this.provisioner = provisioner;
    }

    /**
     * 启动或启用语料时：对账、恢复中断任务、挂载向量表、推导库级状态。
     * 存量无 file_id 的旧向量：清空并置 EMPTY（升级一次）。
     */
    public void open(CorpusDefinition definition, Path corpusDir) {
        CorpusKey key = definition.key();
        stateHolder.ensureRegistered(key);
        try {
            ledgerService.reconcile(definition, corpusDir, null);
        } catch (Exception e) {
            log.error("[{}] reconcile failed on open: {}", key, e.getMessage(), e);
        }
        migrateLegacyVectorsIfNeeded(key);
        ledgerService.recoverInterrupted(key);
        attachStore(key);
        refreshLibraryStatus(key);
    }

    public void close(CorpusKey key) {
        ExecutorService executor = executors.remove(key);
        if (executor != null) {
            executor.shutdownNow();
            try {
                if (!executor.awaitTermination(
                        CorpusDocumentConstants.MANAGED_CLOSE_AWAIT_SECONDS, TimeUnit.SECONDS)) {
                    log.warn("[{}] managed executor did not terminate within {}s",
                            key, CorpusDocumentConstants.MANAGED_CLOSE_AWAIT_SECONDS);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                log.warn("[{}] interrupted while awaiting managed executor", key);
            }
        }
        searcher.removeCorpus(key);
        embeddingCompatible.remove(key);
    }

    /**
     * 系统 Embedding 换绑后：对已打开的自建库重新判定兼容性并卸/挂检索槽，刷新库状态。
     * 不在此重建表；不兼容时由管理员触发全部重新入库。
     */
    public void onSystemEmbeddingChanged() {
        for (CorpusKey key : List.copyOf(embeddingCompatible.keySet())) {
            attachStore(key);
            refreshLibraryStatus(key);
        }
    }

    public boolean isEmbeddingCompatible(CorpusKey key) {
        return embeddingCompatible.getOrDefault(key, false);
    }

    public void requireEmbeddingAvailable() {
        if (embeddingGateway.currentRuntime().isEmpty()) {
            throw new VastCortexLLMUnavailableException("embedding unavailable");
        }
    }

    public void requireCompatibleForIndex(CorpusKey key) {
        requireEmbeddingAvailable();
        if (!isEmbeddingCompatible(key)) {
            throw new VastCortexConflictException(
                    "embedding 与向量表不兼容，请使用全部重新入库（reindex-all）: " + key);
        }
    }

    public void submitParse(CorpusKey key, Path corpusDir, Long documentId, boolean reparse) {
        submit(key, () -> {
            try {
                parseService.executeParse(key, corpusDir, documentId, reparse);
            } finally {
                // 重解析会删向量；覆盖导入等路径也可能使索引为空，收口刷新库状态
                refreshLibraryStatus(key);
            }
        });
    }

    public void submitIndex(CorpusKey key, Path corpusDir, Long documentId) {
        submit(key, () -> {
            try {
                indexOne(key, corpusDir, documentId);
            } finally {
                refreshLibraryStatus(key);
            }
        });
    }

    /**
     * 全部重新入库。不兼容时重建空表并作废已入库文件为 PARSED。
     */
    public void submitReindexAll(CorpusDefinition definition, Path corpusDir) {
        CorpusKey key = definition.key();
        requireEmbeddingAvailable();
        submit(key, () -> {
            try {
                // 不盲信启动缓存：按当前模型 / 表维度 / 建表模型重新判定
                attachStore(key);
                if (!isEmbeddingCompatible(key)) {
                    rebuildEmptyTable(key);
                    demoteIndexedToParsed(key);
                    attachStore(key);
                }
                List<CorpusDocumentRecord> rows = ledgerService.listByCorpus(key);
                for (CorpusDocumentRecord row : rows) {
                    if (row.getParsedPath() == null || row.getParsedPath().isBlank()) {
                        continue;
                    }
                    if (CorpusDocumentStatus.PARSING.name().equals(row.getStatus())
                            || CorpusDocumentStatus.INDEXING.name().equals(row.getStatus())) {
                        continue;
                    }
                    boolean claimed = ledgerService.claimStatus(
                            row.getId(),
                            CorpusDocumentStatus.INDEX_FROM,
                            CorpusDocumentStatus.INDEXING);
                    if (!claimed) {
                        continue;
                    }
                    indexOne(key, corpusDir, row.getId());
                }
            } finally {
                refreshLibraryStatus(key);
            }
        });
    }

    public void refreshLibraryStatus(CorpusKey key) {
        var stats = ledgerService.stats(key);
        int indexed = stats.byStatus().getOrDefault(CorpusDocumentStatus.INDEXED.name(), 0);
        int indexing = stats.byStatus().getOrDefault(CorpusDocumentStatus.INDEXING.name(), 0);

        EmbeddingRuntime emb = embeddingGateway.currentRuntime().orElse(null);
        String runtimeModelId = emb == null ? "" : emb.modelId();
        String runtimeModelName = emb == null ? "" : emb.name();
        Integer runtimeDims = null;
        if (emb != null) {
            try {
                runtimeDims = vectorStoreFactory.resolveEmbeddingDimensions(emb, key.value());
            } catch (RuntimeException e) {
                log.warn("[{}] failed to resolve embedding dimensions: {}", key, e.getMessage());
            }
        }

        boolean compatible = isEmbeddingCompatible(key);
        VectorIndexStatus status;
        String message = "";
        // 文件级入库不复用整库 BUILDING，避免前端当成整库重建并弹出错误完成提示
        if (!compatible || emb == null) {
            if (indexed <= 0 && indexing <= 0) {
                status = VectorIndexStatus.EMPTY;
            } else {
                status = VectorIndexStatus.DEGRADED;
            }
            message = emb == null ? "embedding unavailable" : "embedding incompatible; use reindex-all";
        } else if (indexed <= 0 && indexing <= 0) {
            status = VectorIndexStatus.EMPTY;
        } else {
            status = VectorIndexStatus.READY;
        }

        // embed_model_id 表示「表/向量所属模型」，仅在兼容时写成当前 runtime；不兼容时保留旧值
        VectorIndexSnapshot existing = metaService.load(key);
        String persistModelId;
        String persistModelName;
        Integer persistDims;
        if (compatible && emb != null) {
            persistModelId = runtimeModelId;
            persistModelName = runtimeModelName;
            persistDims = runtimeDims;
        } else if (existing != null) {
            persistModelId = existing.embedModelId() == null ? "" : existing.embedModelId();
            persistModelName = existing.embedModelName() == null ? "" : existing.embedModelName();
            persistDims = existing.embedDimensions();
        } else {
            persistModelId = "";
            persistModelName = "";
            persistDims = null;
        }

        VectorIndexSnapshot snap = new VectorIndexSnapshot(
                status, "", persistModelId, persistModelName, persistDims, message,
                System.currentTimeMillis());
        stateHolder.update(key, snap);
        metaService.persist(key, status, "", persistModelId, persistDims, message);
    }

    private void indexOne(CorpusKey key, Path corpusDir, Long documentId) {
        Optional<CorpusDocumentRecord> optional = ledgerService.findById(documentId);
        if (optional.isEmpty()) {
            return;
        }
        CorpusDocumentRecord row = optional.get();
        if (!CorpusDocumentStatus.INDEXING.name().equals(row.getStatus())) {
            return;
        }
        if (!isEmbeddingCompatible(key)) {
            failIndexing(row, "embedding 与向量表不兼容");
            return;
        }
        EmbeddingRuntime emb = embeddingGateway.currentRuntime().orElse(null);
        if (emb == null) {
            failIndexing(row, "embedding unavailable");
            return;
        }
        if (row.getParsedPath() == null || row.getParsedPath().isBlank()) {
            row.setStatus(CorpusDocumentStatus.UPLOADED.name());
            row.setErrorMessage("解析产物缺失");
            row.setBuildingGeneration(null);
            ledgerService.update(row);
            return;
        }
        Path parsed = corpusDir.resolve(row.getParsedPath()).normalize();
        try {
            if (!Files.isRegularFile(parsed)) {
                row.setStatus(CorpusDocumentStatus.UPLOADED.name());
                row.setErrorMessage("解析产物缺失");
                row.setParsedPath(null);
                row.setBuildingGeneration(null);
                ledgerService.update(row);
                return;
            }
            String text = Files.readString(parsed, StandardCharsets.UTF_8);
            if (text == null || text.isBlank()) {
                failIndexing(row, "解析产物为空");
                return;
            }
            String generation = UUID.randomUUID().toString().replace("-", "");
            row.setBuildingGeneration(generation);
            ledgerService.update(row);

            Map<String, Object> metadata = new HashMap<>();
            metadata.put("file", Path.of(row.getRelativePath()).getFileName().toString());
            metadata.put("relative_path", row.getRelativePath());
            metadata.put(CorpusDocumentConstants.FILE_ID_META, CorpusDocumentConstants.fileIdOf(row.getId()));
            metadata.put(CorpusDocumentConstants.REBUILD_ID_META, generation);
            List<Document> source = List.of(new Document(text.trim(), metadata));
            Optional<CorpusDefinition> definition = definitionService.findByKey(key);
            if (definition.isEmpty()) {
                cleanupGeneration(key, row.getId(), generation);
                failIndexing(row, "语料定义不存在");
                return;
            }
            List<Document> chunks = chunkPresetDispatcher.chunk(definition.get().chunkPolicy(), source);
            if (chunks.isEmpty()) {
                failIndexing(row, "切块结果为空");
                cleanupGeneration(key, row.getId(), generation);
                row.setBuildingGeneration(null);
                ledgerService.update(row);
                return;
            }

            int dims = vectorStoreFactory.resolveEmbeddingDimensions(emb, key.value());
            EmbeddingModel ingestModel = ingestSupport.wrapForIngest(emb.embeddingModel());
            VectorStore store = vectorStoreFactory.createStore(
                    ingestModel, key.vectorTableName(), dims);
            ingestSupport.addChunksInBatches(
                    () -> key + "/" + row.getId(), store, chunks);

            String fqn = VectorStoreFactory.VECTOR_SCHEMA + "." + key.vectorTableName();
            jdbcHelper.deleteFileOtherGenerations(
                    fqn, CorpusDocumentConstants.fileIdOf(row.getId()), generation);

            Instant now = Instant.now();
            row.setActiveGeneration(generation);
            row.setBuildingGeneration(null);
            row.setChunkCount(chunks.size());
            row.setStatus(CorpusDocumentStatus.INDEXED.name());
            row.setErrorMessage(null);
            row.setIndexedAt(now);
            ledgerService.update(row);
            searcher.setVectorStore(key, openLiveStore(key, emb));
            log.info("[{}] indexed document id={} chunks={}", key, documentId, chunks.size());
        } catch (Exception e) {
            log.error("[{}] index failed for document id={}: {}", key, documentId, e.getMessage(), e);
            if (row.getBuildingGeneration() != null) {
                cleanupGeneration(key, row.getId(), row.getBuildingGeneration());
            }
            failIndexing(row, truncate(e.getMessage()));
        }
    }

    private void failIndexing(CorpusDocumentRecord row, String message) {
        row.setStatus(CorpusDocumentStatus.ERROR_INDEXING.name());
        row.setErrorMessage(message);
        row.setBuildingGeneration(null);
        ledgerService.update(row);
    }

    private void cleanupGeneration(CorpusKey key, Long documentId, String generation) {
        String fqn = VectorStoreFactory.VECTOR_SCHEMA + "." + key.vectorTableName();
        try {
            jdbcHelper.deleteFileGeneration(
                    fqn, CorpusDocumentConstants.fileIdOf(documentId), generation);
        } catch (RuntimeException e) {
            log.warn("[{}] failed to clean generation {} for id={}: {}",
                    key, generation, documentId, e.getMessage());
        }
    }

    private void demoteIndexedToParsed(CorpusKey key) {
        Instant now = Instant.now();
        for (CorpusDocumentRecord row : ledgerService.listByCorpus(key)) {
            if (CorpusDocumentStatus.INDEXED.name().equals(row.getStatus())
                    || CorpusDocumentStatus.ERROR_INDEXING.name().equals(row.getStatus())) {
                row.setStatus(CorpusDocumentStatus.PARSED.name());
                row.setActiveGeneration(null);
                row.setBuildingGeneration(null);
                row.setChunkCount(null);
                row.setIndexedAt(null);
                row.setErrorMessage(null);
                row.setUpdatedAt(now);
                ledgerService.update(row);
            }
        }
    }

    private void rebuildEmptyTable(CorpusKey key) {
        provisioner.dropVectorTables(key);
        provisioner.provisionVectorTable(key);
        EmbeddingRuntime emb = embeddingGateway.currentRuntime().orElse(null);
        String modelId = emb == null ? "" : emb.modelId();
        Integer dims = null;
        if (emb != null) {
            try {
                dims = vectorStoreFactory.resolveEmbeddingDimensions(emb, key.value());
            } catch (RuntimeException e) {
                log.warn("[{}] resolve dims after rebuild failed: {}", key, e.getMessage());
            }
        }
        // 空表已按当前模型维度重建，在此写入建表模型，供后续 attachStore 判定
        metaService.persist(key, VectorIndexStatus.EMPTY, "", modelId, dims, "vector table rebuilt");
        embeddingCompatible.put(key, true);
    }

    private void migrateLegacyVectorsIfNeeded(CorpusKey key) {
        String table = key.vectorTableName();
        if (!jdbcHelper.tableExists(VectorStoreFactory.VECTOR_SCHEMA, table)) {
            provisioner.dropVectorTables(key);
            return;
        }
        String fqn = VectorStoreFactory.VECTOR_SCHEMA + "." + table;
        try {
            Integer withFileId = jdbcHelper.jdbcTemplate().queryForObject(
                    "SELECT COUNT(*) FROM " + fqn
                            + " WHERE metadata->>'" + CorpusDocumentConstants.FILE_ID_META + "' IS NOT NULL",
                    Integer.class);
            Integer total = jdbcHelper.jdbcTemplate().queryForObject(
                    "SELECT COUNT(*) FROM " + fqn, Integer.class);
            int totalCount = total == null ? 0 : total;
            int withId = withFileId == null ? 0 : withFileId;
            if (totalCount > 0 && withId == 0) {
                log.warn("[{}] clearing legacy vectors without file_id (count={})", key, totalCount);
                jdbcHelper.jdbcTemplate().execute("DELETE FROM " + fqn);
                provisioner.dropVectorTables(key);
                provisioner.provisionVectorTable(key);
                metaService.persist(key, VectorIndexStatus.EMPTY, "", "", null, "legacy vectors cleared");
            }
        } catch (RuntimeException e) {
            log.warn("[{}] legacy vector migration check failed: {}", key, e.getMessage());
        }
        // 清理遗留蓝绿旁路表
        jdbcHelper.dropTableIfExists(VectorStoreFactory.VECTOR_SCHEMA + "." + key.nextTableName());
        jdbcHelper.dropTableIfExists(VectorStoreFactory.VECTOR_SCHEMA + "." + key.bakTableName());
    }

    private void attachStore(CorpusKey key) {
        Optional<EmbeddingRuntime> runtime = embeddingGateway.currentRuntime();
        if (runtime.isEmpty()) {
            embeddingCompatible.put(key, false);
            searcher.setVectorStore(key, null);
            return;
        }
        EmbeddingRuntime emb = runtime.get();
        String table = key.vectorTableName();
        if (!jdbcHelper.tableExists(VectorStoreFactory.VECTOR_SCHEMA, table)) {
            try {
                provisioner.provisionVectorTable(key);
            } catch (RuntimeException e) {
                log.warn("[{}] provision vector table failed: {}", key, e.getMessage());
                embeddingCompatible.put(key, false);
                searcher.setVectorStore(key, null);
                return;
            }
        }
        Integer tableDims = jdbcHelper.readEmbeddingColumnDimensions(
                VectorStoreFactory.VECTOR_SCHEMA, table);
        int modelDims;
        try {
            modelDims = vectorStoreFactory.resolveEmbeddingDimensions(emb, key.value());
        } catch (RuntimeException e) {
            embeddingCompatible.put(key, false);
            searcher.setVectorStore(key, null);
            return;
        }
        VectorIndexSnapshot persisted = metaService.load(key);
        boolean modelMatch = persisted == null
                || persisted.embedModelId() == null
                || persisted.embedModelId().isBlank()
                || Objects.equals(persisted.embedModelId(), emb.modelId());
        boolean dimMatch = tableDims == null || tableDims == modelDims;
        boolean compatible = modelMatch && dimMatch;
        embeddingCompatible.put(key, compatible);
        if (!compatible) {
            searcher.setVectorStore(key, null);
            return;
        }
        searcher.setVectorStore(key, openLiveStore(key, emb));
    }

    private VectorStore openLiveStore(CorpusKey key, EmbeddingRuntime emb) {
        int dims = vectorStoreFactory.resolveEmbeddingDimensions(emb, key.value());
        return vectorStoreFactory.createStore(emb.embeddingModel(), key.vectorTableName(), dims);
    }

    private void submit(CorpusKey key, Runnable task) {
        ExecutorService executor = executors.computeIfAbsent(key, this::newExecutor);
        try {
            executor.execute(task);
        } catch (RejectedExecutionException e) {
            throw new VastCortexConflictException("managed corpus task queue is full: " + key);
        }
    }

    private ExecutorService newExecutor(CorpusKey key) {
        return new ThreadPoolExecutor(
                1,
                1,
                0L,
                TimeUnit.MILLISECONDS,
                new LinkedBlockingQueue<>(CorpusDocumentConstants.MANAGED_QUEUE_CAPACITY),
                r -> {
                    Thread t = new Thread(r, "rag-managed-" + key.metaKey());
                    t.setDaemon(true);
                    return t;
                },
                new ThreadPoolExecutor.AbortPolicy());
    }

    private static String truncate(String message) {
        if (message == null) {
            return "index failed";
        }
        return message.length() > 1000 ? message.substring(0, 1000) : message;
    }
}
