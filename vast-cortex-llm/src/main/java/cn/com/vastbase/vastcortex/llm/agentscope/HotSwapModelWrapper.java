package cn.com.vastbase.vastcortex.llm.agentscope;

import cn.com.vastbase.vastcortex.llm.gateway.chat.ChatModelSelection;
import io.agentscope.core.agent.AgentBase;
import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.message.Msg;
import io.agentscope.core.model.ChatResponse;
import io.agentscope.core.model.GenerateOptions;
import io.agentscope.core.model.Model;
import io.agentscope.core.model.ToolSchema;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.function.IntSupplier;

/**
 * 模型热切换包装：每次 stream 入口从 Reactor Context 读取本次调用的
 * {@link ChatModelSelection}，再解析底层客户端；返回的 Flux 绑定进入时的 Model 快照。
 *
 * <p>已知取舍：{@link Model#getModelName()} / {@link Model#getContextWindowSize()}
 * 签名不带调用上下文，只能按系统别名 {@code default} 解析；日志中的模型名与压缩动态阈值
 * 可能与会话选定模型不完全一致。需要精确静态阈值时请显式配置 {@code triggerTokens > 0}。
 */
final class HotSwapModelWrapper implements Model {

    private final AgentScopeModelFactory factory;
    private final IntSupplier maxTokensSupplier;

    HotSwapModelWrapper(AgentScopeModelFactory factory, IntSupplier maxTokensSupplier) {
        this.factory = factory;
        this.maxTokensSupplier = maxTokensSupplier;
    }

    @Override
    public Flux<ChatResponse> stream(List<Msg> msgs, List<ToolSchema> tools, GenerateOptions options) {
        return Flux.deferContextual(ctxView -> {
            ChatModelSelection selection = ChatModelSelection.SYSTEM_DEFAULT;
            if (ctxView.hasKey(AgentBase.RUNTIME_CONTEXT_KEY)) {
                Object runtimeObj = ctxView.get(AgentBase.RUNTIME_CONTEXT_KEY);
                if (runtimeObj instanceof RuntimeContext runtimeContext) {
                    Object selObj = runtimeContext.get(ChatModelSelection.class);
                    if (selObj instanceof ChatModelSelection sel) {
                        selection = sel;
                    }
                }
            }
            Model snapshot = factory.resolve(selection, maxTokensSupplier.getAsInt());
            return snapshot.stream(msgs, tools, options);
        });
    }

    @Override
    public String getModelName() {
        return factory.currentModelName();
    }

    /**
     * 与 {@link #getModelName()} 同级：无调用上下文时按系统 {@code default} 上报窗口。
     */
    @Override
    public int getContextWindowSize() {
        return factory.currentContextWindowSize();
    }
}
