package cn.com.vastbase.vastcortex.rag.corpus.ingest.preset;

/**
 * 分块预设的长度与相似度常量。
 */
public final class ChunkPresetLimits {

    /** 单块字符上限；过长再切。 */
    public static final int MAX_CHUNK_CHARS = 2000;

    /** separator：遇到该分隔符必切，短块不合并。 */
    public static final String SEPARATOR_DELIMITER = "\n\n";

    /** semantic：相邻段落余弦相似度不低于该值才合并。 */
    public static final double SEMANTIC_MERGE_MIN_COSINE = 0.8d;

    private ChunkPresetLimits() {
    }
}
