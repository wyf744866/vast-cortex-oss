package cn.com.vastbase.vastcortex.rag.vector.ingest;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexConflictException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexLLMUnavailableException;
import cn.com.vastbase.vastcortex.llm.gateway.embedding.EmbeddingGateway;
import cn.com.vastbase.vastcortex.llm.model.EmbeddingRuntime;
import cn.com.vastbase.vastcortex.rag.config.RagProperties;
import cn.com.vastbase.vastcortex.rag.corpus.ingest.CorpusIngestPipeline;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDefinition;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import cn.com.vastbase.vastcortex.rag.corpus.bundled.BundledCorpusKeys;
import cn.com.vastbase.vastcortex.rag.corpus.registry.CorpusRegistry;
import cn.com.vastbase.vastcortex.rag.corpus.store.CorpusFileStore;
import cn.com.vastbase.vastcortex.rag.eval.ManualCorpusReadyEvent;
import cn.com.vastbase.vastcortex.rag.vector.service.VectorIndexMetaService;
import cn.com.vastbase.vastcortex.rag.vector.model.VectorIndexSnapshot;
import cn.com.vastbase.vastcortex.rag.vector.support.VectorIndexStateHolder;
import cn.com.vastbase.vastcortex.rag.vector.support.VectorStoreJdbcHelper;
import cn.com.vastbase.vastcortex.rag.vector.model.VectorIndexStatus;
import cn.com.vastbase.vastcortex.rag.vector.search.VectorStoreSearcher;
import cn.com.vastbase.vastcortex.rag.vector.store.VectorStoreFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallbackWithoutResult;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.io.IOException;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * 单语料向量索引生命周期：按 {@link CorpusKey} 参数化，每语料一份实例，由 {@link VectorIndexIngestor} 构造。
 * 精确规则索引加载不属于本类（由协调器持有）。
 * <p>
 * 重建故障隔离：
 * <ul>
 *   <li><b>同维</b>：新行先写入同一张 live 表并带代际标识，成功后再删旧代际；中途失败只清本代际半成品，
 *       searcher 仍可读上一代际（同维 BUILDING 不清 store）。</li>
 *   <li><b>换维</b>：pgvector 列宽不可兼容 ALTER。先在旁路 {@code <base>_next} 建新维 DDL 并写完全部数据，
 *       成功后按方案 A（live→bak、next→live、DROP bak 释放规范索引名、再把提升索引 rename 回规范名）整体替换；
 *       整个 promote 包进单事务，中途失败自动回滚，abandon 只 DROP next、live 原样保留。
 *       换维开始即清空该语料 searcher 槽（旧向量与新模型维度不兼容）。</li>
 *   <li><b>空语料</b>：切块结果为 0 时中止重建，既有向量原样保留（见 {@link #abortEmptyCorpus}）。</li>
 * </ul>
 * 向量后端由 {@code vast-cortex.rag.vector.backend} 选择（{@link VectorStoreFactory}）：pgvector 走 Spring AI
 * PgVectorStore，vastbase 走 VastbaseVectorStore。索引命名两后端均为 {@code {table}_index}。
 */
class VectorCorpusLifecycle {

    private static final Logger log = LoggerFactory.getLogger(VectorCorpusLifecycle.class);

    /**
     * 向量行 metadata 中的重建代际标识键；用于重建后区分新旧代际、失败时清理半成品。
     */
    private static final String REBUILD_ID_META = "rebuild_id";
    /**
     * 空语料中止重建时写入 meta 的状态说明。
     */
    private static final String EMPTY_CORPUS_MESSAGE =
            "corpus produced 0 chunks; rebuild aborted and existing vectors retained";

    /**
     * 与前端 {@code isUpToDateSkipMessage} 对齐。
     */
    private static final String VECTOR_INDEX_ALREADY_UP_TO_DATE = "vector index already up to date";

    private static final long EXECUTOR_SHUTDOWN_AWAIT_MS = 2_000L;

    /**
     * 启动复用 persisted 向量的结果。
     */
    private enum StartupReuseMode {
        /**
         * 无法 reopen（无 meta、模型/表不兼容或 reopen 失败）→ {@code DEGRADED}。
         */
        NONE,
        /**
         * 指纹 + embed 模型一致且非 {@code indexStale} → reopen 后直接 {@code READY}。
         */
        EXACT,
        /**
         * reopen 成功但指纹漂移或已 {@code indexStale} → {@code READY}，待 rebuild。
         */
        STALE
    }

    private final CorpusKey corpusKey;
    private final String directoryName;
    private final CorpusIngestPipeline documentChunker;
    private final CorpusRegistry corpusRegistry;
    private final Consumer<CorpusKey> onRebuildSuccess;
    private final EmbeddingGateway embeddingGateway;
    private final VectorIndexMetaService metaRepository;
    private final VectorStoreSearcher searcher;
    private final VectorIndexStateHolder stateHolder;
    private final RagProperties properties;
    private final VectorStoreJdbcHelper jdbcHelper;
    private final VectorStoreFactory vectorStoreFactory;
    private final ApplicationEventPublisher eventPublisher;
    private final TransactionTemplate transactionTemplate;
    private final AtomicBoolean building = new AtomicBoolean(false);
    private final ExecutorService executor;

    /**
     * 本语料固定名（构造期算一次，避免日志参数触发"条件调用"告警）。
     */
    private final String liveTable;
    private final String nextTable;
    private final String bakTable;
    private final String liveIndex;
    private final String nextIndex;

    VectorCorpusLifecycle(CorpusKey corpusKey, String directoryName,
                          VectorCorpusLifecycleDeps deps) {
        this.corpusKey = corpusKey;
        this.directoryName = directoryName;
        this.documentChunker = deps.documentChunker();
        this.corpusRegistry = deps.corpusRegistry();
        this.onRebuildSuccess = deps.onRebuildSuccess();
        this.embeddingGateway = deps.embeddingGateway();
        this.metaRepository = deps.metaRepository();
        this.searcher = deps.searcher();
        this.stateHolder = deps.stateHolder();
        this.properties = deps.properties();
        this.jdbcHelper = deps.jdbcHelper();
        this.vectorStoreFactory = deps.vectorStoreFactory();
        this.eventPublisher = deps.eventPublisher();
        this.transactionTemplate = new TransactionTemplate(
                new DataSourceTransactionManager(jdbcHelper.dataSource()));
        this.executor = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "rag-ingest-" + corpusKey.metaKey());
            t.setDaemon(true);
            return t;
        });
        this.liveTable = corpusKey.vectorTableName();
        this.nextTable = corpusKey.nextTableName();
        this.bakTable = corpusKey.bakTableName();
        this.liveIndex = CorpusKey.vectorIndexName(liveTable);
        this.nextIndex = CorpusKey.vectorIndexName(nextTable);
    }

    public CorpusKey corpusKey() {
        return corpusKey;
    }

    public VectorIndexSnapshot snapshot() {
        return stateHolder.snapshot(corpusKey);
    }

    /**
     * 启动向量索引：读 {@code rag_index_meta} 与磁盘 {@link #corpusHash} 决定复用或重建。
     * <ol>
     *   <li>指纹 + 模型一致 → reopen live 表，{@code READY}</li>
     *   <li>指纹漂移或 {@code indexStale}，但 meta/embed/表仍兼容 → reopen 旧向量、{@code READY}，
     *       指纹漂移时置 {@code indexStale=true}；{@code warm-up-on-startup} 时可异步 rebuild</li>
     *   <li>否则 → {@code DEGRADED}（{@code vector pending}），可选 warm-up rebuild</li>
     * </ol>
     * 启动前先清 orphan 旁路表/非规范索引名。
     */
    public void start() {
        dropOrphanSideTablesIfPresent();
        Path root = knowledgeRoot();
        EmbeddingRuntime emb = embeddingGateway.currentRuntime().orElse(null);
        String hash;
        try {
            hash = corpusHash(root, directoryName);
        } catch (IllegalStateException e) {
            failCorpusHash(e, emb);
            return;
        }
        VectorIndexSnapshot persisted = metaRepository.load(corpusKey);
        StartupReuseMode reuseMode = attemptStartupReuse(persisted, hash, emb);
        switch (reuseMode) {
            case EXACT -> {
                log.info("[{}] vector index reused from rag_index_meta (READY); skip rebuild", corpusKey);
                publishManualReady(ManualCorpusReadyEvent.TRIGGER_STARTUP_REUSE);
            }
            case STALE -> {
                boolean hashDrifted = hash != null && !hash.equals(persisted.corpusHash());
                if (hashDrifted) {
                    markCorpusContentStale();
                    log.info("[{}] corpus hash drifted; reopened persisted vectors (READY), indexStale=true",
                            corpusKey);
                } else {
                    log.info("[{}] indexStale=true; reopened persisted vectors (READY) until rebuild", corpusKey);
                }
                publishManualReady(ManualCorpusReadyEvent.TRIGGER_STARTUP_REUSE);
                if (properties.getIngest().isWarmUpOnStartup()) {
                    requestRebuild(false);
                }
            }
            case NONE -> {
                markDegradedPending(hash, emb);
                if (properties.getIngest().isWarmUpOnStartup()) {
                    requestRebuild(false);
                }
            }
        }
    }

    public void requestRebuild(boolean force) {
        if (!building.compareAndSet(false, true)) {
            log.info("[{}] ingest already running, skip", corpusKey);
            return;
        }
        executor.execute(() -> {
            try {
                runRebuild(force);
            } finally {
                building.set(false);
            }
        });
    }

    /**
     * 管理端 rebuild 同步预检：只读判定能否受理，不写 index 状态；通过后由 {@link #requestRebuild} 派发异步 ingest。
     */
    void validateRebuildRequest(boolean force) {
        EmbeddingRuntime emb = embeddingGateway.currentRuntime().orElse(null);
        if (emb == null) {
            throw new VastCortexLLMUnavailableException(
                    "embedding unavailable; cannot rebuild corpus " + corpusKey);
        }
        if (building.get()) {
            throw new VastCortexConflictException(
                    "rebuild already in progress for corpus " + corpusKey);
        }
        String hash;
        try {
            hash = corpusHash(knowledgeRoot(), directoryName);
        } catch (IllegalStateException e) {
            throw new VastCortexBadRequestException(e.getMessage());
        }
        int dims;
        try {
            dims = vectorStoreFactory.resolveEmbeddingDimensions(emb, corpusKey.metaKey());
        } catch (RuntimeException e) {
            throw new VastCortexBadRequestException(e.getMessage());
        }
        if (isVectorIndexUpToDate(force, hash, emb, dims)) {
            throw new VastCortexBadRequestException(
                    "corpus " + corpusKey + " " + VECTOR_INDEX_ALREADY_UP_TO_DATE);
        }
    }

    /**
     * 摘除语料 lifecycle：停止 ingest 线程，释放本实例资源。
     */
    void close() {
        List<Runnable> pending = executor.shutdownNow();
        if (!pending.isEmpty()) {
            log.info("[{}] ingest executor shutdown: {} pending task(s) cancelled",
                    corpusKey, pending.size());
        }
        try {
            if (!executor.awaitTermination(EXECUTOR_SHUTDOWN_AWAIT_MS, TimeUnit.MILLISECONDS)) {
                log.warn("[{}] ingest executor did not terminate within {}ms",
                        corpusKey, EXECUTOR_SHUTDOWN_AWAIT_MS);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("[{}] interrupted while awaiting ingest executor shutdown", corpusKey);
        }
    }

    private void runRebuild(boolean force) {
        EmbeddingRuntime emb = embeddingGateway.currentRuntime().orElse(null);
        if (emb == null) {
            log.info("[{}] skip vector ingest: embedding unavailable", corpusKey);
            return;
        }
        Path root = knowledgeRoot();
        String hash;
        try {
            hash = corpusHash(root, directoryName);
        } catch (IllegalStateException e) {
            failCorpusHash(e, emb);
            return;
        }
        int dims = vectorStoreFactory.resolveEmbeddingDimensions(emb, corpusKey.metaKey());
        if (isVectorIndexUpToDate(force, hash, emb, dims)) {
            log.info("[{}] vector index already READY for corpus/model/dimensions, skip", corpusKey);
            return;
        }
        String gen = UUID.randomUUID().toString();
        updateStatus(VectorIndexStatus.BUILDING, hash, emb, "building");
        boolean dimensionChanged = false;
        try {
            VectorOpenResult opened = openForIngest(emb.embeddingModel(), dims);
            dimensionChanged = opened.dimensionChanged();
            VectorStore store = opened.store();
            CorpusDefinition definition = corpusRegistry.find(corpusKey).orElse(null);
            if (definition == null) {
                log.warn("[{}] skip vector ingest: corpus not in registry", corpusKey);
                updateStatus(VectorIndexStatus.FAILED, hash, emb, "corpus not in registry");
                return;
            }
            List<Document> chunks;
            try {
                chunks = documentChunker.ingest(root, definition);
            } catch (IOException e) {
                throw new IllegalStateException("ingest failed: " + e.getMessage(), e);
            }
            chunks = tagRebuildGeneration(chunks, gen);
            if (chunks.isEmpty()) {
                abortEmptyCorpus(hash, emb, dimensionChanged);
                return;
            }
            addChunksInBatches(store, chunks);
            if (dimensionChanged) {
                promoteNextToLive(emb.embeddingModel(), dims);
            } else {
                deleteOtherGenerations(gen);
                // 检索槽必须用裸模型：ingest store 套了失败退避，不能留给 query embed。
                searcher.setVectorStore(corpusKey, openLiveVectorStore(emb.embeddingModel(), dims));
            }
            String readyMessage = "ready: " + chunks.size() + " chunks";
            updateStatus(VectorIndexStatus.READY, hash, emb, readyMessage);
            log.info("[{}] vector index READY: {} chunks (dimensions={})", corpusKey, chunks.size(), dims);
            notifyRebuildSuccess();
            publishManualReady(ManualCorpusReadyEvent.TRIGGER_REBUILD);
        } catch (Exception e) {
            log.error("[{}] vector ingest failed", corpusKey, e);
            if (dimensionChanged || tableExists(nextTable)) {
                abandonNextTable();
                searcher.setVectorStore(corpusKey, null);
            } else {
                deleteRebuildGeneration(gen);
            }
            String failMessage = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            updateStatus(VectorIndexStatus.FAILED, hash, emb, failMessage);
        }
    }

    /** 语料指纹 / 模型 / 维度与 READY 快照一致，且非 force、非 stale。 */
    private boolean isVectorIndexUpToDate(boolean force, String corpusHash, EmbeddingRuntime emb, int embedDimensions) {
        if (force || isIndexStale()) {
            return false;
        }
        VectorIndexSnapshot current = stateHolder.snapshot(corpusKey);
        if (!snapshotMatchesCorpusAndModel(current, corpusHash, emb)) {
            return false;
        }
        return current.embedDimensions() != null && current.embedDimensions() == embedDimensions;
    }

    /** READY 且语料指纹、embedding 模型 ID 与快照一致。 */
    private boolean snapshotMatchesCorpusAndModel(VectorIndexSnapshot snapshot,
                                                  String corpusHash,
                                                  EmbeddingRuntime emb) {
        if (snapshot == null || emb == null) {
            return false;
        }
        if (snapshot.status() != VectorIndexStatus.READY) {
            return false;
        }
        if (corpusHash == null || !corpusHash.equals(snapshot.corpusHash())) {
            return false;
        }
        return emb.modelId() != null && emb.modelId().equals(snapshot.embedModelId());
    }

    /**
     * 语料指纹计算失败：标 FAILED，既有向量原样保留，禁止带着随机 hash 进入重建。
     * 包可见便于单测。
     */
    void failCorpusHash(IllegalStateException cause, EmbeddingRuntime emb) {
        String message = cause.getMessage() == null ? "corpus hash failed" : cause.getMessage();
        log.error("[{}] {}", corpusKey, message, cause);
        updateStatus(VectorIndexStatus.FAILED, "", emb, message);
    }

    /**
     * 语料切块为 0 时中止重建，保留既有向量。包可见便于单测。
     * <p>
     * 空代际绝不能继续走提升/清旧：同维下 {@code deleteOtherGenerations} 会因为没有任何行属于本代际而删空整表；
     * 换维下空的 next 表会被提升成 live、旧 live 直接 DROP。目录挂载失败、路径配错、PDF 全被清洗成空都会走到这里，
     * 是配置问题而非数据问题，因此只置 EMPTY（非 READY，下一轮重建会重试），不动任何已有数据。
     */
    void abortEmptyCorpus(String hash, EmbeddingRuntime emb, boolean dimensionChanged) {
        if (dimensionChanged) {
            // 换维路径下 next 表已建好但没写入任何行，直接丢弃；live 与 searcher 槽由 abandonNextTable 保持原状
            abandonNextTable();
        }
        log.error("[{}] corpus produced 0 chunks under {}; aborting rebuild, existing vectors retained",
                corpusKey, knowledgeRoot().resolve(directoryName));
        updateStatus(VectorIndexStatus.EMPTY, hash, emb, EMPTY_CORPUS_MESSAGE);
    }

    private void updateStatus(VectorIndexStatus status, String hash, EmbeddingRuntime emb, String message) {
        String modelId = "";
        String modelName = "";
        Integer dims = null;
        if (emb != null) {
            if (emb.modelId() != null) {
                modelId = emb.modelId();
            }
            if (emb.name() != null) {
                modelName = emb.name();
            }
            dims = emb.dimensions();
        }
        long now = System.currentTimeMillis();
        stateHolder.update(corpusKey, new VectorIndexSnapshot(
                status, hash, modelId, modelName, dims, message, now));
        metaRepository.persist(corpusKey, status, hash, modelId, dims, message);
    }

    private void notifyRebuildSuccess() {
        if (onRebuildSuccess == null) {
            return;
        }
        onRebuildSuccess.accept(corpusKey);
    }

    /** 仅 MANUAL 发布；无 listener 时 Spring 空消费。包可见便于单测。 */
    void publishManualReady(String trigger) {
        if (!BundledCorpusKeys.MANUAL.equals(corpusKey)) {
            return;
        }
        if (eventPublisher == null) {
            return;
        }
        eventPublisher.publishEvent(new ManualCorpusReadyEvent(corpusKey, trigger));
        log.info("[{}] published ManualCorpusReadyEvent trigger={}", corpusKey, trigger);
    }

    private Path knowledgeRoot() {
        return Path.of(properties.getKnowledgePath()).toAbsolutePath().normalize();
    }

    // ---- store 打开 ----

    private String fqn(String table) {
        return VectorStoreFactory.VECTOR_SCHEMA + "." + table;
    }

    private VectorStore openLiveVectorStore(EmbeddingModel embeddingModel, int dimensions) {
        return vectorStoreFactory.createStore(embeddingModel, liveTable, dimensions);
    }

    /** 同维写 live；换维写旁路 next（live 保持不动），并清空该语料 searcher 槽。 */
    private VectorOpenResult openForIngest(EmbeddingModel embeddingModel, int dimensions) {
        EmbeddingModel ingestModel = wrapForIngest(embeddingModel);
        Integer existing = readEmbeddingColumnDimensions(liveTable);
        boolean dimensionChanged = existing != null && existing != dimensions;
        dropOrphanSideTablesIfPresent();
        if (dimensionChanged) {
            log.warn("[{}] {}.{} embedding dimensions {} != model {}; building into {} then swap on success",
                    corpusKey, VectorStoreFactory.VECTOR_SCHEMA, liveTable, existing, dimensions, nextTable);
            searcher.setVectorStore(corpusKey, null);
            VectorStore store = vectorStoreFactory.createStore(ingestModel, nextTable, dimensions);
            return new VectorOpenResult(store, true);
        }
        if (existing == null) {
            log.info("[{}] vector table {}.{} missing; creating with dimensions={}",
                    corpusKey, VectorStoreFactory.VECTOR_SCHEMA, liveTable, dimensions);
        }
        VectorStore store = vectorStoreFactory.createStore(ingestModel, liveTable, dimensions);
        return new VectorOpenResult(store, false);
    }

    /** ingest 写入用失败退避包装；检索槽 {@link #openLiveVectorStore} 不走这里。 */
    EmbeddingModel wrapForIngest(EmbeddingModel embeddingModel) {
        RagProperties.Ingest ingest = properties.getIngest();
        return new IngestRetryEmbeddingModel(
                embeddingModel,
                ingest.getEmbedRetryMaxAttempts(),
                ingest.getEmbedRetryInitialExponent());
    }

    private record VectorOpenResult(VectorStore store, boolean dimensionChanged) {
    }

    // ---- 换维蓝绿（方案 A，promote 包单事务） ----

    /**
     * 换维成功提升（方案 A，无 hold 槽）：
     * <ol>
     *   <li>ALTER TABLE live → bak</li>
     *   <li>ALTER TABLE next → live</li>
     *   <li>DROP TABLE bak（连带删 bak 的索引，释放规范名 liveIndex）</li>
     *   <li>ALTER INDEX nextIndex → liveIndex（恢复规范名，否则下一轮建 next 撞名 / IF NOT EXISTS 静默无 HNSW）</li>
     * </ol>
     * 整个序列包进单事务；步骤均硬失败（不吞异常），提交后断言规范索引存在。
     * 中途失败自动回滚（live 原样保留、next 仍在，由 abandonNextTable 清理）。
     * store SQL 绑表名，须重新 open live 再注入 searcher。
     */
    private void promoteNextToLive(EmbeddingModel embeddingModel, int dimensions) {
        String expectedLiveIndex = liveIndex;
        transactionTemplate.execute(new TransactionCallbackWithoutResult() {
            @Override
            protected void doInTransactionWithoutResult(TransactionStatus status) {
                executePromoteSchemeADdl();
            }
        });
        if (!jdbcHelper.indexExists(VectorStoreFactory.VECTOR_SCHEMA, expectedLiveIndex)) {
            throw new IllegalStateException(
                    "[" + corpusKey + "] promote completed but canonical index missing: "
                            + VectorStoreFactory.VECTOR_SCHEMA + "." + expectedLiveIndex
                            + " (ANN would degrade without vector index)");
        }
        searcher.setVectorStore(corpusKey, openLiveVectorStore(embeddingModel, dimensions));
        log.info("[{}] promoted {} to {} (dimensions={}, index={})",
                corpusKey, fqn(nextTable), fqn(liveTable), dimensions, expectedLiveIndex);
    }

    /**
     * 方案 A DDL 序列（须在事务中调用）。包可见便于单测断言 helper 调用顺序。
     */
    void executePromoteSchemeADdl() {
        // 预清残留 bak：IF EXISTS 表不存在不抛；真失败原样抛出，不吞进软失败路径
        jdbcHelper.dropTableIfExistsOrThrow(fqn(bakTable));
        jdbcHelper.renameTable(VectorStoreFactory.VECTOR_SCHEMA, liveTable, bakTable);
        jdbcHelper.renameTable(VectorStoreFactory.VECTOR_SCHEMA, nextTable, liveTable);
        jdbcHelper.dropTable(fqn(bakTable));
        jdbcHelper.renameIndex(VectorStoreFactory.VECTOR_SCHEMA, nextIndex, liveIndex);
    }

    /** 换维失败：DROP 旁路 next；promote 已包事务回滚，此处兜底崩溃残留（live→bak 半改名时改回）。 */
    private void abandonNextTable() {
        try {
            jdbcHelper.dropTableIfExists(fqn(nextTable));
            if (!jdbcHelper.tableExists(VectorStoreFactory.VECTOR_SCHEMA, liveTable)
                    && jdbcHelper.tableExists(VectorStoreFactory.VECTOR_SCHEMA, bakTable)) {
                jdbcHelper.renameTable(VectorStoreFactory.VECTOR_SCHEMA, bakTable, liveTable);
            }
            log.info("[{}] abandoned side table {} after dimension-change failure; live retained",
                    corpusKey, fqn(nextTable));
        } catch (RuntimeException e) {
            log.error("[{}] failed to abandon next vector table: {}", corpusKey, e.getMessage());
        }
    }

    /**
     * 清理本语料残留旁路表，并尝试把非规范索引名改回 canonical。
     * 在 {@link #start()} 与每次 ingest 打开前调用，覆盖 meta 复用跳过重建的重启路径。
     */
    private void dropOrphanSideTablesIfPresent() {
        if (jdbcHelper.tableExists(VectorStoreFactory.VECTOR_SCHEMA, nextTable)) {
            log.warn("[{}] dropping orphan side table {}", corpusKey, fqn(nextTable));
            jdbcHelper.dropTableIfExists(fqn(nextTable));
        }
        if (jdbcHelper.tableExists(VectorStoreFactory.VECTOR_SCHEMA, bakTable)) {
            log.warn("[{}] dropping orphan backup table {}", corpusKey, fqn(bakTable));
            jdbcHelper.dropTableIfExists(fqn(bakTable));
        }
        // live 在、规范索引缺失、却残留 next 命名索引 → 上一轮 promote 未完成 rename 的残骸
        if (jdbcHelper.tableExists(VectorStoreFactory.VECTOR_SCHEMA, liveTable)
                && !jdbcHelper.indexExists(VectorStoreFactory.VECTOR_SCHEMA, liveIndex)
                && jdbcHelper.indexExists(VectorStoreFactory.VECTOR_SCHEMA, nextIndex)) {
            log.warn("[{}] recovering non-canonical index {}.{} -> {}",
                    corpusKey, VectorStoreFactory.VECTOR_SCHEMA, nextIndex, liveIndex);
            try {
                jdbcHelper.renameIndex(VectorStoreFactory.VECTOR_SCHEMA, nextIndex, liveIndex);
            } catch (RuntimeException e) {
                log.warn("[{}] failed to recover canonical index name: {}", corpusKey, e.getMessage());
            }
        }
    }

    private Integer readEmbeddingColumnDimensions(String tableName) {
        return jdbcHelper.readEmbeddingColumnDimensions(VectorStoreFactory.VECTOR_SCHEMA, tableName);
    }

    private boolean tableExists(String tableName) {
        return jdbcHelper.tableExists(VectorStoreFactory.VECTOR_SCHEMA, tableName);
    }

    // ---- ingest 批写与代际 ----

    private void addChunksInBatches(VectorStore store, List<Document> chunks) {
        if (chunks == null || chunks.isEmpty()) {
            return;
        }
        int batchSize = properties.getIngest().getEmbedBatchSize();
        int total = chunks.size();
        for (int from = 0; from < total; from += batchSize) {
            int to = Math.min(from + batchSize, total);
            List<Document> batch = new ArrayList<>(chunks.subList(from, to));
            store.add(batch);
            log.info("[{}] vector ingest progress: {}/{} chunks", corpusKey, to, total);
        }
    }

    /** 给本批语料打上重建代际标识（源文档级，splitter 会传播到各 chunk）。 */
    private static List<Document> tagRebuildGeneration(List<Document> docs, String gen) {
        List<Document> tagged = new ArrayList<>(docs.size());
        for (Document d : docs) {
            String text = d.getText();
            if (text == null || text.isBlank()) {
                continue;
            }
            Map<String, Object> metadata = new HashMap<>(d.getMetadata());
            metadata.put(REBUILD_ID_META, gen);
            tagged.add(new Document(text, metadata));
        }
        return tagged;
    }

    /** 重建成功后删除旧代际（含历史无标识行），保留当前 gen。 */
    private void deleteOtherGenerations(String keepGen) {
        try {
            int deleted = jdbcHelper.deleteOtherGenerations(fqn(liveTable), keepGen);
            log.info("[{}] removed {} old-generation vector rows (kept gen={})",
                    corpusKey, deleted, keepGen);
        } catch (RuntimeException e) {
            // 清理失败不阻断就绪：新代际已就位，旧代际残留只会带来少量重复，下次重建再清。
            log.warn("[{}] failed to remove old vector generations (duplicates may persist): {}",
                    corpusKey, e.getMessage());
        }
    }

    /** 重建失败后清理本代际的半成品写入，保留上一代际可用索引。 */
    private void deleteRebuildGeneration(String gen) {
        try {
            int deleted = jdbcHelper.deleteRebuildGeneration(fqn(liveTable), gen);
            if (deleted > 0) {
                log.info("[{}] removed {} partial rows of failed rebuild generation {}",
                        corpusKey, deleted, gen);
            }
        } catch (RuntimeException e) {
            log.warn("[{}] failed to clean failed rebuild generation {}: {}",
                    corpusKey, gen, e.getMessage());
        }
    }

    private boolean isIndexStale() {
        Optional<CorpusDefinition> definition = corpusRegistry.find(corpusKey);
        return definition.map(CorpusDefinition::indexStale).orElse(false);
    }

    /**
     * 启动时尝试 reopen 持久化向量；{@link #tryReopenFromPersistedMeta} 至多调用一次。
     */
    private StartupReuseMode attemptStartupReuse(VectorIndexSnapshot persisted, String hash, EmbeddingRuntime emb) {
        if (!canReopenPersistedVectors(persisted, emb)) {
            return StartupReuseMode.NONE;
        }
        if (!tryReopenFromPersistedMeta(persisted, emb)) {
            return StartupReuseMode.NONE;
        }
        if (!isIndexStale() && snapshotMatchesCorpusAndModel(persisted, hash, emb)) {
            return StartupReuseMode.EXACT;
        }
        return StartupReuseMode.STALE;
    }

    /**
     * meta 为 READY 且 embed 模型/维度与 live 表兼容时可 reopen（不要求 corpusHash 一致）。
     * 用于语料指纹漂移或 {@code indexStale=true} 时继续提供旧向量检索。
     */
    private boolean canReopenPersistedVectors(VectorIndexSnapshot meta, EmbeddingRuntime emb) {
        if (meta == null || emb == null) {
            return false;
        }
        if (meta.status() != VectorIndexStatus.READY) {
            return false;
        }
        if (emb.modelId() == null || !emb.modelId().equals(meta.embedModelId())) {
            return false;
        }
        if (!tableExists(liveTable)) {
            return false;
        }
        return persistedVectorTableCompatible(meta, emb);
    }

    /** meta/embed 维度与 live 表列宽是否仍与当前运行时一致（不含 corpusHash 比对）。 */
    private boolean persistedVectorTableCompatible(VectorIndexSnapshot meta, EmbeddingRuntime emb) {
        try {
            int dims = vectorStoreFactory.resolveEmbeddingDimensions(emb, corpusKey.metaKey());
            if (meta.embedDimensions() != null && meta.embedDimensions() != dims) {
                return false;
            }
            Integer tableDim = readEmbeddingColumnDimensions(liveTable);
            return tableDim == null || tableDim == dims;
        } catch (RuntimeException e) {
            log.warn("[{}] cannot resolve embedding dimensions for reuse check: {}", corpusKey, e.getMessage());
            return false;
        }
    }

    /**
     * 打开 live 向量表并写入内存态 {@code READY}；快照中的 {@code corpusHash} 保留 meta 值（可与当前磁盘指纹不一致）。
     *
     * @return reopen 成功为 {@code true}，失败不抛异常
     */
    private boolean tryReopenFromPersistedMeta(VectorIndexSnapshot persisted, EmbeddingRuntime emb) {
        if (persisted == null || emb == null) {
            return false;
        }
        try {
            int dims = vectorStoreFactory.resolveEmbeddingDimensions(emb, corpusKey.metaKey());
            searcher.setVectorStore(corpusKey, openLiveVectorStore(emb.embeddingModel(), dims));
            stateHolder.update(corpusKey, new VectorIndexSnapshot(
                    VectorIndexStatus.READY,
                    persisted.corpusHash(),
                    persisted.embedModelId(),
                    emb.name() == null ? "" : emb.name(),
                    dims,
                    persisted.message(),
                    System.currentTimeMillis()));
            return true;
        } catch (RuntimeException e) {
            log.warn("[{}] failed to reopen vector store from meta: {}", corpusKey, e.getMessage());
            return false;
        }
    }

    private void markCorpusContentStale() {
        Optional<CorpusDefinition> definition = corpusRegistry.find(corpusKey);
        if (definition.isEmpty()) {
            return;
        }
        CorpusDefinition existing = definition.get();
        if (existing.indexStale()) {
            return;
        }
        corpusRegistry.upsert(existing.withIndexStale(true));
    }

    private void markDegradedPending(String hash, EmbeddingRuntime emb) {
        stateHolder.update(corpusKey, new VectorIndexSnapshot(
                VectorIndexStatus.DEGRADED,
                hash,
                emb == null ? "" : emb.modelId(),
                emb == null ? "" : (emb.name() == null ? "" : emb.name()),
                emb == null ? null : emb.dimensions(),
                "vector pending",
                System.currentTimeMillis()));
    }

    /** 该语料子树的指纹：相对路径 + 大小 + 文件内容，等长改写也会变化。 */
    static String corpusHash(Path knowledgeRoot, String directoryName) {
        Path dir = knowledgeRoot.resolve(directoryName);
        if (!Files.isDirectory(dir)) {
            return "";
        }
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            try (Stream<Path> walk = Files.walk(dir)) {
                for (Path p : walk.filter(Files::isRegularFile).sorted().toList()) {
                    // 相对 knowledgeRoot，避免换机器 / 改挂载点导致指纹漂移误触发全量重建
                    String relative = knowledgeRoot.relativize(p).toString().replace('\\', '/');
                    // 与 CorpusFileStore 扫描一致：隐藏/临时文件不参与 ingest，也不应误触发 hash 漂移
                    if (CorpusFileStore.isHiddenOrTempRelativePath(relative)) {
                        continue;
                    }
                    md.update(relative.getBytes(StandardCharsets.UTF_8));
                    md.update(Long.toString(Files.size(p)).getBytes(StandardCharsets.UTF_8));
                    md.update(Files.readAllBytes(p));
                }
            }
            return HexFormat.of().formatHex(md.digest());
        } catch (Exception e) {
            // 不得退回时间戳哨兵：那会让每次启动 hash「变化」并叠加空语料清表风险
            throw new IllegalStateException(
                    "failed to hash corpus " + directoryName + " under " + dir + ": " + e.getMessage(), e);
        }
    }
}
