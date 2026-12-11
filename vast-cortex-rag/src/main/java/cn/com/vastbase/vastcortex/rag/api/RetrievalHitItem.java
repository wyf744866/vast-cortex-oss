package cn.com.vastbase.vastcortex.rag.api;

import java.util.ArrayList;
import java.util.List;

/**
 * 单条检索命中：正文、可选向量相关度、来源。
 * Admin 试搜与 {@link KnowledgeRetrieve#searchHits} 使用；Agent/convert 仍用聚合 {@link RetrievalHit}。
 */
public record RetrievalHitItem(
        String content,
        Double score,
        RetrievalSource source) {

    /** 将分条命中聚合为 {@link RetrievalHit}（Agent/convert 消费形态）。 */
    public static RetrievalHit toRetrievalHit(List<RetrievalHitItem> hits) {
        if (hits == null || hits.isEmpty()) {
            return RetrievalHit.miss();
        }
        List<String> parts = new ArrayList<>();
        for (RetrievalHitItem hit : hits) {
            parts.add(hit.content());
        }
        return RetrievalHit.ofBlocks(
                parts,
                RetrievalHit.DEFAULT_CONTENT_JOIN_MAX,
                aggregateSource(hits));
    }

    /**
     * 由分条来源聚合顶层 {@link RetrievalSource}（EXACT / VECTOR / MIXED）。
     */
    public static RetrievalSource aggregateSource(List<RetrievalHitItem> hits) {
        if (hits == null || hits.isEmpty()) {
            return RetrievalSource.NONE;
        }
        boolean hasExact = false;
        boolean hasVector = false;
        for (RetrievalHitItem hit : hits) {
            if (hit.source() == RetrievalSource.EXACT) {
                hasExact = true;
            }
            if (hit.source() == RetrievalSource.VECTOR) {
                hasVector = true;
            }
        }
        if (hasExact && hasVector) {
            return RetrievalSource.MIXED;
        }
        if (hasExact) {
            return RetrievalSource.EXACT;
        }
        if (hasVector) {
            return RetrievalSource.VECTOR;
        }
        RetrievalSource first = hits.get(0).source();
        if (first == null) {
            return RetrievalSource.NONE;
        }
        return first;
    }
}
