package cn.com.vastbase.vastcortex.rag.corpus.model;

import java.util.List;
import java.util.Objects;

/**
 * 场景知识库定义（{@code rag_corpus_definition} 注册表一行）。
 *
 * @param key            场景库标识，对齐向量表 {@code rag_vector_store_{key}} 与 {@code rag_index_meta.id}
 * @param displayName    管理面展示名
 * @param description    管理面 / Agent 工具描述来源
 * @param origin         {@code BUNDLED} 随包交付不可删；{@code MANAGED} 运行期创建可删
 * @param directoryName  相对 {@code vast-cortex.rag.knowledge-path} 的语料子目录
 * @param filterKeys     该库检索支持的 metadata 维度名（如 {@code source_db}、{@code target_version}），非当前 filter 值
 * @param chunkPolicy    切块策略；变更后须 rebuild，并置 {@code indexStale=true}
 * @param topK           库级默认检索条数上限（0 表示走全局缺省）
 * @param documentCount  可 ingest 语料文件数（按切块策略扩展名 + reconcile 维护），非向量块数
 * @param enabled        为 false 时不 ingest、不参与 Agent 工具注册
 * @param indexStale     注册表侧：{@code chunkPolicy}/{@code filterKeys} 已变、语料指纹与
 *                       {@code rag_index_meta} 不一致、或系统 Embedding 已换绑但旧向量仍可 reopen；
 *                       须 rebuild 后清除
 */
public record CorpusDefinition(
        CorpusKey key,
        String displayName,
        String description,
        CorpusOrigin origin,
        String directoryName,
        List<String> filterKeys,
        ChunkPolicy chunkPolicy,
        int topK,
        int documentCount,
        boolean enabled,
        boolean indexStale) {

    public CorpusDefinition {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(displayName, "displayName");
        Objects.requireNonNull(origin, "origin");
        Objects.requireNonNull(directoryName, "directoryName");
        Objects.requireNonNull(chunkPolicy, "chunkPolicy");
        if (filterKeys == null) {
            filterKeys = List.of();
        } else {
            filterKeys = List.copyOf(filterKeys);
        }
    }

    public CorpusDefinition withIndexStale(boolean stale) {
        return new CorpusDefinition(
                key,
                displayName,
                description,
                origin,
                directoryName,
                filterKeys,
                chunkPolicy,
                topK,
                documentCount,
                enabled,
                stale);
    }

    public CorpusDefinition withDocumentCount(int count) {
        return new CorpusDefinition(
                key,
                displayName,
                description,
                origin,
                directoryName,
                filterKeys,
                chunkPolicy,
                topK,
                count,
                enabled,
                indexStale);
    }
}
