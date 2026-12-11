package cn.com.vastbase.vastcortex.rag.remote.model;

import java.util.ArrayList;
import java.util.List;

/**
 * 适配器检索入参；{@link #config} 应为已与缺省值合并的生效配置。
 */
public class RemoteRetrievalRequest {

    private String query;
    private List<String> datasetIds = new ArrayList<>();
    private RemoteRetrievalConfig config = RemoteRetrievalConfig.empty().effective();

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

    public RemoteRetrievalConfig getConfig() {
        return config;
    }

    public void setConfig(RemoteRetrievalConfig config) {
        if (config == null) {
            this.config = RemoteRetrievalConfig.empty().effective();
            return;
        }
        this.config = config;
    }
}
