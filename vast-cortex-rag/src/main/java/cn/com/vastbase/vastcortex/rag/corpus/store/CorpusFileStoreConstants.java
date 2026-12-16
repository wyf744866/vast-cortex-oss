package cn.com.vastbase.vastcortex.rag.corpus.store;

import java.util.Set;

/**
 * 语料文件存储可调参数（类常量，便于后续 {@code @Value} 配置化）。
 */
public final class CorpusFileStoreConstants {

    /**
     * GENERIC_TOKEN（MANAGED）允许的扩展名；须与 {@code DocumentParser} 注册表一致。
     */
    public static final Set<String> GENERIC_TOKEN_EXTENSIONS = Set.of(
            "pdf", "md", "markdown", "txt", "html", "htm", "csv", "docx",
            "jpg", "jpeg", "png", "webp");

    /** 单文件导入大小上限（字节）。 */
    public static final long IMPORT_MAX_FILE_SIZE_BYTES = 50L * 1024 * 1024;

    /** 单次导入（多文件或 zip 解压后合计）大小上限（字节）。 */
    public static final long IMPORT_MAX_TOTAL_BYTES = 200L * 1024 * 1024;

    /** 检索缺省 topK（库定义 topK=0 时使用）。 */
    public static final int DEFAULT_TOP_K = 5;

    /** zip 解压拷贝缓冲区大小（字节）。 */
    public static final int ZIP_COPY_BUFFER_BYTES = 8192;

    private CorpusFileStoreConstants() {
    }
}
