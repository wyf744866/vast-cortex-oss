package cn.com.vastbase.vastcortex.rag.corpus.service;

import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDefinition;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;

import java.util.List;
import java.util.Optional;

/**
 * 语料定义门面：表行 ↔ 领域 {@link CorpusDefinition} 转换与读写
 * （枚举持久化值、filter_keys_json 解析容错、表缺失容错均内聚于此，设计 D4「领域/表行分离」）。
 * API 与原 CorpusDefinitionRepository 同形。
 */
public interface CorpusDefinitionService {

    List<CorpusDefinition> findAll();

    boolean insertIfAbsent(CorpusDefinition definition);

    Optional<CorpusDefinition> findByKey(CorpusKey key);

    void upsert(CorpusDefinition definition);

    /** 新建 MANAGED 后写入创建者平台用户 id（空则忽略，保留插入时的种子回落）。 */
    void assignCreator(CorpusKey key, String createdBy);

    int countManaged();

    void delete(CorpusKey key);
}
