package cn.com.vastbase.vastcortex.rag.admin.model;

import java.util.List;

/**
 * MANAGED 文件列表分页。
 */
public record CorpusDocumentPage(
        List<CorpusDocumentView> items,
        long total,
        int page,
        int pageSize,
        CorpusDocumentStats documentStats) {

    public CorpusDocumentPage {
        items = items == null ? List.of() : List.copyOf(items);
        documentStats = documentStats == null ? CorpusDocumentStats.empty() : documentStats;
    }
}
