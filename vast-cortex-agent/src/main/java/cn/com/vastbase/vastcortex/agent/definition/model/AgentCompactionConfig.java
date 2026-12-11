package cn.com.vastbase.vastcortex.agent.definition.model;

import cn.com.vastbase.vastcortex.agent.definition.AgentDefinitionConstants;
import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fasterxml.jackson.databind.annotation.JsonPOJOBuilder;

import java.util.Objects;

/**
 * 编排 Agent 上下文压缩配置；省略或 null 字段按 AgentScope 现网默认补齐。
 */
@JsonDeserialize(builder = AgentCompactionConfig.Builder.class)
public final class AgentCompactionConfig {

    private final boolean enabled;
    private final int triggerTokens;
    private final int triggerMessages;
    private final int keepMessages;

    private AgentCompactionConfig(
            boolean enabled, int triggerTokens, int triggerMessages, int keepMessages) {
        this.enabled = enabled;
        this.triggerTokens = triggerTokens;
        this.triggerMessages = triggerMessages;
        this.keepMessages = keepMessages;
    }

    /** lazy holder，避免与 {@link AgentRuntimeConfig#defaults()} 静态初始化成环。 */
    public static AgentCompactionConfig defaults() {
        return Holder.DEFAULTS;
    }

    private static final class Holder {
        private static final AgentCompactionConfig DEFAULTS = create(null, null, null, null);
    }

    public static AgentCompactionConfig of(
            Boolean enabled, Integer triggerTokens, Integer triggerMessages, Integer keepMessages) {
        return create(enabled, triggerTokens, triggerMessages, keepMessages);
    }

    @JsonProperty("enabled")
    public boolean enabled() {
        return enabled;
    }

    @JsonProperty("triggerTokens")
    public int triggerTokens() {
        return triggerTokens;
    }

    @JsonProperty("triggerMessages")
    public int triggerMessages() {
        return triggerMessages;
    }

    @JsonProperty("keepMessages")
    public int keepMessages() {
        return keepMessages;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof AgentCompactionConfig that)) {
            return false;
        }
        return enabled == that.enabled
                && triggerTokens == that.triggerTokens
                && triggerMessages == that.triggerMessages
                && keepMessages == that.keepMessages;
    }

    @Override
    public int hashCode() {
        return Objects.hash(enabled, triggerTokens, triggerMessages, keepMessages);
    }

    private static AgentCompactionConfig create(
            Boolean enabled, Integer triggerTokens, Integer triggerMessages, Integer keepMessages) {
        boolean on = enabled == null
                ? AgentDefinitionConstants.RUNTIME_COMPACTION_ENABLED_DEFAULT
                : enabled;
        int tokens = requireTriggerTokens(triggerTokens);
        int messages = AgentRuntimeConfig.requireInRange(
                triggerMessages,
                AgentDefinitionConstants.RUNTIME_COMPACTION_TRIGGER_MESSAGES_DEFAULT,
                AgentDefinitionConstants.RUNTIME_COMPACTION_TRIGGER_MESSAGES_MIN,
                AgentDefinitionConstants.RUNTIME_COMPACTION_TRIGGER_MESSAGES_MAX,
                "runtime.compaction.triggerMessages");
        int keep = AgentRuntimeConfig.requireInRange(
                keepMessages,
                AgentDefinitionConstants.RUNTIME_COMPACTION_KEEP_MESSAGES_DEFAULT,
                AgentDefinitionConstants.RUNTIME_COMPACTION_KEEP_MESSAGES_MIN,
                AgentDefinitionConstants.RUNTIME_COMPACTION_KEEP_MESSAGES_MAX,
                "runtime.compaction.keepMessages");
        return new AgentCompactionConfig(on, tokens, messages, keep);
    }

    /**
     * {@code null} → 默认动态 {@code 0}；{@code 0} 合法；非 0 须落在
     * {@link AgentDefinitionConstants#RUNTIME_COMPACTION_TRIGGER_TOKENS_STATIC_MIN} ..
     * {@link AgentDefinitionConstants#RUNTIME_COMPACTION_TRIGGER_TOKENS_MAX}。
     */
    private static int requireTriggerTokens(Integer triggerTokens) {
        int resolved = triggerTokens == null
                ? AgentDefinitionConstants.RUNTIME_COMPACTION_TRIGGER_TOKENS_DEFAULT
                : triggerTokens;
        if (resolved == 0) {
            return 0;
        }
        if (resolved < AgentDefinitionConstants.RUNTIME_COMPACTION_TRIGGER_TOKENS_STATIC_MIN
                || resolved > AgentDefinitionConstants.RUNTIME_COMPACTION_TRIGGER_TOKENS_MAX) {
            throw new VastCortexBadRequestException(
                    "runtime.compaction.triggerTokens must be 0 (dynamic) or between "
                            + AgentDefinitionConstants.RUNTIME_COMPACTION_TRIGGER_TOKENS_STATIC_MIN
                            + " and "
                            + AgentDefinitionConstants.RUNTIME_COMPACTION_TRIGGER_TOKENS_MAX);
        }
        return resolved;
    }

    @JsonPOJOBuilder(withPrefix = "")
    public static final class Builder {

        private Boolean enabled;
        private Integer triggerTokens;
        private Integer triggerMessages;
        private Integer keepMessages;

        public Builder enabled(Boolean enabled) {
            this.enabled = enabled;
            return this;
        }

        public Builder triggerTokens(Integer triggerTokens) {
            this.triggerTokens = triggerTokens;
            return this;
        }

        public Builder triggerMessages(Integer triggerMessages) {
            this.triggerMessages = triggerMessages;
            return this;
        }

        public Builder keepMessages(Integer keepMessages) {
            this.keepMessages = keepMessages;
            return this;
        }

        @JsonAnySetter
        public void unknown(String field, Object ignored) {
            throw new VastCortexBadRequestException("unknown runtime.compaction field: " + field);
        }

        public AgentCompactionConfig build() {
            return create(enabled, triggerTokens, triggerMessages, keepMessages);
        }
    }
}
