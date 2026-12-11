package cn.com.vastbase.vastcortex.rag.vector.service;

import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import cn.com.vastbase.vastcortex.rag.vector.model.VectorIndexSnapshot;
import cn.com.vastbase.vastcortex.rag.vector.model.VectorIndexStatus;

/**
 * 向量索引元数据门面：{@code rag_index_meta} 表行 ↔ 内存快照 {@link VectorIndexSnapshot} 转换与读写。
 * 表缺失容错（load 返 null / persist 静默 warn）与原 Repository 一致。API 同形。
 */
public interface VectorIndexMetaService {

    VectorIndexSnapshot load(CorpusKey corpusKey);

    void persist(CorpusKey corpusKey, VectorIndexStatus status, String hash,
                 String modelId, Integer dim, String message);
}
