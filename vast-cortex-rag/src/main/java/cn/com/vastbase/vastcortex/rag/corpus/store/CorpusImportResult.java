package cn.com.vastbase.vastcortex.rag.corpus.store;

import java.util.List;

/**
 * 批量导入结果：成功落盘与跳过条目。
 */
public record CorpusImportResult(
        List<String> imported,
        List<String> skipped) {

    public CorpusImportResult {
        if (imported == null) {
            imported = List.of();
        } else {
            imported = List.copyOf(imported);
        }
        if (skipped == null) {
            skipped = List.of();
        } else {
            skipped = List.copyOf(skipped);
        }
    }
}
