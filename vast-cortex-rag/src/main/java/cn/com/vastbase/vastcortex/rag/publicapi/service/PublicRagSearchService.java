package cn.com.vastbase.vastcortex.rag.publicapi.service;

import cn.com.vastbase.vastcortex.rag.admin.model.RagSearchResultView;
import cn.com.vastbase.vastcortex.rag.publicapi.model.PublicRagCorpusSummary;

import java.util.List;
import java.util.Map;

/**
 * 业务 API Key 面的本进程语料列表与单库检索。
 * 仅开放 enabled 的 MANAGED 语料；不读取 share_config，不按 Key 项目名裁剪。
 */
public interface PublicRagSearchService {

    /**
     * 列出当前可查的 enabled MANAGED 语料。无符合条件时返回空列表。
     */
    List<PublicRagCorpusSummary> listCorpora();

    /**
     * 对单个 enabled MANAGED 语料检索。
     *
     * @param corpus  语料 key
     * @param query   检索文本
     * @param filters 过滤条件；null 视为无过滤
     * @param topK    请求条数；0 走语料默认
     */
    RagSearchResultView search(String corpus, String query, Map<String, String> filters, int topK);
}
