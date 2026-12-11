package cn.com.vastbase.vastcortex.agent.access.agui;

import cn.com.vastbase.vastcortex.agent.access.PublicAgentConstants;
import cn.com.vastbase.vastcortex.agent.definition.turn.SessionTurnGuard;
import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import io.agentscope.core.agent.Agent;
import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.agui.adapter.AguiAdapterConfig;
import io.agentscope.core.agui.event.AguiEvent;
import io.agentscope.core.agui.model.AguiMessage;
import io.agentscope.core.agui.model.RunAgentInput;
import io.agentscope.core.agui.processor.AgentResolver;
import io.agentscope.core.agui.processor.AguiRequestProcessor;
import io.agentscope.core.agui.runtime.AguiRuntimeContextRequest;
import io.agentscope.core.agui.runtime.AguiRuntimeContextResolver;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;

import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * 控制台 / 对外共用的 AG-UI 开流骨架：长生命周期 Processor、Turn 互斥、
 * beginUserTurn / resume 收口、事件累积。入口 Service 只负责身份与 prepare。
 */
@Component
public class AguiTurnRunner {

    private static final String NO_USER_OR_RESUME = "messages must contain a user message or resume";
    private static final String PROCESSOR_HOLD_MISSING = "AG-UI processor hold missing";
    private static final String EXTRACT_MUST_NOT_RESOLVE_AGENT =
            "extract processor must not resolve agent";
    /** ThinkingBlock → REASONING_*；控制台 / 对外均需展开思考正文 */
    private static final boolean ENABLE_REASONING = true;

    /**
     * Processor 内 interrupt 契约按 threadId 挂在实例上，须长生命周期；
     * 每请求的 Agent / RuntimeContext 经 {@link ThreadLocal} 注入。
     */
    private static final ThreadLocal<PreparedHold> PROCESSOR_HOLD = new ThreadLocal<>();

    private final SessionTurnGuard sessionTurnGuard;
    private final AguiRequestProcessor runProcessor;
    private final AguiRequestProcessor extractProcessor;

    public AguiTurnRunner(SessionTurnGuard sessionTurnGuard) {
        this.sessionTurnGuard = Objects.requireNonNull(sessionTurnGuard, "sessionTurnGuard");
        this.runProcessor = buildProcessor(
                () -> requireHold().agent(),
                true,
                req -> {
                    PreparedHold hold = PROCESSOR_HOLD.get();
                    if (hold == null) {
                        return null;
                    }
                    return hold.runtimeContext();
                });
        this.extractProcessor = buildProcessor(
                () -> {
                    throw new IllegalStateException(EXTRACT_MUST_NOT_RESOLVE_AGENT);
                },
                false,
                req -> null);
    }

    /**
     * 从后向前取最后一条 user，并判定是否带 resume。
     * 无 user 且无 resume 时抛 400。
     */
    public UserOrResume requireUserOrResume(RunAgentInput input) {
        Objects.requireNonNull(input, "input");
        RunAgentInput latestUser = extractProcessor.extractLatestUserMessage(input);
        boolean hasResume = input.hasResume();
        boolean hasUser = lastUserMessage(latestUser) != null;
        if (!hasUser && !hasResume) {
            throw new VastCortexBadRequestException(NO_USER_OR_RESUME);
        }
        String userText = hasUser ? lastUserText(latestUser) : "";
        return new UserOrResume(hasResume, userText);
    }

    /**
     * 已准备好 Agent / RuntimeContext 后开流：加锁 → 写 user（非 resume）→ bind → process →
     * resume 收口 ASKING → 事件挂累积器。失败时释放锁。
     */
    public AguiTurnResult openStream(AguiTurnOpenRequest request) {
        Objects.requireNonNull(request, "request");
        AutoCloseable turnLock = sessionTurnGuard.acquire(request.turnLockKey());
        try {
            // HITL resume 不重复写 user 行，避免空 preview / 重复提问
            if (!request.hasResume()) {
                request.onBeginUserTurn().run();
            }
            Runnable bind = request.onBind();
            if (bind != null) {
                bind.run();
            }
            AguiRuntimeContextRequest<Void> aguiRequest = AguiRuntimeContextRequest.<Void>builder()
                    .input(request.input())
                    .pathAgentId(request.pathAgentId())
                    .build();
            PROCESSOR_HOLD.set(new PreparedHold(request.agent(), request.runtimeContext()));
            AguiRequestProcessor.ProcessResult processResult;
            try {
                processResult = runProcessor.process(aguiRequest);
            } finally {
                PROCESSOR_HOLD.remove();
            }
            // resume 已受理：立刻收口 ASKING，避免续跑中途刷新再次弹出确认
            if (request.hasResume()) {
                request.onResumeAccepted().run();
            }
            PublicAguiEventAccumulator accumulator = new PublicAguiEventAccumulator();
            Flux<AguiEvent> events = processResult.events().doOnNext(accumulator::onEvent);
            return new AguiTurnResult(
                    events,
                    accumulator,
                    turnLock,
                    processResult,
                    request.hasResume());
        } catch (RuntimeException e) {
            closeQuietly(turnLock);
            throw e;
        }
    }

    public static void closeQuietly(AutoCloseable closeable) {
        if (closeable == null) {
            return;
        }
        try {
            closeable.close();
        } catch (Exception ignored) {
            // ignore
        }
    }

    private static PreparedHold requireHold() {
        PreparedHold hold = PROCESSOR_HOLD.get();
        if (hold == null) {
            throw new IllegalStateException(PROCESSOR_HOLD_MISSING);
        }
        return hold;
    }

    private static AguiRequestProcessor buildProcessor(
            Supplier<Agent> agentSupplier,
            boolean agentHasMemory,
            AguiRuntimeContextResolver resolver) {
        AgentResolver agentResolver = new AgentResolver() {
            @Override
            public Agent resolveAgent(String agentId, String threadId) {
                return agentSupplier.get();
            }

            @Override
            public boolean hasMemory(RuntimeContext runtimeContext) {
                return agentHasMemory;
            }
        };
        return AguiRequestProcessor.builder()
                .agentResolver(agentResolver)
                .runtimeContextResolver(resolver)
                .config(AguiAdapterConfig.builder()
                        .runTimeout(Duration.ofMillis(PublicAgentConstants.AGUI_RUN_TIMEOUT_MS))
                        .enableReasoning(ENABLE_REASONING)
                        .build())
                .build();
    }

    private static String lastUserText(RunAgentInput input) {
        AguiMessage message = lastUserMessage(input);
        if (message == null) {
            return "";
        }
        String text = message.getTextContent();
        if (text == null) {
            return "";
        }
        return text;
    }

    /** 从后向前取最后一条 user；首轮 extract 可能原样返回含 system 的整包。 */
    private static AguiMessage lastUserMessage(RunAgentInput input) {
        if (input == null || input.getMessages() == null || input.getMessages().isEmpty()) {
            return null;
        }
        List<AguiMessage> messages = input.getMessages();
        for (int i = messages.size() - 1; i >= 0; i--) {
            AguiMessage message = messages.get(i);
            if (message != null && message.isUserMessage()) {
                return message;
            }
        }
        return null;
    }

    private record PreparedHold(Agent agent, RuntimeContext runtimeContext) {
    }

    /**
     * @param hasResume  是否本轮为 HITL resume
     * @param userText   最后一条 user 文本；仅 resume 时可能为空串
     */
    public record UserOrResume(boolean hasResume, String userText) {
    }

    /**
     * @param turnLockKey       会话互斥键（AgentState 槽位 id）
     * @param pathAgentId       写入 {@link AguiRuntimeContextRequest}；控制台用 sessionId
     * @param onBeginUserTurn   非 resume 时落库 user 行
     * @param onBind            首轮绑定快照；无需绑定传 {@code null}
     * @param onResumeAccepted  resume 受理后立刻收口 ASKING
     */
    public record AguiTurnOpenRequest(
            String turnLockKey,
            Agent agent,
            RuntimeContext runtimeContext,
            RunAgentInput input,
            String pathAgentId,
            boolean hasResume,
            Runnable onBeginUserTurn,
            Runnable onBind,
            Runnable onResumeAccepted) {

        public AguiTurnOpenRequest {
            Objects.requireNonNull(turnLockKey, "turnLockKey");
            Objects.requireNonNull(agent, "agent");
            Objects.requireNonNull(runtimeContext, "runtimeContext");
            Objects.requireNonNull(input, "input");
            Objects.requireNonNull(pathAgentId, "pathAgentId");
            Objects.requireNonNull(onBeginUserTurn, "onBeginUserTurn");
            Objects.requireNonNull(onResumeAccepted, "onResumeAccepted");
        }
    }

    public record AguiTurnResult(
            Flux<AguiEvent> events,
            PublicAguiEventAccumulator accumulator,
            AutoCloseable turnLock,
            AguiRequestProcessor.ProcessResult processResult,
            boolean resumeContinuation) {

        public AguiTurnResult {
            Objects.requireNonNull(events, "events");
            Objects.requireNonNull(accumulator, "accumulator");
            Objects.requireNonNull(turnLock, "turnLock");
            Objects.requireNonNull(processResult, "processResult");
        }
    }
}
