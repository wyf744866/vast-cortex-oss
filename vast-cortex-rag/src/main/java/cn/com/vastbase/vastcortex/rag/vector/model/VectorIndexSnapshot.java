package cn.com.vastbase.vastcortex.rag.vector.model;

/**
 * 向量索引状态快照（检索门控 / 管理面组装共用）。
 */
public record VectorIndexSnapshot(
        VectorIndexStatus status,
        String corpusHash,
        String embedModelId,
        String embedModelName,
        Integer embedDimensions,
        String message,
        long updatedAtEpochMs) {

    private static final int CORPUS_HASH_SUMMARY_CHARS = 16;

    /** 兼容测试与 meta 加载（DB 仅存 modelId，展示名由 ingest 写入内存快照）。 */
    public VectorIndexSnapshot(VectorIndexStatus status,
                               String corpusHash,
                               String embedModelId,
                               Integer embedDimensions,
                               String message,
                               long updatedAtEpochMs) {
        this(status, corpusHash, embedModelId, "", embedDimensions, message, updatedAtEpochMs);
    }

    public VectorIndexSnapshot withEmbedModelName(String name) {
        String resolved = name == null ? "" : name;
        return new VectorIndexSnapshot(
                status, corpusHash, embedModelId, resolved, embedDimensions, message, updatedAtEpochMs);
    }

    /** 管理面展示用指纹摘要。 */
    public String corpusHashSummary() {
        if (corpusHash == null || corpusHash.isBlank()) {
            return "";
        }
        if (corpusHash.length() <= CORPUS_HASH_SUMMARY_CHARS) {
            return corpusHash;
        }
        return corpusHash.substring(0, CORPUS_HASH_SUMMARY_CHARS);
    }
}
