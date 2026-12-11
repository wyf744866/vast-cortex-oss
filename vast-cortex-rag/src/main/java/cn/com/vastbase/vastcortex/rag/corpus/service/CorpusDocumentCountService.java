package cn.com.vastbase.vastcortex.rag.corpus.service;

import cn.com.vastbase.vastcortex.rag.config.RagProperties;
import cn.com.vastbase.vastcortex.rag.corpus.registry.CorpusRegistry;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicyType;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDefinition;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import cn.com.vastbase.vastcortex.rag.corpus.store.CorpusFileStore;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Path;

/**
 * 维护 {@code rag_corpus_definition.document_count}：写路径增量对账、启动全量 reconcile。
 */
@Service
public class CorpusDocumentCountService {

    private final CorpusRegistry registry;
    private final CorpusFileStore fileStore;
    private final RagProperties properties;

    public CorpusDocumentCountService(
            CorpusRegistry registry,
            CorpusFileStore fileStore,
            RagProperties properties) {
        this.registry = registry;
        this.fileStore = fileStore;
        this.properties = properties;
    }

    public CorpusDefinition reconcile(CorpusKey key) {
        CorpusDefinition definition = registry.find(key).orElse(null);
        if (definition == null) {
            return null;
        }
        int count = countOnDisk(definition);
        if (count == definition.documentCount()) {
            return definition;
        }
        CorpusDefinition updated = definition.withDocumentCount(count);
        registry.upsert(updated);
        return updated;
    }

    public void reconcileAll() {
        for (CorpusDefinition definition : registry.listAll()) {
            reconcile(definition.key());
        }
    }

    private int countOnDisk(CorpusDefinition definition) {
        try {
            Path corpusDir = knowledgeRoot().resolve(definition.directoryName());
            ChunkPolicyType policy = definition.chunkPolicy().type();
            return fileStore.countFiles(corpusDir, policy);
        } catch (IOException e) {
            return definition.documentCount();
        }
    }

    private Path knowledgeRoot() {
        return Path.of(properties.getKnowledgePath()).toAbsolutePath().normalize();
    }
}
