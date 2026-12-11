package cn.com.vastbase.vastcortex.agent.definition.turn;

import cn.com.vastbase.vastcortex.common.exception.VastCortexConflictException;
import org.springframework.stereotype.Component;

import java.util.concurrent.ConcurrentHashMap;

/**
 * 单会话互斥：以 AgentState 槽位 id 为键的进程内 single-flight。
 */
@Component
public class SessionTurnGuard {

    public static final String ERROR_TURN_IN_PROGRESS = "turn_in_progress";

    private final ConcurrentHashMap<String, Boolean> inFlight = new ConcurrentHashMap<>();

    public AutoCloseable acquire(String agentStateSlotId) {
        if (agentStateSlotId == null || agentStateSlotId.isBlank()) {
            throw new IllegalArgumentException("agentStateSlotId is required");
        }
        Boolean previous = inFlight.putIfAbsent(agentStateSlotId, Boolean.TRUE);
        if (previous != null) {
            throw new VastCortexConflictException(ERROR_TURN_IN_PROGRESS);
        }
        return () -> inFlight.remove(agentStateSlotId);
    }
}
