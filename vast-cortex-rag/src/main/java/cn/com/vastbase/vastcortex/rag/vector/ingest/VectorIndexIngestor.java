package cn.com.vastbase.vastcortex.rag.vector.ingest;

import cn.com.vastbase.vastcortex.common.exception.VastCortexRagException;
import cn.com.vastbase.vastcortex.llm.gateway.embedding.EmbeddingGateway;
import cn.com.vastbase.vastcortex.rag.config.RagProperties;
import cn.com.vastbase.vastcortex.rag.corpus.ingest.CorpusIngestPipeline;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDefinition;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import cn.com.vastbase.vastcortex.rag.corpus.bundled.BundledCorpusKeys;
import cn.com.vastbase.vastcortex.rag.corpus.registry.CorpusRegistry;
import cn.com.vastbase.vastcortex.rag.corpus.bundled.rule.RuleExactIndex;
import cn.com.vastbase.vastcortex.rag.vector.service.VectorIndexMetaService;
import cn.com.vastbase.vastcortex.rag.vector.support.VectorIndexStateHolder;
import cn.com.vastbase.vastcortex.rag.vector.support.VectorStoreJdbcHelper;
import cn.com.vastbase.vastcortex.rag.vector.search.VectorStoreSearcher;
import cn.com.vastbase.vastcortex.rag.vector.store.VectorStoreFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 向量索引协调器：按 {@link CorpusRegistry#listEnabled()} 动态构建各 {@link VectorCorpusLifecycle}。
 * 须在 {@link cn.com.vastbase.vastcortex.rag.corpus.service.BundledCorpusProvider} 之后启动。
 */
@Component
@Order(60)
public class VectorIndexIngestor implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(VectorIndexIngestor.class);

    private final RagProperties properties;
    private final RuleExactIndex exactIndex;
    private final CorpusRegistry corpusRegistry;
    private final VectorCorpusLifecycleDeps deps;
    private final Map<CorpusKey, VectorCorpusLifecycle> indices = new HashMap<>();
    private final AtomicReference<String> exactIndexLoadError = new AtomicReference<>();

    public VectorIndexIngestor(RagProperties properties,
                               RuleExactIndex exactIndex,
                               CorpusRegistry corpusRegistry,
                               CorpusIngestPipeline documentChunker,
                               EmbeddingGateway embeddingGateway,
                               VectorStoreJdbcHelper jdbcHelper,
                               VectorStoreFactory vectorStoreFactory,
                               VectorStoreSearcher searcher,
                               VectorIndexMetaService metaRepository,
                               VectorIndexStateHolder stateHolder,
                               ApplicationEventPublisher eventPublisher) {
        this.properties = properties;
        this.exactIndex = exactIndex;
        this.corpusRegistry = corpusRegistry;
        this.deps = new VectorCorpusLifecycleDeps(
                embeddingGateway,
                metaRepository,
                searcher,
                stateHolder,
                properties,
                jdbcHelper,
                vectorStoreFactory,
                eventPublisher,
                documentChunker,
                corpusRegistry,
                this::onCorpusRebuildSuccess);
    }

    @Override
    public void run(ApplicationArguments args) {
        syncLifecyclesFromRegistry();
        start();
    }

    public void start() {
        if (properties.getVector().getBackend() == null) {
            throw new IllegalStateException(
                    "vast-cortex.rag.vector.backend is required (pgvector|vastbase); missing configuration");
        }
        Path root = Path.of(properties.getKnowledgePath()).toAbsolutePath().normalize();
        Path rulesDir = root.resolve(BundledCorpusKeys.RULE_DIRECTORY);
        try {
            exactIndex.loadFrom(rulesDir);
            exactIndexLoadError.set(null);
            log.info("RAG exact rule index loaded: {} keys from {}", exactIndex.size(), rulesDir);
        } catch (IOException e) {
            String msg = "Failed to load convert-rule exact index from " + rulesDir + ": " + e.getMessage();
            exactIndexLoadError.set(msg);
            log.error(msg, e);
        }
        for (VectorCorpusLifecycle index : indices.values()) {
            index.start();
        }
    }

    public synchronized void syncLifecyclesFromRegistry() {
        List<CorpusDefinition> enabled = corpusRegistry.listEnabled();
        for (CorpusDefinition definition : enabled) {
            CorpusKey key = definition.key();
            if (indices.containsKey(key)) {
                continue;
            }
            deps.stateHolder().ensureRegistered(key);
            indices.put(key, new VectorCorpusLifecycle(key, definition.directoryName(), deps));
        }
    }

    public synchronized void ensureCorpusLifecycle(CorpusDefinition definition) {
        if (definition == null || !definition.enabled()) {
            return;
        }
        syncLifecyclesFromRegistry();
    }

    public synchronized void removeCorpusLifecycle(CorpusKey key) {
        VectorCorpusLifecycle lifecycle = indices.remove(key);
        if (lifecycle != null) {
            lifecycle.close();
        }
        deps.searcher().removeCorpus(key);
    }

    private void onCorpusRebuildSuccess(CorpusKey key) {
        corpusRegistry.find(key).ifPresent(definition -> {
            if (definition.indexStale()) {
                corpusRegistry.upsert(definition.withIndexStale(false));
            }
        });
        if (!BundledCorpusKeys.RULE.equals(key)) {
            return;
        }
        Path root = Path.of(properties.getKnowledgePath()).toAbsolutePath().normalize();
        Path rulesDir = root.resolve(BundledCorpusKeys.RULE_DIRECTORY);
        try {
            exactIndex.loadFrom(rulesDir);
            exactIndexLoadError.set(null);
            log.info("Rule exact index reloaded after rebuild: {} keys from {}", exactIndex.size(), rulesDir);
        } catch (IOException e) {
            String msg = "Failed to reload convert-rule exact index from " + rulesDir + ": " + e.getMessage();
            exactIndexLoadError.set(msg);
            log.error(msg, e);
        }
    }

    public Optional<String> exactIndexLoadError() {
        return Optional.ofNullable(exactIndexLoadError.get());
    }

    public void requestRebuild(CorpusKey corpusKey, boolean force) {
        VectorCorpusLifecycle index = indices.get(corpusKey);
        if (index == null) {
            throw new VastCortexRagException("No VectorCorpusLifecycle for corpusKey=" + corpusKey);
        }
        index.validateRebuildRequest(force);
        index.requestRebuild(force);
    }

    public Set<CorpusKey> registeredCorpora() {
        return Set.copyOf(indices.keySet());
    }
}
