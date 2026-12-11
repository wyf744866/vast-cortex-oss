package cn.com.vastbase.vastcortex.llm.agentscope;

import cn.com.vastbase.vastcortex.common.exception.VastCortexCancelledException;
import cn.com.vastbase.vastcortex.llm.gateway.usage.TokenUsageAccumulator;
import cn.com.vastbase.vastcortex.llm.support.LlmFailureMessages;
import io.agentscope.core.message.Msg;
import io.agentscope.core.message.MsgRole;
import io.agentscope.core.message.TextBlock;
import io.agentscope.core.model.ChatResponse;
import io.agentscope.core.model.GenerateOptions;
import io.agentscope.core.model.Model;
import reactor.core.publisher.Mono;

import java.util.List;

/**
 * AgentScope {@link Model} 单轮文本调用（convert 简单节点 / 验证脚本生成）。
 * <p>
 * 工厂默认非流式；若上游仍开流式，按帧拼接 TextBlock（末帧常为无正文的 usage 帧）。
 * {@code block} 出口统一翻译 {@code ModelHttpException} / {@code TransientAiException}，
 * 调用方不必再散点挂 {@link LlmFailureMessages#rethrowIfTransientUnavailable}。
 */
public final class AgentScopeTextCalls {

    private AgentScopeTextCalls() {
    }

    /**
     * 发一条 user 文本，阻塞取齐回复正文；可选累计 usage。
     * {@code options} 可为 null（模型默认行为）。
     */
    public static String callUser(Model model, String userText, GenerateOptions options,
                                  TokenUsageAccumulator usageAccumulator) {
        ensureNotInterrupted("llm callUser");
        List<ChatResponse> frames = blockCollect(
                effectiveModel(model, usageAccumulator)
                        .stream(userMessage(userText), List.of(), options)
                        .collectList());
        ensureNotInterrupted("llm callUser");
        return joinText(frames);
    }

    /**
     * system + user 双消息单轮调用；{@code usageAccumulator} 非 null 时包装装饰 Model 累计各轮 usage。
     */
    public static String callSystemUser(Model model, String systemText, String userText,
                                        GenerateOptions options, TokenUsageAccumulator usageAccumulator) {
        ensureNotInterrupted("llm callSystemUser");
        List<ChatResponse> frames = blockCollect(
                effectiveModel(model, usageAccumulator)
                        .stream(systemUserMessages(systemText, userText), List.of(), options)
                        .collectList());
        ensureNotInterrupted("llm callSystemUser");
        return joinText(frames);
    }

    private static void ensureNotInterrupted(String phase) {
        if (Thread.currentThread().isInterrupted()) {
            throw new VastCortexCancelledException(phase);
        }
    }

    private static Model effectiveModel(Model model, TokenUsageAccumulator usageAccumulator) {
        return usageAccumulator == null ? model : new UsageAccumulatingModel(model, usageAccumulator);
    }

    private static List<Msg> userMessage(String userText) {
        return List.of(Msg.builder().role(MsgRole.USER).textContent(userText).build());
    }

    private static List<Msg> systemUserMessages(String systemText, String userText) {
        return List.of(
                Msg.builder().role(MsgRole.SYSTEM).textContent(systemText).build(),
                Msg.builder().role(MsgRole.USER).textContent(userText).build());
    }

    /** 阻塞取齐帧列表；模型侧瞬断 / 5xx / 配置类 4xx 在此升级。 */
    static List<ChatResponse> blockCollect(Mono<List<ChatResponse>> mono) {
        try {
            return mono.block();
        } catch (RuntimeException e) {
            LlmFailureMessages.rethrowIfModelSideUnavailable(e);
            throw e;
        }
    }

    static String joinText(List<ChatResponse> frames) {
        if (frames == null || frames.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (ChatResponse frame : frames) {
            sb.append(textOf(frame));
        }
        return sb.toString();
    }

    static String textOf(ChatResponse response) {
        if (response == null || response.getContent() == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (var block : response.getContent()) {
            if (block instanceof TextBlock textBlock) {
                String t = textBlock.getText();
                if (t != null) {
                    sb.append(t);
                }
            }
        }
        return sb.toString();
    }
}
