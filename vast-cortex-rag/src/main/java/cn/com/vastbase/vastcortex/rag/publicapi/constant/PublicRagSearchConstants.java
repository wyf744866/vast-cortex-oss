package cn.com.vastbase.vastcortex.rag.publicapi.constant;

/**
 * 业务 Key 对外检索常量。
 */
public final class PublicRagSearchConstants {

    /** 对外检索 topK 服务端上限。 */
    public static final int PUBLIC_RAG_SEARCH_TOP_K_MAX = 50;

    /** 范围外语料统一 404 文案，不区分不存在 / 禁用 / BUNDLED。 */
    public static final String CORPUS_NOT_FOUND_MESSAGE = "corpus not found";

    private PublicRagSearchConstants() {
    }
}
