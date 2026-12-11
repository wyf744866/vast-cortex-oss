package cn.com.vastbase.vastcortex.rag.eval;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * 手册检索 eval 金标条目。
 */
public record ManualEvalGoldCase(
        String id,
        String query,
        @JsonProperty("target_version") String targetVersion,
        @JsonProperty("doc_type") String docType,
        @JsonProperty("expect_any") List<String> expectAny
) {
}
