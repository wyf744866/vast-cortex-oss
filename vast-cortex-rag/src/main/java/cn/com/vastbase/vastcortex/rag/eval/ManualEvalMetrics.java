package cn.com.vastbase.vastcortex.rag.eval;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 手册检索 eval 指标：hit@k（expect_any 子串）与 TOC/页码噪声率（按 {@code ---} 分块）。
 * 纯函数，便于单测；无 I/O。
 */
public final class ManualEvalMetrics {

    /** 与 {@link cn.com.vastbase.vastcortex.rag.api.RetrievalHit} 块分隔一致。 */
    public static final String BLOCK_SEP = "\n\n---\n\n";

    /** 无 baseline 时噪声率上限（含）：超过则不达标。 */
    public static final double NOISE_RATE_PASS_MAX = 0.05;

    /** 无 baseline 时 hit_rate 最低线。 */
    public static final double HIT_RATE_PASS_FLOOR = 0.70;

    /** 报告 content 预览长度上限。 */
    public static final int CONTENT_PREVIEW_MAX_CHARS = 500;

    /** 与 ManualTextCleaner TOC 点引线一致（块内任一行匹配即噪声）。 */
    private static final Pattern TOC_LEADER_PATTERN = Pattern.compile("(?:\\.\\s*){3,}\\s*\\d+");

    private static final Pattern PAGE_NUMBER_LINE_PATTERN = Pattern.compile("^\\s*\\d+\\s*$");

    private static final Pattern ROMAN_PAGE_NUMBER_LINE_PATTERN =
            Pattern.compile("^\\s*[ivxlcdm]+\\s*$", Pattern.CASE_INSENSITIVE);

    private ManualEvalMetrics() {
    }

    /**
     * expect_any 任一子串出现在 content 中即 hit（统一 lower，避免大小写漂移）。
     */
    public static List<String> matchedExpect(String content, List<String> expectAny) {
        List<String> matched = new ArrayList<>();
        if (expectAny == null || expectAny.isEmpty()) {
            return matched;
        }
        String haystack = content == null ? "" : content.toLowerCase(Locale.ROOT);
        for (String expect : expectAny) {
            if (expect == null || expect.isBlank()) {
                continue;
            }
            String needle = expect.toLowerCase(Locale.ROOT);
            if (haystack.contains(needle)) {
                matched.add(expect);
            }
        }
        return matched;
    }

    public static boolean isHit(String content, List<String> expectAny) {
        return !matchedExpect(content, expectAny).isEmpty();
    }

    /**
     * 按 {@link #BLOCK_SEP} 分块；任一行 TOC 点引线或整行纯页码 → 该块计为噪声。
     *
     * @return int[2]：{ noisyBlocks, totalBlocks }；content 空则 {0,0}
     */
    public static int[] countNoisyBlocks(String content) {
        if (content == null || content.isBlank()) {
            return new int[]{0, 0};
        }
        String[] blocks = content.split(Pattern.quote(BLOCK_SEP), -1);
        int noisy = 0;
        int total = 0;
        for (String block : blocks) {
            if (block == null || block.isBlank()) {
                continue;
            }
            total++;
            if (isNoisyBlock(block)) {
                noisy++;
            }
        }
        return new int[]{noisy, total};
    }

    public static boolean isNoisyBlock(String block) {
        if (block == null || block.isBlank()) {
            return false;
        }
        String[] lines = block.split("\\R", -1);
        for (String raw : lines) {
            String line = raw.strip();
            if (line.isEmpty()) {
                continue;
            }
            if (PAGE_NUMBER_LINE_PATTERN.matcher(line).matches()
                    || ROMAN_PAGE_NUMBER_LINE_PATTERN.matcher(line).matches()) {
                return true;
            }
            if (TOC_LEADER_PATTERN.matcher(line).find()) {
                return true;
            }
        }
        return false;
    }

    public static String preview(String content) {
        if (content == null) {
            return "";
        }
        if (content.length() <= CONTENT_PREVIEW_MAX_CHARS) {
            return content;
        }
        return content.substring(0, CONTENT_PREVIEW_MAX_CHARS) + "…";
    }

    /**
     * 汇总报告；无 baseline 时按 {@link #NOISE_RATE_PASS_MAX} / {@link #HIT_RATE_PASS_FLOOR}
     * 与三类 doc_type 各至少 1 条 hit 判定 passed。
     */
    public static ManualEvalReport aggregate(
            List<ManualEvalCaseResult> cases,
            int noisyBlocks,
            int totalBlocks) {
        int total = cases == null ? 0 : cases.size();
        int hits = 0;
        int noisyHits = 0;
        Map<String, int[]> coverage = new LinkedHashMap<>();
        if (cases != null) {
            for (ManualEvalCaseResult c : cases) {
                if (c.hit()) {
                    hits++;
                }
                if (c.noisy()) {
                    noisyHits++;
                }
                String docType = c.docType() == null ? "" : c.docType();
                int[] pair = coverage.get(docType);
                if (pair == null) {
                    pair = new int[]{0, 0};
                    coverage.put(docType, pair);
                }
                pair[0]++;
                if (c.hit()) {
                    pair[1]++;
                }
            }
        }
        double hitRate = total == 0 ? 0.0 : (double) hits / (double) total;
        double noiseRate = totalBlocks == 0 ? 0.0 : (double) noisyBlocks / (double) totalBlocks;

        Map<String, ManualEvalReport.DocTypeCoverage> docTypeCoverage = new LinkedHashMap<>();
        for (Map.Entry<String, int[]> e : coverage.entrySet()) {
            docTypeCoverage.put(e.getKey(),
                    new ManualEvalReport.DocTypeCoverage(e.getValue()[0], e.getValue()[1]));
        }

        boolean docTypesOk = hasDocTypeHits(docTypeCoverage, "reference")
                && hasDocTypeHits(docTypeCoverage, "compat")
                && hasDocTypeHits(docTypeCoverage, "admin");
        boolean hitOk = hitRate >= HIT_RATE_PASS_FLOOR;
        boolean noiseOk = noiseRate <= NOISE_RATE_PASS_MAX;
        boolean passed = hitOk && noiseOk && docTypesOk;

        StringBuilder note = new StringBuilder();
        note.append("gate=no-baseline; ");
        note.append("hit_rate>=").append(HIT_RATE_PASS_FLOOR).append("=").append(hitOk);
        note.append("; noise_rate<=").append(NOISE_RATE_PASS_MAX).append("=").append(noiseOk);
        note.append("; doc_type_hits(reference/compat/admin)=").append(docTypesOk);
        if (!passed) {
            note.append("; FAILED");
        } else {
            note.append("; PASSED");
        }

        return new ManualEvalReport(
                total,
                hits,
                hitRate,
                noisyHits,
                noiseRate,
                docTypeCoverage,
                passed,
                note.toString(),
                cases == null ? List.of() : List.copyOf(cases));
    }

    private static boolean hasDocTypeHits(
            Map<String, ManualEvalReport.DocTypeCoverage> coverage,
            String docType) {
        ManualEvalReport.DocTypeCoverage c = coverage.get(docType);
        if (c == null) {
            return false;
        }
        return c.total() > 0 && c.hits() >= 1;
    }
}
