package cn.com.vastbase.vastcortex.rag.api;

import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;

import java.util.Map;

/**
 * 泛化检索请求。
 *
 * <p>{@link #topK()} 为 {@value #USE_CORPUS_DEFAULT} 时，由检索实现按
 * {@link cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDefinition#topK()}
 * 与 {@link cn.com.vastbase.vastcortex.rag.config.RagProperties} 解析；大于 0 时覆盖库级缺省。
 */
public record KnowledgeQuery(
        CorpusKey corpus,
        String text,
        Map<String, String> filters,
        int topK) {

    /** 使用语料库定义 / 全局缺省 topK。 */
    public static final int USE_CORPUS_DEFAULT = 0;

    public KnowledgeQuery(CorpusKey corpus, String text, Map<String, String> filters) {
        this(corpus, text, filters, USE_CORPUS_DEFAULT);
    }

    public KnowledgeQuery {
        if (filters == null) {
            filters = Map.of();
        } else {
            filters = Map.copyOf(filters);
        }
    }
}
