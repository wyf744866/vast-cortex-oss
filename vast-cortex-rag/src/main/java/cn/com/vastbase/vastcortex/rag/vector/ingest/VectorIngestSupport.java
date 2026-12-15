package cn.com.vastbase.vastcortex.rag.vector.ingest;

import cn.com.vastbase.vastcortex.rag.config.RagProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 向量写入共用能力：embedding 失败退避包装与分批写入。
 * BUNDLED {@link VectorCorpusLifecycle} 与 MANAGED {@link ManagedCorpusIndexer} 共用，行为保持不变。
 */
@Component
public class VectorIngestSupport {

    private static final Logger log = LoggerFactory.getLogger(VectorIngestSupport.class);

    private final RagProperties properties;

    public VectorIngestSupport(RagProperties properties) {
        this.properties = properties;
    }

    /** ingest 写入用失败退避包装；检索槽不走这里。 */
    public EmbeddingModel wrapForIngest(EmbeddingModel embeddingModel) {
        RagProperties.Ingest ingest = properties.getIngest();
        return new IngestRetryEmbeddingModel(
                embeddingModel,
                ingest.getEmbedRetryMaxAttempts(),
                ingest.getEmbedRetryInitialExponent());
    }

    public void addChunksInBatches(CorpusKeyLog context, VectorStore store, List<Document> chunks) {
        if (chunks == null || chunks.isEmpty()) {
            return;
        }
        int batchSize = properties.getIngest().getEmbedBatchSize();
        int total = chunks.size();
        for (int from = 0; from < total; from += batchSize) {
            int to = Math.min(from + batchSize, total);
            List<Document> batch = new ArrayList<>(chunks.subList(from, to));
            store.add(batch);
            log.info("[{}] vector ingest progress: {}/{} chunks", context.label(), to, total);
        }
    }

    /** 日志上下文：语料 key 或「语料/文件」。 */
    @FunctionalInterface
    public interface CorpusKeyLog {
        String label();
    }
}
