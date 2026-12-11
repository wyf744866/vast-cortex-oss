package cn.com.vastbase.vastcortex.rag.admin.model;

import cn.com.vastbase.vastcortex.rag.api.RetrievalHit;
import cn.com.vastbase.vastcortex.rag.api.RetrievalHitItem;
import cn.com.vastbase.vastcortex.rag.api.RetrievalSource;

import java.util.ArrayList;
import java.util.List;

/**
 * Admin 试搜结果。
 */
public record RagSearchResultView(
        int hitCount,
        RetrievalSource source,
        String content,
        boolean corpusAvailable,
        List<RetrievalHitItem> hits) {

    public RagSearchResultView {
        hits = hits == null ? List.of() : List.copyOf(hits);
    }

    public static RagSearchResultView from(RetrievalHit hit, boolean corpusAvailable) {
        if (hit == null || !hit.isHit()) {
            return empty(corpusAvailable);
        }
        List<RetrievalHitItem> hitItems = new ArrayList<>();
        for (String block : hit.blocks()) {
            hitItems.add(new RetrievalHitItem(block, null, hit.source()));
        }
        return new RagSearchResultView(
                hit.hitCount(),
                hit.source(),
                hit.content() == null ? "" : hit.content(),
                corpusAvailable,
                hitItems);
    }

    public static RagSearchResultView fromHits(List<RetrievalHitItem> hits, boolean corpusAvailable) {
        if (hits == null || hits.isEmpty()) {
            return empty(corpusAvailable);
        }
        RetrievalSource aggregateSource = RetrievalHitItem.aggregateSource(hits);
        List<String> blocks = new ArrayList<>();
        for (RetrievalHitItem hit : hits) {
            blocks.add(hit.content());
        }
        RetrievalHit legacy = RetrievalHit.ofBlocks(blocks, RetrievalHit.DEFAULT_CONTENT_JOIN_MAX, aggregateSource);
        return new RagSearchResultView(
                hits.size(),
                aggregateSource,
                legacy.content() == null ? "" : legacy.content(),
                corpusAvailable,
                hits);
    }

    private static RagSearchResultView empty(boolean corpusAvailable) {
        return new RagSearchResultView(0, RetrievalSource.NONE, "", corpusAvailable, List.of());
    }
}
