package cn.com.vastbase.vastcortex.agent.session;

import cn.com.vastbase.vastcortex.agent.access.agui.PublicAguiEventAccumulator;
import io.agentscope.core.agui.event.AguiEvent;
import io.agentscope.core.agui.processor.AguiRequestProcessor;
import reactor.core.publisher.Flux;

import java.util.Objects;

/**
 * 控制台一轮已开流：AG-UI 事件流、落库累积器、互斥锁与中断句柄。
 * <p>
 * {@code sessionId} 即 AG-UI {@code threadId}（无 Key 租户映射改写）。
 */
public record AgentSessionTurnOutcome(
        Flux<AguiEvent> events,
        String sessionId,
        String tenantId,
        String userId,
        String modelId,
        String scenarioId,
        PublicAguiEventAccumulator accumulator,
        AutoCloseable turnLock,
        AguiRequestProcessor.ProcessResult processResult,
        boolean resumeContinuation) {

    public AgentSessionTurnOutcome {
        Objects.requireNonNull(events, "events");
        Objects.requireNonNull(sessionId, "sessionId");
        Objects.requireNonNull(tenantId, "tenantId");
        Objects.requireNonNull(userId, "userId");
        Objects.requireNonNull(accumulator, "accumulator");
        Objects.requireNonNull(turnLock, "turnLock");
        Objects.requireNonNull(processResult, "processResult");
    }
}
