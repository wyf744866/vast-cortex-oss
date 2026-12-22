package cn.com.vastbase.vastcortex.api.dto;

import cn.com.vastbase.vastcortex.rag.publicapi.model.PublicRagCorpusSummary;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * 业务 Key 可见的 MANAGED 语料摘要。
 */
@Schema(description = "对外 RAG 语料摘要")
public class PublicRagCorpusResponse {

    @Schema(description = "场景库 key")
    private String key;

    @Schema(description = "显示名称")
    private String displayName;

    @Schema(description = "描述")
    private String description;

    @Schema(description = "检索过滤维度键名")
    private List<String> filterKeys;

    @Schema(description = "库默认 topK；0 表示走全局缺省")
    private int topK;

    @Schema(description = "语料库向量索引是否可用")
    private boolean available;

    public static PublicRagCorpusResponse from(PublicRagCorpusSummary summary) {
        PublicRagCorpusResponse response = new PublicRagCorpusResponse();
        response.key = summary.key();
        response.displayName = summary.displayName();
        response.description = summary.description() == null ? "" : summary.description();
        response.filterKeys = summary.filterKeys();
        response.topK = summary.topK();
        response.available = summary.available();
        return response;
    }

    public String getKey() {
        return key;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getDescription() {
        return description;
    }

    public List<String> getFilterKeys() {
        return filterKeys;
    }

    public int getTopK() {
        return topK;
    }

    public boolean isAvailable() {
        return available;
    }
}
