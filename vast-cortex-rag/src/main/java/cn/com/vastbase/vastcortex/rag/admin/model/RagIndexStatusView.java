package cn.com.vastbase.vastcortex.rag.admin.model;

import cn.com.vastbase.vastcortex.rag.vector.model.VectorIndexStatus;

/**
 * D10 顶层聚合状态（仅 {@code status}；语料详情走 {@code GET /api/v1/admin/rag/corpora}）。
 */
public record RagIndexStatusView(VectorIndexStatus status) {
}
