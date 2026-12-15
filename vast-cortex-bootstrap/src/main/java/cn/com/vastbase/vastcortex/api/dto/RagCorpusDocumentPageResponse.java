package cn.com.vastbase.vastcortex.api.dto;

import cn.com.vastbase.vastcortex.rag.admin.model.CorpusDocumentPage;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.ArrayList;
import java.util.List;

/**
 * MANAGED 语料文件分页列表响应。
 */
@Schema(description = "MANAGED 语料文件分页列表")
public class RagCorpusDocumentPageResponse {

    @Schema(description = "当前页条目")
    private List<RagCorpusDocumentResponse> items;

    @Schema(description = "总行数")
    private long total;

    @Schema(description = "当前页号（从 1 起）")
    private int page;

    @Schema(description = "每页大小")
    private int pageSize;

    @Schema(description = "语料级文件状态统计")
    private RagCorpusDocumentStatsResponse documentStats;

    public static RagCorpusDocumentPageResponse from(CorpusDocumentPage page) {
        RagCorpusDocumentPageResponse r = new RagCorpusDocumentPageResponse();
        List<RagCorpusDocumentResponse> items = new ArrayList<>();
        for (var view : page.items()) {
            items.add(RagCorpusDocumentResponse.from(view));
        }
        r.items = items;
        r.total = page.total();
        r.page = page.page();
        r.pageSize = page.pageSize();
        r.documentStats = RagCorpusDocumentStatsResponse.from(page.documentStats());
        return r;
    }

    public List<RagCorpusDocumentResponse> getItems() {
        return items;
    }

    public long getTotal() {
        return total;
    }

    public int getPage() {
        return page;
    }

    public int getPageSize() {
        return pageSize;
    }

    public RagCorpusDocumentStatsResponse getDocumentStats() {
        return documentStats;
    }
}