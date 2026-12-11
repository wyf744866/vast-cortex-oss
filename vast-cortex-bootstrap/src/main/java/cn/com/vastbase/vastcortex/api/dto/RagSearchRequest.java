package cn.com.vastbase.vastcortex.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

import java.util.HashMap;
import java.util.Map;

/**
 * Admin RAG 试搜请求。
 */
@Schema(description = "Admin RAG 试搜请求")
public class RagSearchRequest {

    @NotBlank
    @Schema(description = "场景库 key", example = "demo_kb", requiredMode = Schema.RequiredMode.REQUIRED)
    private String corpus;

    @NotBlank
    @Schema(description = "检索 query", example = "如何安装", requiredMode = Schema.RequiredMode.REQUIRED)
    private String query;

    @Schema(description = "过滤条件（键名须为该库 filterKeys 子集）")
    private Map<String, String> filters = new HashMap<>();

    @Schema(description = "topK；0 表示使用库默认")
    private int topK;

    public String getCorpus() {
        return corpus;
    }

    public void setCorpus(String corpus) {
        this.corpus = corpus;
    }

    public String getQuery() {
        return query;
    }

    public void setQuery(String query) {
        this.query = query;
    }

    public Map<String, String> getFilters() {
        return filters;
    }

    public void setFilters(Map<String, String> filters) {
        this.filters = filters;
    }

    public int getTopK() {
        return topK;
    }

    public void setTopK(int topK) {
        this.topK = topK;
    }
}
