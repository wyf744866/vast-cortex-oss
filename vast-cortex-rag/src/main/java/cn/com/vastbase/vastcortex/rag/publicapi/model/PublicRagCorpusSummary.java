package cn.com.vastbase.vastcortex.rag.publicapi.model;

import java.util.List;

/**
 * 业务 Key 可见的 MANAGED 语料摘要。
 *
 * @param key         语料 key
 * @param displayName 展示名
 * @param description 描述；null 已归一为空串
 * @param filterKeys  允许的过滤键
 * @param topK        库默认 topK；0 表示走全局缺省
 * @param available   {@code KnowledgeRetrieve.isAvailable}
 */
public record PublicRagCorpusSummary(
        String key,
        String displayName,
        String description,
        List<String> filterKeys,
        int topK,
        boolean available) {

    public PublicRagCorpusSummary {
        description = description == null ? "" : description;
        filterKeys = filterKeys == null ? List.of() : List.copyOf(filterKeys);
    }
}
