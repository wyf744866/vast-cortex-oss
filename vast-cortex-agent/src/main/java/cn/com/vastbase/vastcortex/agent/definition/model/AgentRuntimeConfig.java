package cn.com.vastbase.vastcortex.agent.definition.model;

import cn.com.vastbase.vastcortex.agent.definition.AgentDefinitionConstants;
import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fasterxml.jackson.databind.annotation.JsonPOJOBuilder;

import java.util.Objects;

/**
 * 编排 Agent 运行限额与上下文策略；省略或 null 时按 AgentScope 现网默认补齐。
 */
@JsonDeserialize(builder = AgentRuntimeConfig.Builder.class)
public final class AgentRuntimeConfig {

    private final int maxIters;
    private final int modelRetryCount;
    private final AgentCompactionConfig compaction;
    private final AgentToolResultEvictionConfig toolResultEviction;

    private AgentRuntimeConfig(
            int maxIters,
            int modelRetryCount,
            AgentCompactionConfig compaction,
            AgentToolResultEvictionConfig toolResultEviction) {
        this.maxIters = maxIters;
        this.modelRetryCount = modelRetryCount;
        this.compaction = compaction;
        this.toolResultEviction = toolResultEviction;
    }

    /** lazy holder，避免与 Compaction/Eviction 的 defaults 静态初始化成环。 */
    public static AgentRuntimeConfig defaults() {
        return Holder.DEFAULTS;
    }

    private static final class Holder {
        private static final AgentRuntimeConfig DEFAULTS = create(null, null, null, null);
    }

    public static AgentRuntimeConfig of(
            Integer maxIters,
            Integer modelRetryCount,
            AgentCompactionConfig compaction,
            AgentToolResultEvictionConfig toolResultEviction) {
        return create(maxIters, modelRetryCount, compaction, toolResultEviction);
    }

    @JsonProperty("maxIters")
    public int maxIters() {
        return maxIters;
    }

    @JsonProperty("modelRetryCount")
    public int modelRetryCount() {
        return modelRetryCount;
    }

    @JsonProperty("compaction")
    public AgentCompactionConfig compaction() {
        return compaction;
    }

    @JsonProperty("toolResultEviction")
    public AgentToolResultEvictionConfig toolResultEviction() {
        return toolResultEviction;
    }

    /** AgentScope {@code maxRetries}（含首次尝试）。 */
    public int modelMaxAttempts() {
        return modelRetryCount + 1;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof AgentRuntimeConfig that)) {
            return false;
        }
        return maxIters == that.maxIters
                && modelRetryCount == that.modelRetryCount
                && compaction.equals(that.compaction)
                && toolResultEviction.equals(that.toolResultEviction);
    }

    @Override
    public int hashCode() {
        return Objects.hash(maxIters, modelRetryCount, compaction, toolResultEviction);
    }

    private static AgentRuntimeConfig create(
            Integer maxIters,
            Integer modelRetryCount,
            AgentCompactionConfig compaction,
            AgentToolResultEvictionConfig toolResultEviction) {
        int iters = requireInRange(
                maxIters,
                AgentDefinitionConstants.RUNTIME_MAX_ITERS_DEFAULT,
                AgentDefinitionConstants.RUNTIME_MAX_ITERS_MIN,
                AgentDefinitionConstants.RUNTIME_MAX_ITERS_MAX,
                "runtime.maxIters");
        int retries = requireInRange(
                modelRetryCount,
                AgentDefinitionConstants.RUNTIME_MODEL_RETRY_COUNT_DEFAULT,
                AgentDefinitionConstants.RUNTIME_MODEL_RETRY_COUNT_MIN,
                AgentDefinitionConstants.RUNTIME_MODEL_RETRY_COUNT_MAX,
                "runtime.modelRetryCount");
        AgentCompactionConfig compactionConfig =
                compaction == null ? AgentCompactionConfig.defaults() : compaction;
        AgentToolResultEvictionConfig evictionConfig =
                toolResultEviction == null
                        ? AgentToolResultEvictionConfig.defaults()
                        : toolResultEviction;
        return new AgentRuntimeConfig(iters, retries, compactionConfig, evictionConfig);
    }

    static int requireInRange(
            Integer value, int defaultValue, int min, int max, String field) {
        int resolved = value == null ? defaultValue : value;
        if (resolved < min || resolved > max) {
            throw new VastCortexBadRequestException(
                    field + " must be between " + min + " and " + max);
        }
        return resolved;
    }

    @JsonPOJOBuilder(withPrefix = "")
    public static final class Builder {

        private Integer maxIters;
        private Integer modelRetryCount;
        private AgentCompactionConfig compaction;
        private AgentToolResultEvictionConfig toolResultEviction;

        public Builder maxIters(Integer maxIters) {
            this.maxIters = maxIters;
            return this;
        }

        public Builder modelRetryCount(Integer modelRetryCount) {
            this.modelRetryCount = modelRetryCount;
            return this;
        }

        public Builder compaction(AgentCompactionConfig compaction) {
            this.compaction = compaction;
            return this;
        }

        public Builder toolResultEviction(AgentToolResultEvictionConfig toolResultEviction) {
            this.toolResultEviction = toolResultEviction;
            return this;
        }

        @JsonAnySetter
        public void unknown(String field, Object ignored) {
            throw new VastCortexBadRequestException("unknown runtime field: " + field);
        }

        public AgentRuntimeConfig build() {
            return create(maxIters, modelRetryCount, compaction, toolResultEviction);
        }
    }
}
