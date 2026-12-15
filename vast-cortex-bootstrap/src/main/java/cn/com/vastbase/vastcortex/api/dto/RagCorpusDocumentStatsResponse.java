package cn.com.vastbase.vastcortex.api.dto;

import cn.com.vastbase.vastcortex.rag.admin.model.CorpusDocumentStats;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * MANAGED 语料文件台账状态统计。
 */
@Schema(description = "MANAGED 文件台账状态统计")
public class RagCorpusDocumentStatsResponse {

    @Schema(description = "各状态行数")
    private Map<String, Integer> byStatus;

    @Schema(description = "待解析数（UPLOADED）")
    private int pending;

    @Schema(description = "台账总行数")
    private int total;

    public static RagCorpusDocumentStatsResponse from(CorpusDocumentStats stats) {
        RagCorpusDocumentStatsResponse r = new RagCorpusDocumentStatsResponse();
        if (stats == null) {
            r.byStatus = Map.of();
            return r;
        }
        r.byStatus = new LinkedHashMap<>(stats.byStatus());
        r.pending = stats.pending();
        r.total = stats.total();
        return r;
    }

    public Map<String, Integer> getByStatus() {
        return byStatus;
    }

    public int getPending() {
        return pending;
    }

    public int getTotal() {
        return total;
    }
}