package cn.com.vastbase.vastcortex.agent.context;

import io.agentscope.core.ReActAgent;
import io.agentscope.core.agent.Agent;
import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.state.AgentState;
import io.agentscope.harness.agent.HarnessAgent;

/**
 * 按 {@link RuntimeContext} 的 (userId, sessionId) 槽位定位会话 {@link AgentState}。
 * <p>
 * 开跑前 ctx 尚未挂 call-scoped state，{@link RuntimeContext#resolveAgentState} 会回落到
 * {@code agent.getAgentState()}（默认会话槽）；平台侧在开跑前改写会话状态必须经由此处。
 */
public final class SessionAgentStateSlots {

    private SessionAgentStateSlots() {
    }

    /**
     * @return 已挂会话 AgentState 的上下文；ctx 已带 state 时原样返回
     * @throws IllegalStateException 无法按会话槽解析 AgentState
     */
    public static RuntimeContext bind(Agent agent, RuntimeContext ctx) {
        RuntimeContext base = ctx == null ? RuntimeContext.builder().build() : ctx;
        if (base.getAgentState() != null) {
            return base;
        }
        ReActAgent slotOwner = slotOwner(agent);
        String sessionId = base.getSessionId();
        if (slotOwner == null || sessionId == null || sessionId.isBlank()) {
            throw new IllegalStateException(
                    "Session AgentState requires a ReActAgent/HarnessAgent and RuntimeContext.sessionId");
        }
        AgentState state = slotOwner.getAgentState(base.getUserId(), sessionId);
        return RuntimeContext.builder(base).agentState(state).build();
    }

    /**
     * 持久化 ctx 所指会话槽的缓存 state；无法定位槽位时跳过。
     */
    public static void persist(Agent agent, RuntimeContext ctx) {
        ReActAgent slotOwner = slotOwner(agent);
        String sessionId = ctx == null ? null : ctx.getSessionId();
        if (slotOwner == null || sessionId == null || sessionId.isBlank()) {
            return;
        }
        slotOwner.saveAgentState(ctx.getUserId(), sessionId);
    }

    private static ReActAgent slotOwner(Agent agent) {
        if (agent instanceof HarnessAgent harnessAgent) {
            return harnessAgent.getDelegate();
        }
        if (agent instanceof ReActAgent reActAgent) {
            return reActAgent;
        }
        return null;
    }
}
