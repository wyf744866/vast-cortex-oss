package cn.com.vastbase.vastcortex.rag.admin.model;

import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicy;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusOrigin;
import cn.com.vastbase.vastcortex.rag.vector.model.VectorIndexSnapshot;

import java.util.List;

/**
 * 场景知识库管理面视图（单条）。
 */
public record RagCorpusDetailView(
        String key,
        String displayName,
        String description,
        CorpusOrigin origin,
        String directoryName,
        List<String> filterKeys,
        ChunkPolicy chunkPolicy,
        int topK,
        boolean enabled,
        boolean indexStale,
        int documentCount,
        VectorIndexSnapshot index,
        String exactIndexError,
        CorpusDocumentStats documentStats) {

    /** 兼容未带 documentStats 的调用。 */
    public RagCorpusDetailView(
            String key,
            String displayName,
            String description,
            CorpusOrigin origin,
            String directoryName,
            List<String> filterKeys,
            ChunkPolicy chunkPolicy,
            int topK,
            boolean enabled,
            boolean indexStale,
            int documentCount,
            VectorIndexSnapshot index,
            String exactIndexError) {
        this(key, displayName, description, origin, directoryName, filterKeys, chunkPolicy,
                topK, enabled, indexStale, documentCount, index, exactIndexError,
                CorpusDocumentStats.empty());
    }
}
