package cn.com.vastbase.vastcortex.rag.admin.service;

import cn.com.vastbase.vastcortex.rag.admin.model.RagIndexStatusView;

/**
 * RAG 管理面：D10 顶层聚合状态（语料 CRUD / rebuild 见后续 corpora API）。
 */
public interface RagIndexAdminService {

    RagIndexStatusView status();
}
