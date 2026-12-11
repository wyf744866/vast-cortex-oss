package cn.com.vastbase.vastcortex.rag.remote.model;

import cn.com.vastbase.vastcortex.rag.remote.RemoteKnowledgeDefaults;

/**
 * 实时列数据集查询。{@code keyword} 语义由各类型适配器解释；
 * ragflow 映射为上游 {@code name=}（完整名称精确匹配，非模糊）。
 */
public class RemoteDatasetQuery {

    private int page = 1;
    private int pageSize = RemoteKnowledgeDefaults.DATASET_PAGE_SIZE_DEFAULT;
    /** 管理面筛选词；ragflow 为完整数据集名（精确匹配）。 */
    private String keyword;

    public int getPage() {
        return page;
    }

    public void setPage(int page) {
        this.page = page;
    }

    public int getPageSize() {
        return pageSize;
    }

    public void setPageSize(int pageSize) {
        this.pageSize = pageSize;
    }

    public String getKeyword() {
        return keyword;
    }

    public void setKeyword(String keyword) {
        this.keyword = keyword;
    }
}
