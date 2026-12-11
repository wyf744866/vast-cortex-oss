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
import cn.com.vastbase.vastcortex.rag.corpus.service.CorpusDocumentCountService;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDefinition;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import cn.com.vastbase.vastcortex.rag.corpus.bundled.BundledCorpusKeys;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusOrigin;
import cn.com.vastbase.vastcortex.rag.corpus.registry.CorpusRegistry;
import cn.com.vastbase.vastcortex.rag.corpus.constant.CorpusRegistryConstants;
import cn.com.vastbase.vastcortex.rag.corpus.service.CorpusDefinitionService;
import cn.com.vastbase.vastcortex.rag.corpus.service.ManagedCorpusProvisioner;
import cn.com.vastbase.vastcortex.rag.corpus.store.CorpusFileStore;
import cn.com.vastbase.vastcortex.rag.corpus.store.CorpusImportResult;
import cn.com.vastbase.vastcortex.rag.admin.model.RagCorpusDetailView;
import cn.com.vastbase.vastcortex.rag.admin.model.RagSearchResultView;
import cn.com.vastbase.vastcortex.rag.admin.service.RagCorpusAdminService;
import cn.com.vastbase.vastcortex.rag.vector.ingest.VectorIndexIngestor;
import cn.com.vastbase.vastcortex.rag.vector.model.VectorIndexSnapshot;
import cn.com.vastbase.vastcortex.rag.vector.support.VectorIndexStateHolder;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

@Service
public class RagCorpusAdminServiceImpl implements RagCorpusAdminService {

    private final CorpusRegistry corpusRegistry;
    private final CorpusDefinitionService definitionRepository;
    private final CorpusFileStore fileStore;
    private final ManagedCorpusProvisioner provisioner;
    private final VectorIndexIngestor vectorIndexIngestor;
    private final VectorIndexStateHolder stateHolder;
    private final KnowledgeRetrieve knowledgeRetrieve;
    private final DocumentParserRegistry parserRegistry;
    private final CorpusDocumentCountService documentCountService;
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
    public RagCorpusDetailView createManagedCorpus(
            String key,
            String displayName,
            String description,
            List<String> filterKeys,
            ChunkPolicy chunkPolicy,
            int topK,
            String createdBy) {
        CorpusKey corpusKey = CorpusKey.of(key);
        if (corpusRegistry.find(corpusKey).isPresent()) {
            throw new VastCortexConflictException("corpus already exists: " + corpusKey);
        }
        int managedCount = definitionRepository.countManaged();
        if (managedCount >= CorpusRegistryConstants.MANAGED_CORPUS_MAX_COUNT) {
            throw new VastCortexBadRequestException(
                    "managed corpus count exceeds max " + CorpusRegistryConstants.MANAGED_CORPUS_MAX_COUNT);
        }
        ChunkPolicy resolvedPolicy = chunkPolicy == null ? ChunkPolicy.of(ChunkPolicyType.GENERIC_TOKEN) : chunkPolicy;
        if (resolvedPolicy.type() != ChunkPolicyType.GENERIC_TOKEN) {
            throw new VastCortexBadRequestException("MANAGED corpus must use GENERIC_TOKEN chunk policy");
        }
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
            Boolean enabled) {
        CorpusDefinition existing = corpusRegistry.find(key)
                .orElseThrow(() -> new VastCortexNotFoundException("corpus not found: " + key));
        boolean indexStale = existing.indexStale();
        String newDisplayName = displayName == null ? existing.displayName() : requireDisplayName(displayName);
        String newDescription = description == null ? existing.description() : description;
        List<String> newFilterKeys = filterKeys == null ? existing.filterKeys() : normalizeFilterKeys(filterKeys);
        ChunkPolicy newPolicy = chunkPolicy == null ? existing.chunkPolicy() : chunkPolicy;
        boolean newEnabled = enabled == null ? existing.enabled() : enabled;
        if (!Objects.equals(existing.chunkPolicy(), newPolicy)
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
        try {
            fileStore.deleteCorpusDirectory(knowledgeRoot(), existing.directoryName());
        } catch (IOException e) {
            throw new VastCortexBadRequestException("failed to delete corpus directory: " + e.getMessage());
        }
        provisioner.dropVectorTables(key);
        vectorIndexIngestor.removeCorpusLifecycle(key);
        corpusRegistry.remove(key);
        stateHolder.remove(key);
    }

    @Override
    public CorpusImportResult importFile(
            CorpusKey key, String fileName, InputStream content, long contentLength) throws IOException {
        CorpusDefinition definition = requireDefinition(key);
        Path corpusDir = fileStore.ensureCorpusDirectory(knowledgeRoot(), definition.directoryName());
        CorpusImportResult result = fileStore.importFile(
                corpusDir, fileName, content, contentLength, definition.chunkPolicy().type());
        documentCountService.reconcile(key);
        return result;
    }

    @Override
    public CorpusImportResult importZip(CorpusKey key, InputStream zipStream) throws IOException {
        CorpusDefinition definition = requireDefinition(key);
        Path corpusDir = fileStore.ensureCorpusDirectory(knowledgeRoot(), definition.directoryName());
        CorpusImportResult result = fileStore.importZip(corpusDir, zipStream, definition.chunkPolicy().type());
        documentCountService.reconcile(key);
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
                definition.documentCount(),
                index,
                exactIndexError);
    }

    private Path knowledgeRoot() {
        return Path.of(properties.getKnowledgePath()).toAbsolutePath().normalize();
    }

    private static String requireDisplayName(String displayName) {
        if (displayName == null || displayName.isBlank()) {
            throw new VastCortexBadRequestException("displayName is required");
        }
        return displayName.trim();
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
