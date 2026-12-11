package cn.com.vastbase.vastcortex.agent.definition.model;

import cn.com.vastbase.vastcortex.agent.definition.AgentDefinitionConstants;
import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fasterxml.jackson.databind.annotation.JsonPOJOBuilder;

import java.util.Objects;

/**
 * 编排 Agent 大工具结果落盘配置；省略或 null 字段按 AgentScope 现网默认补齐。
 */
@JsonDeserialize(builder = AgentToolResultEvictionConfig.Builder.class)
public final class AgentToolResultEvictionConfig {

    private final boolean enabled;
    private final int maxResultChars;

    private AgentToolResultEvictionConfig(boolean enabled, int maxResultChars) {
        this.enabled = enabled;
        this.maxResultChars = maxResultChars;
    }

    /** lazy holder，避免与 {@link AgentRuntimeConfig#defaults()} 静态初始化成环。 */
    public static AgentToolResultEvictionConfig defaults() {
        return Holder.DEFAULTS;
    }

    private static final class Holder {
        private static final AgentToolResultEvictionConfig DEFAULTS = create(null, null);
    }

    public static AgentToolResultEvictionConfig of(Boolean enabled, Integer maxResultChars) {
        return create(enabled, maxResultChars);
    }

    @JsonProperty("enabled")
    public boolean enabled() {
        return enabled;
    }

    @JsonProperty("maxResultChars")
    public int maxResultChars() {
        return maxResultChars;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof AgentToolResultEvictionConfig that)) {
            return false;
        }
        return enabled == that.enabled && maxResultChars == that.maxResultChars;
    }

    @Override
    public int hashCode() {
        return Objects.hash(enabled, maxResultChars);
    }

    private static AgentToolResultEvictionConfig create(Boolean enabled, Integer maxResultChars) {
        boolean on = enabled == null
                ? AgentDefinitionConstants.RUNTIME_TOOL_RESULT_EVICTION_ENABLED_DEFAULT
                : enabled;
        int chars = AgentRuntimeConfig.requireInRange(
                maxResultChars,
                AgentDefinitionConstants.RUNTIME_TOOL_RESULT_EVICTION_MAX_CHARS_DEFAULT,
                AgentDefinitionConstants.RUNTIME_TOOL_RESULT_EVICTION_MAX_CHARS_MIN,
                AgentDefinitionConstants.RUNTIME_TOOL_RESULT_EVICTION_MAX_CHARS_MAX,
                "runtime.toolResultEviction.maxResultChars");
        return new AgentToolResultEvictionConfig(on, chars);
    }

    @JsonPOJOBuilder(withPrefix = "")
    public static final class Builder {

        private Boolean enabled;
        private Integer maxResultChars;

        public Builder enabled(Boolean enabled) {
            this.enabled = enabled;
            return this;
        }

        public Builder maxResultChars(Integer maxResultChars) {
            this.maxResultChars = maxResultChars;
            return this;
        }

        @JsonAnySetter
        public void unknown(String field, Object ignored) {
            throw new VastCortexBadRequestException(
                    "unknown runtime.toolResultEviction field: " + field);
        }

        public AgentToolResultEvictionConfig build() {
            return create(enabled, maxResultChars);
        }
    }
}
