package cn.com.vastbase.vastcortex.platform.usage.support;

import cn.com.vastbase.vastcortex.llm.gateway.usage.TokenUsage;

/**
 * 将解析后的 usage 规范为可落库 token：未返回则三列均为 {@code null}，禁止填 0。
 */
public final class UsageTokenSupport {

    private UsageTokenSupport() {
    }

    public static Integer promptTokens(TokenUsage usage) {
        if (usage == null || usage.isEmpty()) {
            return null;
        }
        return usage.getPromptTokens();
    }

    public static Integer completionTokens(TokenUsage usage) {
        if (usage == null || usage.isEmpty()) {
            return null;
        }
        return usage.getCompletionTokens();
    }

    public static Integer totalTokens(TokenUsage usage) {
        if (usage == null || usage.isEmpty()) {
            return null;
        }
        return usage.getTotalTokens();
    }

    /**
     * 全 0 视为上游未返回，与 {@link TokenUsage#fromAgentScopeUsage} 口径对齐。
     */
    public static TokenUsage normalize(TokenUsage usage) {
        if (usage == null || usage.isEmpty()) {
            return TokenUsage.empty();
        }
        Integer prompt = usage.getPromptTokens();
        Integer completion = usage.getCompletionTokens();
        Integer total = usage.getTotalTokens();
        boolean promptZero = prompt == null || prompt == 0;
        boolean completionZero = completion == null || completion == 0;
        boolean totalZero = total == null || total == 0;
        if (promptZero && completionZero && totalZero) {
            return TokenUsage.empty();
        }
        return usage;
    }
}
