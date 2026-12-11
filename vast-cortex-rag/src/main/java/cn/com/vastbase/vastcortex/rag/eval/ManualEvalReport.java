package cn.com.vastbase.vastcortex.rag.eval;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.Map;

/**
 * 手册检索 eval 汇总报告。
 */
public record ManualEvalReport(
        int total,
        int hits,
        @JsonProperty("hit_rate") double hitRate,
        @JsonProperty("noisy_hits") int noisyHits,
        @JsonProperty("noise_rate") double noiseRate,
        @JsonProperty("doc_type_coverage") Map<String, DocTypeCoverage> docTypeCoverage,
        boolean passed,
        @JsonProperty("pass_note") String passNote,
        List<ManualEvalCaseResult> cases
) {
    public record DocTypeCoverage(int total, int hits) {
    }
}
