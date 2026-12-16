package cn.com.vastbase.vastcortex.rag.admin.service.impl;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexConflictException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexNotFoundException;
import cn.com.vastbase.vastcortex.rag.api.KnowledgeQuery;
import cn.com.vastbase.vastcortex.rag.api.KnowledgeRetrieve;
import cn.com.vastbase.vastcortex.rag.config.RagProperties;
import cn.com.vastbase.vastcortex.rag.corpus.ingest.parser.DocumentParserRegistry;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicy;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicyType;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPresetCatalog;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPresetEntry;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPresetId;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPresetSupport;
import cn.com.vastbase.vastcortex.rag.corpus.service.CorpusDocumentCountService;
import cn.com.vastbase.vastcortex.rag.corpus.service.CorpusDocumentLedgerService;
import cn.com.vastbase.vastcortex.rag.corpus.entity.CorpusDocumentRecord;
import cn.com.vastbase.vastcortex.rag.corpus.mapper.CorpusDocumentMapper;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDefinition;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDocumentStatus;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import cn.com.vastbase.vastcortex.rag.corpus.bundled.BundledCorpusKeys;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusOrigin;
import cn.com.vastbase.vastcortex.rag.corpus.registry.CorpusRegistry;
import cn.com.vastbase.vastcortex.rag.corpus.constant.CorpusRegistryConstants;
import cn.com.vastbase.vastcortex.rag.corpus.service.CorpusDefinitionService;
import cn.com.vastbase.vastcortex.rag.corpus.service.ManagedCorpusProvisioner;
import cn.com.vastbase.vastcortex.rag.corpus.store.CorpusFileStore;
import cn.com.vastbase.vastcortex.rag.corpus.store.CorpusImportResult;
import cn.com.vastbase.vastcortex.rag.admin.model.CorpusDocumentActionResult;
import cn.com.vastbase.vastcortex.rag.admin.model.CorpusDocumentPage;
import cn.com.vastbase.vastcortex.rag.admin.model.CorpusDocumentStats;
import cn.com.vastbase.vastcortex.rag.admin.model.CorpusDocumentView;
import cn.com.vastbase.vastcortex.rag.admin.model.RagCorpusDetailView;
import cn.com.vastbase.vastcortex.rag.admin.model.RagSearchResultView;
import cn.com.vastbase.vastcortex.rag.admin.service.RagCorpusAdminService;
import cn.com.vastbase.vastcortex.rag.vector.ingest.ManagedCorpusIndexer;
import cn.com.vastbase.vastcortex.rag.vector.ingest.VectorIndexIngestor;
import cn.com.vastbase.vastcortex.rag.vector.model.VectorIndexSnapshot;
import cn.com.vastbase.vastcortex.rag.vector.support.VectorIndexStateHolder;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

@Service
public class RagCorpusAdminServiceImpl implements RagCorpusAdminService {

    private static final int DOCUMENT_BATCH_MAX = 100;
    private static final DateTimeFormatter DOCUMENT_TIME_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault());

    private final CorpusRegistry corpusRegistry;
    private final CorpusDefinitionService definitionRepository;
    private final CorpusFileStore fileStore;
    private final ManagedCorpusProvisioner provisioner;
    private final VectorIndexIngestor vectorIndexIngestor;
    private final VectorIndexStateHolder stateHolder;
    private final KnowledgeRetrieve knowledgeRetrieve;
    private final DocumentParserRegistry parserRegistry;
    private final CorpusDocumentCountService documentCountService;
    private final CorpusDocumentLedgerService ledgerService;
    private final CorpusDocumentMapper documentMapper;
    private final RagProperties properties;

    public RagCorpusAdminServiceImpl(
            CorpusRegistry corpusRegistry,
            CorpusDefinitionService definitionRepository,
            CorpusFileStore fileStore,
            ManagedCorpusProvisioner provisioner,
            VectorIndexIngestor vectorIndexIngestor,
            VectorIndexStateHolder stateHolder,
            KnowledgeRetrieve knowledgeRetrieve,
            DocumentParserRegistry parserRegistry,
            CorpusDocumentCountService documentCountService,
            CorpusDocumentLedgerService ledgerService,
            CorpusDocumentMapper documentMapper,
            RagProperties properties) {
        this.corpusRegistry = corpusRegistry;
        this.definitionRepository = definitionRepository;
        this.fileStore = fileStore;
        this.provisioner = provisioner;
        this.vectorIndexIngestor = vectorIndexIngestor;
        this.stateHolder = stateHolder;
        this.knowledgeRetrieve = knowledgeRetrieve;
        this.parserRegistry = parserRegistry;
        this.documentCountService = documentCountService;
        this.ledgerService = ledgerService;
        this.documentMapper = documentMapper;
        this.properties = properties;
    }

    @Override
    public List<RagCorpusDetailView> listCorpora() {
        List<CorpusDefinition> definitions = corpusRegistry.listAll();
        List<RagCorpusDetailView> out = new ArrayList<>();
        for (CorpusDefinition definition : definitions) {
            out.add(toDetailView(definition));
        }
        return List.copyOf(out);
    }

    @Override
    public RagCorpusDetailView getCorpus(CorpusKey key) {
        CorpusDefinition definition = corpusRegistry.find(key)
                .orElseThrow(() -> new VastCortexNotFoundException("corpus not found: " + key));
        return toDetailView(definition);
    }

    @Override
    public List<ChunkPresetEntry> listChunkPresets() {
        return ChunkPresetCatalog.list();
    }

    @Override
    public RagCorpusDetailView createManagedCorpus(
            String key,
            String displayName,
            String description,
            List<String> filterKeys,
            ChunkPolicy chunkPolicy,
            int topK,
            String createdBy,
            String chunkPresetId) {
        CorpusKey corpusKey = CorpusKey.of(key);
        if (corpusRegistry.find(corpusKey).isPresent()) {
            throw new VastCortexConflictException("corpus already exists: " + corpusKey);
        }
        int managedCount = definitionRepository.countManaged();
        if (managedCount >= CorpusRegistryConstants.MANAGED_CORPUS_MAX_COUNT) {
            throw new VastCortexBadRequestException(
                    "managed corpus count exceeds max " + CorpusRegistryConstants.MANAGED_CORPUS_MAX_COUNT);
        }
        ChunkPolicy resolvedPolicy = managedPolicy(chunkPolicy, chunkPresetId);
        String directoryName = key.trim();
        Path knowledgeRoot = knowledgeRoot();
        try {
            fileStore.ensureCorpusDirectory(knowledgeRoot, directoryName);
        } catch (IOException e) {
            throw new VastCortexBadRequestException("failed to create corpus directory: " + e.getMessage());
        }
        CorpusDefinition definition = new CorpusDefinition(
                corpusKey,
                requireDisplayName(displayName),
                description == null ? "" : description,
                CorpusOrigin.MANAGED,
                directoryName,
                normalizeFilterKeys(filterKeys),
                resolvedPolicy,
                topK,
                0,
                true,
                false);
        corpusRegistry.upsert(definition);
        definitionRepository.assignCreator(corpusKey, createdBy);
        provisioner.provisionVectorTable(corpusKey);
        vectorIndexIngestor.ensureCorpusLifecycle(definition);
        return toDetailView(definition);
    }

    @Override
    public RagCorpusDetailView patchCorpus(
            CorpusKey key,
            String displayName,
            String description,
            List<String> filterKeys,
            ChunkPolicy chunkPolicy,
            Boolean enabled,
            String chunkPresetId) {
        CorpusDefinition existing = corpusRegistry.find(key)
                .orElseThrow(() -> new VastCortexNotFoundException("corpus not found: " + key));
        boolean indexStale = existing.indexStale();
        String newDisplayName = displayName == null ? existing.displayName() : requireDisplayName(displayName);
        String newDescription = description == null ? existing.description() : description;
        List<String> newFilterKeys = filterKeys == null ? existing.filterKeys() : normalizeFilterKeys(filterKeys);
        ChunkPolicy newPolicy = chunkPolicy == null ? existing.chunkPolicy() : chunkPolicy;
        newPolicy = applyManagedPreset(existing.origin(), newPolicy, chunkPresetId);
        boolean newEnabled = enabled == null ? existing.enabled() : enabled;
        // 只改分块预设不标 indexStale，也不改文件状态或向量；须再次入库才按新预设切块
        if (ChunkPresetSupport.changesIndexStructure(existing.chunkPolicy(), newPolicy)
                || !Objects.equals(existing.filterKeys(), newFilterKeys)) {
            indexStale = true;
        }
        CorpusDefinition updated = new CorpusDefinition(
                existing.key(),
                newDisplayName,
                newDescription,
                existing.origin(),
                existing.directoryName(),
                newFilterKeys,
                newPolicy,
                existing.topK(),
                existing.documentCount(),
                newEnabled,
                indexStale);
        corpusRegistry.upsert(updated);
        if (!newEnabled) {
            vectorIndexIngestor.removeCorpusLifecycle(key);
            stateHolder.remove(key);
        } else {
            vectorIndexIngestor.ensureCorpusLifecycle(updated);
        }
        return toDetailView(updated);
    }

    @Override
    public void deleteManagedCorpus(CorpusKey key) {
        CorpusDefinition existing = corpusRegistry.find(key)
                .orElseThrow(() -> new VastCortexNotFoundException("corpus not found: " + key));
        if (existing.origin() == CorpusOrigin.BUNDLED) {
            throw new VastCortexConflictException("cannot delete BUNDLED corpus: " + key);
        }
        // 先停队列并等待在途入库结束，再删表，避免 CREATE TABLE IF NOT EXISTS 把表建回来
        vectorIndexIngestor.removeCorpusLifecycle(key);
        provisioner.dropVectorTables(key);
        try {
            fileStore.deleteCorpusDirectory(knowledgeRoot(), existing.directoryName());
        } catch (IOException e) {
            throw new VastCortexBadRequestException("failed to delete corpus directory: " + e.getMessage());
        }
        ledgerService.deleteAllForCorpus(key);
        corpusRegistry.remove(key);
        stateHolder.remove(key);
    }

    @Override
    public CorpusImportResult importFile(
            CorpusKey key, String fileName, InputStream content, long contentLength) throws IOException {
        CorpusDefinition definition = requireDefinition(key);
        Path corpusDir = fileStore.ensureCorpusDirectory(knowledgeRoot(), definition.directoryName());
        if (definition.origin() == CorpusOrigin.MANAGED) {
            String relativePath = sanitizeImportFileName(fileName);
            ledgerService.findByPath(key, relativePath).ifPresent(row -> {
                if (CorpusDocumentLedgerService.isProcessing(row.getStatus())) {
                    throw new VastCortexConflictException(
                            "file is being processed, import rejected: " + relativePath);
                }
            });
        }
        CorpusImportResult result = fileStore.importFile(
                corpusDir, fileName, content, contentLength, definition.chunkPolicy().type());
        afterImport(definition, corpusDir, result);
        return result;
    }

    @Override
    public CorpusImportResult importZip(CorpusKey key, InputStream zipStream) throws IOException {
        CorpusDefinition definition = requireDefinition(key);
        Path corpusDir = fileStore.ensureCorpusDirectory(knowledgeRoot(), definition.directoryName());
        Set<String> busy = Set.of();
        if (definition.origin() == CorpusOrigin.MANAGED) {
            busy = busyRelativePaths(key);
        }
        CorpusImportResult result = fileStore.importZip(
                corpusDir, zipStream, definition.chunkPolicy().type(), busy);
        afterImport(definition, corpusDir, result);
        return result;
    }

    @Override
    public void requestRebuild(CorpusKey key, boolean force) {
        requireDefinition(key);
        vectorIndexIngestor.ensureCorpusLifecycle(corpusRegistry.find(key).orElseThrow());
        vectorIndexIngestor.requestRebuild(key, force);
    }

    @Override
    public RagSearchResultView search(CorpusKey corpus, String query, Map<String, String> filters, int topK) {
        if (query == null || query.isBlank()) {
            throw new VastCortexBadRequestException("query is required");
        }
        requireDefinition(corpus);
        boolean available = knowledgeRetrieve.isAvailable(corpus);
        Map<String, String> resolvedFilters = filters == null ? Map.of() : Map.copyOf(filters);
        KnowledgeQuery queryObj = new KnowledgeQuery(corpus, query, resolvedFilters, topK);
        return RagSearchResultView.fromHits(knowledgeRetrieve.searchHits(queryObj), available);
    }

    @Override
    public List<String> listParserExtensions() {
        return parserRegistry.supportedExtensions();
    }

    @Override
    public CorpusDocumentPage listDocuments(
            CorpusKey key, String status, String keyword, int page, int pageSize) {
        requireManagedCorpus(key);
        int resolvedPage = page < 1 ? 1 : page;
        int resolvedSize = pageSize < 1 ? 20 : Math.min(pageSize, 100);
        long offset = (long) (resolvedPage - 1) * resolvedSize;

        LambdaQueryWrapper<CorpusDocumentRecord> wrapper = documentQuery(key, status, keyword);
        Long total = documentMapper.selectCount(wrapper);
        long totalCount = total == null ? 0L : total;

        LambdaQueryWrapper<CorpusDocumentRecord> pageWrapper = documentQuery(key, status, keyword);
        pageWrapper.orderByAsc(CorpusDocumentRecord::getRelativePath)
                .last("LIMIT " + resolvedSize + " OFFSET " + offset);
        List<CorpusDocumentRecord> rows = documentMapper.selectList(pageWrapper);

        List<CorpusDocumentView> items = new ArrayList<>();
        for (CorpusDocumentRecord row : rows) {
            items.add(toDocumentView(row));
        }
        return new CorpusDocumentPage(
                items, totalCount, resolvedPage, resolvedSize, ledgerService.stats(key));
    }

    @Override
    public CorpusDocumentActionResult parseDocuments(CorpusKey key, List<String> ids) {
        CorpusDefinition definition = requireManagedCorpus(key);
        List<Long> parsedIds = parseDocumentIds(ids);
        Path corpusDir = corpusDir(definition);
        ManagedCorpusIndexer indexer = vectorIndexIngestor.managedIndexer();
        List<Long> accepted = new ArrayList<>();
        List<CorpusDocumentActionResult.SkippedItem> skipped = new ArrayList<>();
        for (Long id : parsedIds) {
            claimAndSubmitParse(key, corpusDir, indexer, id, false, accepted, skipped);
        }
        return new CorpusDocumentActionResult(accepted, skipped);
    }

    @Override
    public CorpusDocumentActionResult parsePending(CorpusKey key) {
        CorpusDefinition definition = requireManagedCorpus(key);
        reconcileManaged(definition);
        List<CorpusDocumentRecord> rows = ledgerService.listByStatus(key, CorpusDocumentStatus.UPLOADED);
        Path corpusDir = corpusDir(definition);
        ManagedCorpusIndexer indexer = vectorIndexIngestor.managedIndexer();
        List<Long> accepted = new ArrayList<>();
        List<CorpusDocumentActionResult.SkippedItem> skipped = new ArrayList<>();
        for (CorpusDocumentRecord row : rows) {
            claimAndSubmitParse(key, corpusDir, indexer, row.getId(), false, accepted, skipped);
        }
        return new CorpusDocumentActionResult(accepted, skipped);
    }

    @Override
    public CorpusDocumentActionResult indexDocuments(CorpusKey key, List<String> ids) {
        CorpusDefinition definition = requireManagedCorpus(key);
        vectorIndexIngestor.managedIndexer().requireCompatibleForIndex(key);
        List<Long> parsedIds = parseDocumentIds(ids);
        Path corpusDir = corpusDir(definition);
        ManagedCorpusIndexer indexer = vectorIndexIngestor.managedIndexer();
        List<Long> accepted = new ArrayList<>();
        List<CorpusDocumentActionResult.SkippedItem> skipped = new ArrayList<>();
        for (Long id : parsedIds) {
            claimAndSubmitIndex(key, corpusDir, indexer, id, accepted, skipped);
        }
        return new CorpusDocumentActionResult(accepted, skipped);
    }

    @Override
    public CorpusDocumentActionResult indexPending(CorpusKey key) {
        CorpusDefinition definition = requireManagedCorpus(key);
        vectorIndexIngestor.managedIndexer().requireCompatibleForIndex(key);
        reconcileManaged(definition);
        List<CorpusDocumentRecord> rows = ledgerService.listByStatus(key, CorpusDocumentStatus.PARSED);
        Path corpusDir = corpusDir(definition);
        ManagedCorpusIndexer indexer = vectorIndexIngestor.managedIndexer();
        List<Long> accepted = new ArrayList<>();
        List<CorpusDocumentActionResult.SkippedItem> skipped = new ArrayList<>();
        for (CorpusDocumentRecord row : rows) {
            claimAndSubmitIndex(key, corpusDir, indexer, row.getId(), accepted, skipped);
        }
        return new CorpusDocumentActionResult(accepted, skipped);
    }

    @Override
    public CorpusDocumentActionResult reindexAll(CorpusKey key) {
        CorpusDefinition definition = requireManagedCorpus(key);
        ManagedCorpusIndexer indexer = vectorIndexIngestor.managedIndexer();
        indexer.requireEmbeddingAvailable();
        boolean wasStale = definition.indexStale();
        // 先入队；队列满抛 409 时不清除 indexStale
        indexer.submitReindexAll(definition, corpusDir(definition));
        if (wasStale) {
            corpusRegistry.upsert(definition.withIndexStale(false));
        }
        return new CorpusDocumentActionResult(List.of(), List.of());
    }

    @Override
    public CorpusDocumentActionResult reparse(CorpusKey key, String documentId) {
        CorpusDefinition definition = requireManagedCorpus(key);
        Long id = parseDocumentId(documentId);
        Path corpusDir = corpusDir(definition);
        ManagedCorpusIndexer indexer = vectorIndexIngestor.managedIndexer();
        List<Long> accepted = new ArrayList<>();
        List<CorpusDocumentActionResult.SkippedItem> skipped = new ArrayList<>();
        claimAndSubmitParse(key, corpusDir, indexer, id, true, accepted, skipped);
        if (accepted.isEmpty()) {
            throw new VastCortexConflictException(
                    "cannot reparse document in current status: id=" + documentId);
        }
        return new CorpusDocumentActionResult(accepted, skipped);
    }

    @Override
    public void deleteDocument(CorpusKey key, String documentId) {
        requireManagedCorpus(key);
        Long id = parseDocumentId(documentId);
        CorpusDocumentRecord row = ledgerService.findById(id)
                .filter(r -> key.value().equals(r.getCorpusKey()))
                .orElseThrow(() -> new VastCortexNotFoundException("document not found: " + documentId));
        if (CorpusDocumentLedgerService.isProcessing(row.getStatus())) {
            throw new VastCortexConflictException("document is being processed: id=" + documentId);
        }
        CorpusDefinition definition = requireDefinition(key);
        Path corpusDir = corpusDir(definition);
        try {
            fileStore.deleteFile(corpusDir, row.getRelativePath());
            ledgerService.deleteParsedArtifact(corpusDir, row);
        } catch (IOException e) {
            throw new VastCortexBadRequestException("failed to delete file: " + e.getMessage());
        }
        deleteLedgerAndVectors(key, row);
        documentCountService.reconcile(key);
        vectorIndexIngestor.managedIndexer().refreshLibraryStatus(key);
    }

    @Transactional
    void deleteLedgerAndVectors(CorpusKey key, CorpusDocumentRecord row) {
        ledgerService.deleteVectorsForFile(key, row.getId());
        ledgerService.deleteRow(row);
    }

    private CorpusDefinition requireDefinition(CorpusKey key) {
        return corpusRegistry.find(key)
                .orElseThrow(() -> new VastCortexNotFoundException("corpus not found: " + key));
    }

    private RagCorpusDetailView toDetailView(CorpusDefinition definition) {
        VectorIndexSnapshot index = stateHolder.snapshot(definition.key());
        String exactIndexError = "";
        if (BundledCorpusKeys.RULE.equals(definition.key())) {
            Optional<String> err = vectorIndexIngestor.exactIndexLoadError();
            if (err.isPresent()) {
                exactIndexError = err.get();
            }
        }
        int documentCount;
        CorpusDocumentStats documentStats;
        if (definition.origin() == CorpusOrigin.MANAGED) {
            documentCount = ledgerService.countDocuments(definition.key());
            documentStats = ledgerService.stats(definition.key());
        } else {
            documentCount = definition.documentCount();
            documentStats = CorpusDocumentStats.empty();
        }
        return new RagCorpusDetailView(
                definition.key().value(),
                definition.displayName(),
                definition.description(),
                definition.origin(),
                definition.directoryName(),
                definition.filterKeys(),
                definition.chunkPolicy(),
                definition.topK(),
                definition.enabled(),
                definition.indexStale(),
                documentCount,
                index,
                exactIndexError,
                documentStats);
    }

    private Path knowledgeRoot() {
        return Path.of(properties.getKnowledgePath()).toAbsolutePath().normalize();
    }

    private static ChunkPolicy managedPolicy(ChunkPolicy chunkPolicy, String chunkPresetId) {
        ChunkPolicy resolved = chunkPolicy == null ? ChunkPolicy.of(ChunkPolicyType.GENERIC_TOKEN) : chunkPolicy;
        ChunkPresetId preset = (chunkPresetId == null || chunkPresetId.isBlank())
                ? ChunkPresetId.GENERAL
                : ChunkPresetSupport.requireValid(chunkPresetId);
        return withChunkPreset(resolved, preset);
    }

    /** BUNDLED 忽略产品预设；MANAGED 写入 params，类型保持 GENERIC_TOKEN。 */
    private static ChunkPolicy applyManagedPreset(
            CorpusOrigin origin, ChunkPolicy policy, String chunkPresetId) {
        if (origin != CorpusOrigin.MANAGED || chunkPresetId == null || chunkPresetId.isBlank()) {
            return policy;
        }
        return withChunkPreset(policy, ChunkPresetSupport.requireValid(chunkPresetId));
    }

    private static ChunkPolicy withChunkPreset(ChunkPolicy policy, ChunkPresetId preset) {
        if (policy.type() != ChunkPolicyType.GENERIC_TOKEN) {
            throw new VastCortexBadRequestException("MANAGED corpus must use GENERIC_TOKEN chunk policy");
        }
        return new ChunkPolicy(
                ChunkPolicyType.GENERIC_TOKEN, ChunkPresetSupport.write(policy.paramsJson(), preset));
    }

    private static String requireDisplayName(String displayName) {
        if (displayName == null || displayName.isBlank()) {
            throw new VastCortexBadRequestException("displayName is required");
        }
        return displayName.trim();
    }

    private CorpusDefinition requireManagedCorpus(CorpusKey key) {
        CorpusDefinition definition = requireDefinition(key);
        if (definition.origin() == CorpusOrigin.BUNDLED) {
            throw new VastCortexConflictException(
                    "BUNDLED corpus does not support document operations: " + key);
        }
        vectorIndexIngestor.ensureCorpusLifecycle(definition);
        return definition;
    }

    private void afterImport(CorpusDefinition definition, Path corpusDir, CorpusImportResult result)
            throws IOException {
        if (definition.origin() == CorpusOrigin.MANAGED) {
            for (String relativePath : result.imported()) {
                ledgerService.registerOrRefreshAfterImport(definition.key(), corpusDir, relativePath, null);
            }
            // 覆盖导入可能删向量；回写 documentCount 供全局索引聚合
            documentCountService.reconcile(definition.key());
            vectorIndexIngestor.managedIndexer().refreshLibraryStatus(definition.key());
            return;
        }
        documentCountService.reconcile(definition.key());
    }

    private Set<String> busyRelativePaths(CorpusKey key) {
        Set<String> busy = new HashSet<>();
        for (CorpusDocumentRecord row : ledgerService.listByCorpus(key)) {
            if (CorpusDocumentLedgerService.isProcessing(row.getStatus())) {
                busy.add(row.getRelativePath());
            }
        }
        return busy;
    }

    private void reconcileManaged(CorpusDefinition definition) {
        try {
            ledgerService.reconcile(definition, corpusDir(definition), null);
        } catch (IOException e) {
            throw new VastCortexBadRequestException("reconcile failed: " + e.getMessage());
        }
    }

    private Path corpusDir(CorpusDefinition definition) {
        try {
            return fileStore.ensureCorpusDirectory(knowledgeRoot(), definition.directoryName());
        } catch (IOException e) {
            throw new VastCortexBadRequestException("corpus directory unavailable: " + e.getMessage());
        }
    }

    private LambdaQueryWrapper<CorpusDocumentRecord> documentQuery(
            CorpusKey key, String status, String keyword) {
        LambdaQueryWrapper<CorpusDocumentRecord> wrapper = new LambdaQueryWrapper<CorpusDocumentRecord>()
                .eq(CorpusDocumentRecord::getCorpusKey, key.value());
        if (status != null && !status.isBlank()) {
            wrapper.eq(CorpusDocumentRecord::getStatus, status.trim());
        }
        if (keyword != null && !keyword.isBlank()) {
            wrapper.like(CorpusDocumentRecord::getRelativePath, keyword.trim());
        }
        return wrapper;
    }

    private CorpusDocumentView toDocumentView(CorpusDocumentRecord row) {
        return new CorpusDocumentView(
                String.valueOf(row.getId()),
                row.getCorpusKey(),
                row.getRelativePath(),
                row.getFileSize(),
                row.getContentHash(),
                row.getStatus(),
                row.getErrorMessage(),
                row.getParsedPath(),
                row.getChunkCount(),
                row.getCreatedBy(),
                formatInstant(row.getUploadedAt()),
                formatInstant(row.getParsedAt()),
                formatInstant(row.getIndexedAt()),
                formatInstant(row.getUpdatedAt()));
    }

    private static String formatInstant(Instant instant) {
        return instant == null ? null : DOCUMENT_TIME_FORMAT.format(instant);
    }

    private List<Long> parseDocumentIds(List<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        if (ids.size() > DOCUMENT_BATCH_MAX) {
            throw new VastCortexBadRequestException(
                    "batch size exceeds max " + DOCUMENT_BATCH_MAX);
        }
        List<Long> out = new ArrayList<>();
        for (String raw : ids) {
            out.add(parseDocumentId(raw));
        }
        return out;
    }

    private static Long parseDocumentId(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new VastCortexBadRequestException("document id is required");
        }
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException e) {
            throw new VastCortexBadRequestException("invalid document id: " + raw);
        }
    }

    private void claimAndSubmitParse(
            CorpusKey key,
            Path corpusDir,
            ManagedCorpusIndexer indexer,
            Long id,
            boolean reparse,
            List<Long> accepted,
            List<CorpusDocumentActionResult.SkippedItem> skipped) {
        Optional<CorpusDocumentRecord> optional = ledgerService.findById(id);
        if (optional.isEmpty() || !key.value().equals(optional.get().getCorpusKey())) {
            skipped.add(new CorpusDocumentActionResult.SkippedItem(id, "not found"));
            return;
        }
        CorpusDocumentRecord row = optional.get();
        String previousStatus = row.getStatus();
        Collection<CorpusDocumentStatus> from = reparse
                ? CorpusDocumentStatus.REPARSE_FROM
                : CorpusDocumentStatus.PARSE_FROM;
        if (!ledgerService.claimStatus(id, from, CorpusDocumentStatus.PARSING)) {
            skipped.add(new CorpusDocumentActionResult.SkippedItem(id, "status not eligible: " + previousStatus));
            return;
        }
        try {
            indexer.submitParse(key, corpusDir, id, reparse);
            accepted.add(id);
        } catch (VastCortexConflictException e) {
            revertClaim(id, previousStatus);
            skipped.add(new CorpusDocumentActionResult.SkippedItem(id, e.getMessage()));
        }
    }

    private void claimAndSubmitIndex(
            CorpusKey key,
            Path corpusDir,
            ManagedCorpusIndexer indexer,
            Long id,
            List<Long> accepted,
            List<CorpusDocumentActionResult.SkippedItem> skipped) {
        Optional<CorpusDocumentRecord> optional = ledgerService.findById(id);
        if (optional.isEmpty() || !key.value().equals(optional.get().getCorpusKey())) {
            skipped.add(new CorpusDocumentActionResult.SkippedItem(id, "not found"));
            return;
        }
        CorpusDocumentRecord row = optional.get();
        String previousStatus = row.getStatus();
        if (!ledgerService.claimStatus(id, CorpusDocumentStatus.INDEX_FROM, CorpusDocumentStatus.INDEXING)) {
            skipped.add(new CorpusDocumentActionResult.SkippedItem(id, "status not eligible: " + previousStatus));
            return;
        }
        try {
            indexer.submitIndex(key, corpusDir, id);
            accepted.add(id);
        } catch (VastCortexConflictException e) {
            revertClaim(id, previousStatus);
            skipped.add(new CorpusDocumentActionResult.SkippedItem(id, e.getMessage()));
        }
    }

    private void revertClaim(Long id, String previousStatus) {
        if (previousStatus == null || previousStatus.isBlank()) {
            return;
        }
        try {
            CorpusDocumentStatus status = CorpusDocumentStatus.valueOf(previousStatus);
            ledgerService.claimStatus(id, List.of(CorpusDocumentStatus.PARSING, CorpusDocumentStatus.INDEXING), status);
        } catch (IllegalArgumentException ignored) {
            // keep PARSING/INDEXING if revert fails
        }
    }

    private static String sanitizeImportFileName(String originalFileName) {
        if (originalFileName == null || originalFileName.isBlank()) {
            return "upload.bin";
        }
        return Path.of(originalFileName).getFileName().toString();
    }

    private static List<String> normalizeFilterKeys(List<String> filterKeys) {
        if (filterKeys == null || filterKeys.isEmpty()) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (String key : filterKeys) {
            if (key == null || key.isBlank()) {
                continue;
            }
            out.add(key.trim());
        }
        return List.copyOf(out);
    }
}
