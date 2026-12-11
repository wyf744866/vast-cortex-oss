package cn.com.vastbase.vastcortex.llm.agentscope;

import cn.com.vastbase.vastcortex.llm.gateway.usage.TokenUsage;
import cn.com.vastbase.vastcortex.llm.gateway.usage.TokenUsageAccumulator;
import io.agentscope.core.message.Msg;
import io.agentscope.core.model.ChatResponse;
import io.agentscope.core.model.GenerateOptions;
import io.agentscope.core.model.Model;
import io.agentscope.core.model.ToolSchema;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * AgentScope {@link Model} 装饰器：逐轮累计 token usage（工具轮次与重问均计入）。
 * 流式只计最后一帧 usage，避免分片重复计。
 */
public class UsageAccumulatingModel implements Model {

    private final Model delegate;
    private final TokenUsageAccumulator accumulator;

    public UsageAccumulatingModel(Model delegate, TokenUsageAccumulator accumulator) {
        this.delegate = delegate;
        this.accumulator = accumulator;
    }

    @Override
    public Flux<ChatResponse> stream(List<Msg> msgs, List<ToolSchema> tools, GenerateOptions options) {
        AtomicReference<ChatResponse> lastFrame = new AtomicReference<>();
        AtomicBoolean recorded = new AtomicBoolean(false);
        return delegate.stream(msgs, tools, options)
                .doOnNext(lastFrame::set)
                .doFinally(signal -> {
                    if (recorded.compareAndSet(false, true)) {
                        accumulator.add(TokenUsage.fromAgentScopeUsage(
                                lastFrame.get() == null ? null : lastFrame.get().getUsage()));
                    }
                });
    }

    @Override
    public String getModelName() {
        return delegate.getModelName();
    }
}
