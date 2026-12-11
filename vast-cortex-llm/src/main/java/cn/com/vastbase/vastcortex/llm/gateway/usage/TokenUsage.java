package cn.com.vastbase.vastcortex.llm.gateway.usage;

import org.springframework.ai.chat.metadata.EmptyUsage;
import org.springframework.ai.chat.metadata.Usage;

/**
 * OpenAI 兼容响应里的 usage 字段快照。
 */
public final class TokenUsage {

    /** usage 在 OpenAI 兼容响应 / diag JSON 中的键名（三处解析与落库共用，改名只改这里）。 */
    public static final String FIELD_USAGE = "usage";
    /** diag JSON 中按阶段拆分的 usage 键名。 */
    public static final String FIELD_STAGE_USAGE = "stage_usage";
    public static final String FIELD_PROMPT_TOKENS = "prompt_tokens";
    public static final String FIELD_COMPLETION_TOKENS = "completion_tokens";
    public static final String FIELD_TOTAL_TOKENS = "total_tokens";

    private final Integer promptTokens;
    private final Integer completionTokens;
    private final Integer totalTokens;

    public TokenUsage(Integer promptTokens, Integer completionTokens, Integer totalTokens) {
        this.promptTokens = promptTokens;
        this.completionTokens = completionTokens;
        this.totalTokens = totalTokens;
    }

    public static TokenUsage empty() {
        return new TokenUsage(null, null, null);
    }

    /** null 归一为空 usage（各出口统一的空表示，避免 null 与 empty 并存）。 */
    public static TokenUsage orEmpty(TokenUsage usage) {
        if (usage == null) {
            return empty();
        }
        return usage;
    }

    /**
     * 由 Spring AI {@link Usage} 映射：null 或 {@link EmptyUsage}（框架表示「上游未返回」，
     * 各 getter 为 0）一律映射为空，避免把未返回误记为 0 消耗；其余按 getter 原样取值。
     */
    public static TokenUsage fromSpringUsage(Usage usage) {
        if (usage == null || usage instanceof EmptyUsage) {
            return empty();
        }
        return new TokenUsage(usage.getPromptTokens(), usage.getCompletionTokens(), usage.getTotalTokens());
    }

    /**
     * 由 AgentScope {@link io.agentscope.core.model.ChatUsage} 映射：null 为空；
     * 全 0 视为上游未返回（对齐 Spring {@link EmptyUsage}），不记假消耗。
     */
    public static TokenUsage fromAgentScopeUsage(io.agentscope.core.model.ChatUsage usage) {
        if (usage == null) {
            return empty();
        }
        int prompt = usage.getInputTokens();
        int completion = usage.getOutputTokens();
        int total = usage.getTotalTokens();
        if (prompt == 0 && completion == 0 && total == 0) {
            return empty();
        }
        return new TokenUsage(prompt, completion, total);
    }

    public Integer getPromptTokens() {
        return promptTokens;
    }

    public Integer getCompletionTokens() {
        return completionTokens;
    }

    public Integer getTotalTokens() {
        return totalTokens;
    }

    public boolean isEmpty() {
        return promptTokens == null && completionTokens == null && totalTokens == null;
    }
}
