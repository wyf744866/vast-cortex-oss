package cn.com.vastbase.vastcortex.rag.eval;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ManualEvalMetricsTest {

    @Test
    void hitMatchesExpectAnyCaseInsensitive() {
        List<String> matched = ManualEvalMetrics.matchedExpect(
                "See PG_AGGREGATE catalog",
                List.of("pg_aggregate", "missing"));
        assertEquals(List.of("pg_aggregate"), matched);
        assertTrue(ManualEvalMetrics.isHit("ABORT rolls back", List.of("ABORT")));
        assertFalse(ManualEvalMetrics.isHit("unrelated", List.of("CREATE TABLE")));
    }

    @Test
    void noisyBlockDetectsTocLeaderAndPageNumber() {
        assertTrue(ManualEvalMetrics.isNoisyBlock("简介 . . . 12"));
        assertTrue(ManualEvalMetrics.isNoisyBlock("42"));
        assertFalse(ManualEvalMetrics.isNoisyBlock("CREATE TABLE t (id int); ... more"));
    }

    @Test
    void countNoisyBlocksSplitsOnSep() {
        String content = "good block"
                + ManualEvalMetrics.BLOCK_SEP
                + "TOC entry . . . 9"
                + ManualEvalMetrics.BLOCK_SEP
                + "  3  ";
        int[] counts = ManualEvalMetrics.countNoisyBlocks(content);
        assertEquals(2, counts[0]);
        assertEquals(3, counts[1]);
    }

    @Test
    void aggregatePassGateWithoutBaseline() {
        List<ManualEvalCaseResult> cases = List.of(
                result("r1", "reference", true, false),
                result("c1", "compat", true, false),
                result("a1", "admin", true, false),
                result("r2", "reference", false, false));
        ManualEvalReport report = ManualEvalMetrics.aggregate(cases, 0, 10);
        assertEquals(0.75, report.hitRate(), 1e-9);
        assertEquals(0.0, report.noiseRate(), 1e-9);
        assertTrue(report.passed());
        assertTrue(report.passNote().contains("PASSED"));
    }

    @Test
    void aggregateFailsWhenDocTypeMissingHit() {
        List<ManualEvalCaseResult> cases = List.of(
                result("r1", "reference", true, false),
                result("c1", "compat", false, false),
                result("a1", "admin", true, false));
        ManualEvalReport report = ManualEvalMetrics.aggregate(cases, 0, 3);
        assertFalse(report.passed());
        assertTrue(report.passNote().contains("FAILED"));
    }

    private static ManualEvalCaseResult result(String id, String docType, boolean hit, boolean noisy) {
        return new ManualEvalCaseResult(
                id, "q", "3.0.9", docType, hit, hit ? 1 : 0, noisy,
                hit ? List.of("x") : List.of(), "preview");
    }
}
