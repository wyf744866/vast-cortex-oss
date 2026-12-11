package cn.com.vastbase.vastcortex.rag.eval;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * 单条手册 eval 结果。
 */
public record ManualEvalCaseResult(
        String id,
        String query,
        @JsonProperty("target_version") String targetVersion,
        @JsonProperty("doc_type") String docType,
        boolean hit,
        @JsonProperty("hit_count") int hitCount,
        boolean noisy,
        @JsonProperty("matched_expect") List<String> matchedExpect,
        @JsonProperty("content_preview") String contentPreview
) {
}
