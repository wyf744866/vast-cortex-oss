package cn.com.vastbase.vastcortex.api.dto;

import cn.com.vastbase.vastcortex.rag.api.RetrievalHitItem;
import cn.com.vastbase.vastcortex.rag.api.RetrievalSource;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Admin RAG 试搜单条命中。
 */
@Schema(description = "Admin RAG 试搜单条命中")
public class RagSearchHitResponse {

    @Schema(description = "命中块正文")
    private String content;

    @Schema(description = "向量相关度（0~1）；精确索引命中时为 null")
    private Double score;

    @Schema(description = "本条来源", allowableValues = {"EXACT", "VECTOR"})
    private String source;

    public static RagSearchHitResponse from(RetrievalHitItem item) {
        RagSearchHitResponse r = new RagSearchHitResponse();
        r.content = item.content() == null ? "" : item.content();
        r.score = item.score();
        RetrievalSource source = item.source();
        r.source = source == null ? RetrievalSource.NONE.name() : source.name();
        return r;
    }

    public String getContent() {
        return content;
    }

    public Double getScore() {
        return score;
    }

    public String getSource() {
        return source;
    }
}
