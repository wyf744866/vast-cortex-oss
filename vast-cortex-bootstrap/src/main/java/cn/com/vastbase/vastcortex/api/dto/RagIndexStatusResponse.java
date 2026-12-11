package cn.com.vastbase.vastcortex.api.dto;

import cn.com.vastbase.vastcortex.rag.admin.model.RagIndexStatusView;
import cn.com.vastbase.vastcortex.rag.vector.model.VectorIndexStatus;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * {@code GET /api/v1/admin/rag} D10 响应：仅顶层聚合 {@code status}。
 */
@Schema(description = "RAG 顶层聚合状态（语料详情见 GET /api/v1/admin/rag/corpora）")
public class RagIndexStatusResponse {

    @Schema(description = "聚合状态", allowableValues = {"EMPTY", "BUILDING", "READY", "DEGRADED", "FAILED"})
    private String status;

    public static RagIndexStatusResponse from(RagIndexStatusView view) {
        RagIndexStatusResponse r = new RagIndexStatusResponse();
        VectorIndexStatus status = view.status();
        r.status = status == null ? VectorIndexStatus.READY.name() : status.name();
        return r;
    }

    public String getStatus() {
        return status;
    }
}
