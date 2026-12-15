package cn.com.vastbase.vastcortex.rag.admin.model;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * MANAGED 语料文件台账各状态计数。
 *
 * @param byStatus 各 {@code CorpusDocumentStatus.name()} → 行数
 * @param pending  待解析数（{@code UPLOADED}），供 parse-pending 展示
 * @param total    台账总行数
 */
public record CorpusDocumentStats(
        Map<String, Integer> byStatus,
        int pending,
        int total) {

    public CorpusDocumentStats {
        byStatus = byStatus == null ? Map.of() : Map.copyOf(byStatus);
    }

    public static CorpusDocumentStats empty() {
        return new CorpusDocumentStats(Map.of(), 0, 0);
    }

    public static CorpusDocumentStats of(Map<String, Integer> byStatus) {
        Map<String, Integer> copy = new LinkedHashMap<>();
        int total = 0;
        if (byStatus != null) {
            for (Map.Entry<String, Integer> e : byStatus.entrySet()) {
                int c = e.getValue() == null ? 0 : e.getValue();
                copy.put(e.getKey(), c);
                total += c;
            }
        }
        int pending = copy.getOrDefault("UPLOADED", 0);
        return new CorpusDocumentStats(copy, pending, total);
    }
}
