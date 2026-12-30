package cn.com.vastbase.vastcortex.agent.usage;

import cn.com.vastbase.vastcortex.llm.gateway.usage.TokenUsage;
import io.agentscope.core.agent.Agent;
import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.event.AgentEvent;
import io.agentscope.core.event.AgentEventType;
import io.agentscope.core.event.ModelCallEndEvent;
import io.agentscope.core.event.ToolResultEndEvent;
import io.agentscope.core.message.ToolResultState;
import io.agentscope.core.middleware.ActingInput;
import io.agentscope.core.middleware.AgentInput;
import io.agentscope.core.middleware.MiddlewareBase;
import io.agentscope.core.middleware.ModelCallInput;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.SignalType;

import java.util.function.Function;

/**
 * 采集 Run 终态、模型 usage 与工具名成败次数。不读取 prompt 或工具正文落库。
 */
@Component
public class UsageAuditMiddleware implements MiddlewareBase {

    private final AgentRunAuditSupport auditSupport;

    public UsageAuditMiddleware(AgentRunAuditSupport auditSupport) {
        this.auditSupport = auditSupport;
    }

    @Override
    public int order() {
        return 80;
    }

    @Override
    public Flux<AgentEvent> onAgent(
            Agent agent,
            RuntimeContext ctx,
            AgentInput input,
            Function<AgentInput, Flux<AgentEvent>> next) {
        AgentRunAuditContext audit = auditSupport.contextOf(ctx);
        return next.apply(input)
                .doOnNext(event -> observeLifecycle(audit, event))
                .doOnError(error -> finish(audit, AgentRunAuditContext.STATUS_FAILED, "run_error"))
                .doFinally(signal -> {
                    if (audit == null) {
                        return;
                    }
                    if (signal == SignalType.CANCEL) {
                        finish(audit, AgentRunAuditContext.STATUS_CANCELED, "cancelled");
                        return;
                    }
                    if (signal == SignalType.ON_COMPLETE) {
                        if (audit.isAwaitingConfirm()) {
                            finish(audit, AgentRunAuditContext.STATUS_COMPLETED, "agui_interrupt");
                        } else {
                            finish(audit, AgentRunAuditContext.STATUS_COMPLETED, null);
                        }
                    }
                });
    }

    @Override
    public Flux<AgentEvent> onModelCall(
            Agent agent,
            RuntimeContext ctx,
            ModelCallInput input,
            Function<ModelCallInput, Flux<AgentEvent>> next) {
        AgentRunAuditContext audit = auditSupport.contextOf(ctx);
        return next.apply(input).doOnNext(event -> observe(audit, event));
    }

    @Override
    public Flux<AgentEvent> onActing(
            Agent agent,
            RuntimeContext ctx,
            ActingInput input,
            Function<ActingInput, Flux<AgentEvent>> next) {
        AgentRunAuditContext audit = auditSupport.contextOf(ctx);
        return next.apply(input).doOnNext(event -> observe(audit, event));
    }

    private void observe(AgentRunAuditContext audit, AgentEvent event) {
        if (audit == null || event == null) {
            return;
        }
        if (event instanceof ModelCallEndEvent end) {
            TokenUsage usage = TokenUsage.fromAgentScopeUsage(end.getUsage());
            audit.addUsage(usage.getPromptTokens(), usage.getCompletionTokens(), usage.getTotalTokens());
            return;
        }
        if (event instanceof ToolResultEndEvent toolEnd) {
            boolean success = toolEnd.getState() == ToolResultState.SUCCESS;
            audit.addTool(toolEnd.getToolCallId(), toolEnd.getToolCallName(), success);
            return;
        }
        if (event.getType() == AgentEventType.REQUIRE_USER_CONFIRM) {
            audit.setAwaitingConfirm(true);
        }
    }

    /**
     * {@code onAgent} 收确认事件，以及未经过 {@code onActing} 的工具失败
     * （用户拒绝确认、畸形参数、{@code ToolScopeMiddleware} 外层拒绝）。
     * 正常工具调用已在 {@code onActing} 按 toolCallId 计过，这里不会重复累加。
     */
    private void observeLifecycle(AgentRunAuditContext audit, AgentEvent event) {
        if (audit == null || event == null) {
            return;
        }
        if (event.getType() == AgentEventType.REQUIRE_USER_CONFIRM) {
            audit.setAwaitingConfirm(true);
            return;
        }
        if (event instanceof ToolResultEndEvent toolEnd) {
            boolean success = toolEnd.getState() == ToolResultState.SUCCESS;
            audit.addTool(toolEnd.getToolCallId(), toolEnd.getToolCallName(), success);
        }
    }

    private void finish(AgentRunAuditContext audit, String status, String errorCode) {
        if (audit == null) {
            return;
        }
        auditSupport.submit(audit, status, errorCode);
    }
}
