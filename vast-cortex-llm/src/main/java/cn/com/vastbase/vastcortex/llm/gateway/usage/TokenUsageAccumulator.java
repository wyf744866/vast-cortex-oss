package cn.com.vastbase.vastcortex.llm.gateway.usage;

import org.springframework.ai.chat.model.ChatResponse;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.LongAdder;

/**
 * 单次 Agent 生成内的 token usage 累加器：每次真实模型调用累加一笔，
 * 多轮工具调用与重问均计入；从未见过真实 usage 时快照为空（不伪造 0）。
 */
public class TokenUsageAccumulator {

    private final LongAdder promptTokens = new LongAdder();
    private final LongAdder completionTokens = new LongAdder();
    private final LongAdder totalTokens = new LongAdder();
    private final AtomicBoolean seen = new AtomicBoolean(false);

    /** 累加一笔 usage；null / 空忽略。 */
    public void add(TokenUsage usage) {
        if (usage == null || usage.isEmpty()) {
            return;
        }
        seen.set(true);
        if (usage.getPromptTokens() != null) {
            promptTokens.add(usage.getPromptTokens());
        }
        if (usage.getCompletionTokens() != null) {
            completionTokens.add(usage.getCompletionTokens());
        }
        if (usage.getTotalTokens() != null) {
            totalTokens.add(usage.getTotalTokens());
        }
    }

    /** 从 ChatResponse 的 metadata 提取并累加；结构缺失 / EmptyUsage 时不计。 */
    public void addFrom(ChatResponse response) {
        if (response == null) {
            return;
        }
        add(TokenUsage.fromSpringUsage(response.getMetadata().getUsage()));
    }

    /** 累计快照；未见过真实 usage 时返回空。 */
    public TokenUsage snapshot() {
        if (!seen.get()) {
            return TokenUsage.empty();
        }
        return new TokenUsage(
                Math.toIntExact(promptTokens.sum()),
                Math.toIntExact(completionTokens.sum()),
                Math.toIntExact(totalTokens.sum()));
    }

    /** 是否见过至少一次真实 usage。 */
    public boolean hasUsage() {
        return seen.get();
    }

    /** long 口径分项合计（diag 落库用，避免 int 截断）。 */
    public long promptSum() {
        return promptTokens.sum();
    }

    public long completionSum() {
        return completionTokens.sum();
    }

    public long totalSum() {
        return totalTokens.sum();
    }
}
