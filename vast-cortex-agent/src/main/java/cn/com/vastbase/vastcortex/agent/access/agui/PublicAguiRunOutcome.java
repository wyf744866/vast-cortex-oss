package cn.com.vastbase.vastcortex.agent.access.agui;

import io.agentscope.core.agui.event.AguiEvent;
import io.agentscope.core.agui.processor.AguiRequestProcessor;
import reactor.core.publisher.Flux;

import java.util.Objects;

/**
 * AG-UI 一轮已开流的结果：事件流、落库累积器、互斥锁与中断句柄。
 */
public record PublicAguiRunOutcome(
        Flux<AguiEvent> events,
        String clientThreadId,
        String storeThreadId,
        String modelId,
        PublicAguiEventAccumulator accumulator,
        AutoCloseable turnLock,
        AguiRequestProcessor.ProcessResult processResult,
        boolean resumeContinuation) {

    public PublicAguiRunOutcome {
        Objects.requireNonNull(events, "events");
        Objects.requireNonNull(clientThreadId, "clientThreadId");
        Objects.requireNonNull(storeThreadId, "storeThreadId");
        Objects.requireNonNull(accumulator, "accumulator");
        Objects.requireNonNull(turnLock, "turnLock");
        Objects.requireNonNull(processResult, "processResult");
    }
}
