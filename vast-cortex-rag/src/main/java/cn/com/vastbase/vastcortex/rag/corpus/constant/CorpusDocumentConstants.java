package cn.com.vastbase.vastcortex.rag.corpus.constant;

/**
 * MANAGED 文件台账与解析产物相关常量。
 */
public final class CorpusDocumentConstants {

    /** 语料目录下解析产物隐藏目录名（被 {@code isHiddenOrTempRelativePath} 排除）。 */
    public static final String PARSED_DIR_NAME = ".parsed";

    /** 向量 metadata 中的文件标识键。 */
    public static final String FILE_ID_META = "file_id";

    /** 向量 metadata 中的代际键（与 BUNDLED rebuild_id 同名）。 */
    public static final String REBUILD_ID_META = "rebuild_id";

    /** 每库任务队列容量。 */
    public static final int MANAGED_QUEUE_CAPACITY = 256;

    /** 删除自建库时等待在途任务结束的秒数。 */
    public static final int MANAGED_CLOSE_AWAIT_SECONDS = 30;

    private CorpusDocumentConstants() {
    }

    public static String fileIdOf(Long documentId) {
        return String.valueOf(documentId);
    }

    /** 解析产物相对语料目录的路径：{@code .parsed/<relativePath>.txt}。 */
    public static String parsedRelativePath(String sourceRelativePath) {
        String normalized = sourceRelativePath.replace('\\', '/');
        return PARSED_DIR_NAME + "/" + normalized + ".txt";
    }
}
