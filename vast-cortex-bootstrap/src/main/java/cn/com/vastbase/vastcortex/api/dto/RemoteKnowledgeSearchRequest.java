package cn.com.vastbase.vastcortex.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;

import java.util.ArrayList;
import java.util.List;

@Schema(description = "远程知识管理面检索验证请求")
public class RemoteKnowledgeSearchRequest {

    @NotBlank
    @Schema(description = "检索 query", requiredMode = Schema.RequiredMode.REQUIRED)
    private String query;

    @NotEmpty
    @Schema(description = "数据集 id 列表", requiredMode = Schema.RequiredMode.REQUIRED)
    private List<String> datasetIds = new ArrayList<>();

    @Schema(description = "可选检索参数；省略则使用代码常量缺省")
    private RetrievalConfigWrite retrievalConfig;

    public String getQuery() {
        return query;
    }

    public void setQuery(String query) {
        this.query = query;
    }

    public List<String> getDatasetIds() {
        return datasetIds;
    }

    public void setDatasetIds(List<String> datasetIds) {
        if (datasetIds == null) {
            this.datasetIds = new ArrayList<>();
            return;
        }
        this.datasetIds = datasetIds;
    }

    public RetrievalConfigWrite getRetrievalConfig() {
        return retrievalConfig;
    }

    public void setRetrievalConfig(RetrievalConfigWrite retrievalConfig) {
        this.retrievalConfig = retrievalConfig;
    }
}
