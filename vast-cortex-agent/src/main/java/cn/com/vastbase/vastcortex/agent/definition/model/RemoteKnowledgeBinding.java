package cn.com.vastbase.vastcortex.agent.definition.model;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteRetrievalConfig;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fasterxml.jackson.databind.annotation.JsonPOJOBuilder;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 编排 Agent 对单个远程知识连接的绑定：连接 id + 数据集名单 + 可选检索参数。
 */
@JsonDeserialize(builder = RemoteKnowledgeBinding.Builder.class)
public final class RemoteKnowledgeBinding {

    private final String connectionId;
    private final List<RemoteDatasetRef> datasets;
    private final RemoteRetrievalConfig retrievalConfig;

    private RemoteKnowledgeBinding(
            String connectionId, List<RemoteDatasetRef> datasets, RemoteRetrievalConfig retrievalConfig) {
        this.connectionId = connectionId;
        this.datasets = datasets;
        this.retrievalConfig = retrievalConfig;
    }

    public static RemoteKnowledgeBinding of(String connectionId, List<RemoteDatasetRef> datasets) {
        return create(connectionId, datasets, null);
    }

    public static RemoteKnowledgeBinding of(
            String connectionId, List<RemoteDatasetRef> datasets, RemoteRetrievalConfig retrievalConfig) {
        return create(connectionId, datasets, retrievalConfig);
    }

    @JsonProperty("connectionId")
    public String connectionId() {
        return connectionId;
    }

    @JsonProperty("datasets")
    public List<RemoteDatasetRef> datasets() {
        return datasets;
    }

    @JsonProperty("retrievalConfig")
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public RemoteRetrievalConfig retrievalConfig() {
        return retrievalConfig;
    }

    private static RemoteKnowledgeBinding create(
            String connectionId, List<RemoteDatasetRef> datasets, RemoteRetrievalConfig retrievalConfig) {
        String id = connectionId == null ? "" : connectionId.trim();
        if (id.isEmpty()) {
            throw new VastCortexBadRequestException("knowledges.remote.connectionId must not be blank");
        }
        if (datasets == null || datasets.isEmpty()) {
            throw new VastCortexBadRequestException(
                    "knowledges.remote.datasets must not be empty for connection: " + id);
        }
        List<RemoteDatasetRef> normalized = new ArrayList<>(datasets.size());
        Set<String> seenIds = new HashSet<>();
        for (RemoteDatasetRef dataset : datasets) {
            if (dataset == null) {
                throw new VastCortexBadRequestException(
                        "knowledges.remote.datasets item must not be null for connection: " + id);
            }
            if (!seenIds.add(dataset.id())) {
                throw new VastCortexBadRequestException(
                        "knowledges.remote.datasets duplicate id: " + dataset.id());
            }
            normalized.add(dataset);
        }
        return new RemoteKnowledgeBinding(id, List.copyOf(normalized), retrievalConfig);
    }

    @JsonPOJOBuilder(withPrefix = "")
    public static final class Builder {

        private String connectionId;
        private List<RemoteDatasetRef> datasets;
        private RemoteRetrievalConfig retrievalConfig;

        public Builder connectionId(String connectionId) {
            this.connectionId = connectionId;
            return this;
        }

        public Builder datasets(List<RemoteDatasetRef> datasets) {
            this.datasets = datasets;
            return this;
        }

        public Builder retrievalConfig(RemoteRetrievalConfig retrievalConfig) {
            this.retrievalConfig = retrievalConfig;
            return this;
        }

        @JsonAnySetter
        public void unknown(String field, Object ignored) {
            throw new VastCortexBadRequestException("unknown knowledges.remote field: " + field);
        }

        public RemoteKnowledgeBinding build() {
            return create(connectionId, datasets, retrievalConfig);
        }
    }
}
