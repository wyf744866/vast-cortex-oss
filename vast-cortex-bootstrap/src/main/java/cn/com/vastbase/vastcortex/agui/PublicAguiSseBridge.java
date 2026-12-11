package cn.com.vastbase.vastcortex.agui;

import cn.com.vastbase.vastcortex.agent.access.PublicAgentIdentity;
import cn.com.vastbase.vastcortex.agent.access.agui.PublicAguiRunOutcome;
import cn.com.vastbase.vastcortex.agent.access.session.PublicAgentTurnRecorder;
import cn.com.vastbase.vastcortex.support.agentsse.AguiSseEmitterBridge;
import cn.com.vastbase.vastcortex.support.agentsse.AguiSseEmitterBridge.AguiSseBridgeRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * 对外 AG-UI SSE 桥：复用 {@link AguiSseEmitterBridge}，落库走 {@link PublicAgentTurnRecorder}，
 * 出站还原客户端 threadId。
 */
@Component
public class PublicAguiSseBridge {

    private final PublicAgentTurnRecorder turnRecorder;
    private final AguiSseEmitterBridge aguiSseEmitterBridge;

    public PublicAguiSseBridge(
            PublicAgentTurnRecorder turnRecorder, AguiSseEmitterBridge aguiSseEmitterBridge) {
        this.turnRecorder = turnRecorder;
        this.aguiSseEmitterBridge = aguiSseEmitterBridge;
    }

    public SseEmitter bridge(PublicAgentIdentity identity, PublicAguiRunOutcome outcome) {
        return aguiSseEmitterBridge.bridge(new AguiSseBridgeRequest(
                outcome.events(),
                outcome.clientThreadId(),
                outcome.storeThreadId(),
                outcome.accumulator(),
                outcome.turnLock(),
                outcome.processResult(),
                snap -> turnRecorder.finishAssistantTurn(
                        identity,
                        outcome.clientThreadId(),
                        snap.content(),
                        snap.toolSteps(),
                        outcome.modelId(),
                        snap.finishReason(),
                        snap.errorCode(),
                        snap.errorMessage(),
                        outcome.resumeContinuation())));
    }
}
