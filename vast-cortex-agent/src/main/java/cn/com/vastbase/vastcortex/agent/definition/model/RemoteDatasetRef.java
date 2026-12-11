package cn.com.vastbase.vastcortex.agent.definition.model;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fasterxml.jackson.databind.annotation.JsonPOJOBuilder;

/**
 * 远程知识绑定中的数据集引用；{@code name} 仅展示，匹配用 {@code id}。
 */
@JsonDeserialize(builder = RemoteDatasetRef.Builder.class)
public final class RemoteDatasetRef {

    private final String id;
    private final String name;

    private RemoteDatasetRef(String id, String name) {
        this.id = id;
        this.name = name;
    }

    public static RemoteDatasetRef of(String id, String name) {
        return create(id, name);
    }

    @JsonProperty("id")
    public String id() {
        return id;
    }

    @JsonProperty("name")
    public String name() {
        return name;
    }

    private static RemoteDatasetRef create(String id, String name) {
        String datasetId = id == null ? "" : id.trim();
        if (datasetId.isEmpty()) {
            throw new VastCortexBadRequestException("knowledges.remote.datasets.id must not be blank");
        }
        String displayName = name == null ? "" : name.trim();
        if (displayName.isEmpty()) {
            throw new VastCortexBadRequestException("knowledges.remote.datasets.name must not be blank");
        }
        return new RemoteDatasetRef(datasetId, displayName);
    }

    @JsonPOJOBuilder(withPrefix = "")
    public static final class Builder {

        private String id;
        private String name;

        public Builder id(String id) {
            this.id = id;
            return this;
        }

        public Builder name(String name) {
            this.name = name;
            return this;
        }

        @JsonAnySetter
        public void unknown(String field, Object ignored) {
            throw new VastCortexBadRequestException("unknown knowledges.remote.datasets field: " + field);
        }

        public RemoteDatasetRef build() {
            return create(id, name);
        }
    }
}
