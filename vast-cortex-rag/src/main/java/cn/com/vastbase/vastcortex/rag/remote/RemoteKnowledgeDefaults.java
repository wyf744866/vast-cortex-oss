package cn.com.vastbase.vastcortex.rag.remote;

import java.time.Duration;

/**
 * 远程知识检索 / 列数据集的缺省值与上限。后续可转 {@code @Value}。
 */
public final class RemoteKnowledgeDefaults {

    public static final int RETRIEVAL_TOP_K_DEFAULT = 8;
    public static final int RETRIEVAL_TOP_K_MAX = 50;

    public static final double SIMILARITY_THRESHOLD_DEFAULT = 0.2;

    public static final int RESULT_MAX_CHARS_DEFAULT = 800;
    public static final int RESULT_MAX_CHARS_MAX = 4000;

    public static final int DATASET_PAGE_SIZE_DEFAULT = 20;
    public static final int DATASET_PAGE_SIZE_MAX = 100;

    /** 管理面试搜单次最多指定的数据集数。 */
    public static final int TRIAL_SEARCH_MAX_DATASETS = 16;

    public static final Duration RETRIEVAL_TIMEOUT = Duration.ofSeconds(30);
    public static final Duration DATASET_LIST_TIMEOUT = Duration.ofSeconds(20);

    private RemoteKnowledgeDefaults() {
    }
}
