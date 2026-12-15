package cn.com.vastbase.vastcortex.rag.admin.model;

import java.util.List;

/**
 * 批量文件动作受理结果（202）。
 */
public record CorpusDocumentActionResult(
        List<Long> accepted,
        List<SkippedItem> skipped) {

    public CorpusDocumentActionResult {
        accepted = accepted == null ? List.of() : List.copyOf(accepted);
        skipped = skipped == null ? List.of() : List.copyOf(skipped);
    }

    public record SkippedItem(Long id, String reason) {
    }
}
