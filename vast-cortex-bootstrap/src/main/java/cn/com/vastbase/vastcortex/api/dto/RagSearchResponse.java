package cn.com.vastbase.vastcortex.api.dto;

import cn.com.vastbase.vastcortex.rag.api.RetrievalHitItem;
import cn.com.vastbase.vastcortex.rag.api.RetrievalSource;
import cn.com.vastbase.vastcortex.rag.admin.model.RagSearchResultView;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.ArrayList;
import java.util.List;

/**
 * Admin RAG 试搜结果响应。
 */
@Schema(description = "Admin RAG 试搜结果")
public class RagSearchResponse {

    @Schema(description = "命中条数")
    private int hitCount;

    @Schema(description = "命中来源", allowableValues = {"NONE", "EXACT", "VECTOR", "MIXED"})
    private String source;

    @Schema(description = "命中内容预览（多块拼接，兼容旧客户端）")
    private String content;

    @Schema(description = "分条命中列表（含相关度）")
    private List<RagSearchHitResponse> hits;

    @Schema(description = "语料库向量索引是否可用")
    private boolean corpusAvailable;

    public static RagSearchResponse from(RagSearchResultView view) {
        RagSearchResponse r = new RagSearchResponse();
        r.hitCount = view.hitCount();
        RetrievalSource source = view.source();
        r.source = source == null ? RetrievalSource.NONE.name() : source.name();
        r.content = view.content() == null ? "" : view.content();
        r.corpusAvailable = view.corpusAvailable();
        List<RagSearchHitResponse> hitResponses = new ArrayList<>();
        for (RetrievalHitItem hit : view.hits()) {
            hitResponses.add(RagSearchHitResponse.from(hit));
        }
        r.hits = hitResponses;
        return r;
    }

    public int getHitCount() {
        return hitCount;
    }

    public String getSource() {
        return source;
    }

    public String getContent() {
        return content;
    }

    public List<RagSearchHitResponse> getHits() {
        return hits;
    }

    public boolean isCorpusAvailable() {
        return corpusAvailable;
    }
}
